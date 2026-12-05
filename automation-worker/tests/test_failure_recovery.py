import sys
from datetime import datetime, timedelta, timezone
from pathlib import Path
from unittest.mock import MagicMock

import boto3
import pytest
from botocore.stub import Stubber

from app.builders.build_executor import BuildExecutor, BuildPipelineError, parse_trivy_report
from app.core.config import WorkerConfig
from app.core.logging import configure_logging, scrub_secrets
from app.core.schemas import BuildJobPayload, DeployJobPayload
from app.deployers.ecs_deployer import EcsDeployError, EcsFargateDeployer
from app.deployers.k8s_deployer import KubernetesDeployError, KubernetesDeployer
from app.storage.storage_uploader import ArtifactStorageUploader, StorageUploadError

# Allow importing infra/lambda handlers cleanly
LAMBDA_ROOT = Path(__file__).resolve().parents[2] / "infra" / "lambda"
sys.path.insert(0, str(LAMBDA_ROOT))
from artifact_cleanup.handler import lambda_handler as cleanup_handler  # noqa: E402
from deployment_events.handler import lambda_handler as deploy_events_handler  # noqa: E402


def _cfg(tmp_path: Path) -> WorkerConfig:
    return WorkerConfig(
        port=5001,
        worker_hmac_secret="test-worker-hmac-secret-at-least-32-chars",
        backend_callback_base_url="http://localhost:8080",
        max_concurrent_jobs=2,
        docker_memory_limit="512m",
        docker_cpu_quota=100000,
        trivy_binary="trivy",
        trivy_fail_on_critical=True,
        local_artifact_dir=str(tmp_path / "artifacts"),
        aws_region="ap-south-1",
        k8s_in_cluster=False,
        k8s_default_namespace="cloudops-apps",
    )


def test_secret_scrubbing_removes_tokens_and_urls():
    raw = "fatal: https://x-access-token:ghp_abcdef1234567890abcdef@github.com/org/repo.git AKIAIOSFODNN7EXAMPLE"
    cleaned = scrub_secrets(raw)
    assert "ghp_abcdef" not in cleaned
    assert "AKIAIOSFODNN7EXAMPLE" not in cleaned


def test_trivy_report_parser_counts_critical_and_high():
    report = {
        "Results": [
            {
                "Vulnerabilities": [
                    {"Severity": "CRITICAL"},
                    {"Severity": "HIGH"},
                    {"Severity": "HIGH"},
                    {"Severity": "LOW"},
                ]
            }
        ]
    }
    crit, high = parse_trivy_report(report)
    assert crit == 1
    assert high == 2


def test_docker_build_failure_and_secret_scrubbing(tmp_path: Path, monkeypatch):
    cb = MagicMock()
    executor = BuildExecutor(_cfg(tmp_path), configure_logging(), callback_client=cb)

    def fail_clone(payload, target_dir):
        raise BuildPipelineError("clone error with ghp_secret1234567890abcdefghij")

    monkeypatch.setattr(executor, "_clone_repository", fail_clone)

    payload = BuildJobPayload(
        buildJobId="build-fail-1",
        projectId="proj-1",
        projectSlug="demo-app",
        buildNumber=4,
        cloneUrl="https://github.com/org/demo.git",
        branch="main",
    )
    result = executor.execute_build(payload)
    assert result["status"] == "FAILED"
    assert "ghp_secret" not in result["error"]
    assert "[REDACTED]" in result["error"]
    cb.send_signed.assert_called()


def test_ecr_auth_failure_reports_explicit_error(tmp_path: Path):
    executor = BuildExecutor(_cfg(tmp_path), configure_logging(), callback_client=MagicMock())
    ecr = boto3.client("ecr", region_name="ap-south-1", aws_access_key_id="test", aws_secret_access_key="test")
    with Stubber(ecr) as stubber:
        stubber.add_client_error("get_authorization_token", service_error_code="AccessDeniedException")
        with pytest.raises(BuildPipelineError, match="ECR_AUTH_FAILED"):
            executor._push_to_ecr("123456789012.dkr.ecr.ap-south-1.amazonaws.com/demo:v1", ecr_client=ecr)


def test_s3_permission_denial_raises_explicit_error(tmp_path: Path):
    uploader = ArtifactStorageUploader(str(tmp_path), "ap-south-1")
    s3 = boto3.client("s3", region_name="ap-south-1", aws_access_key_id="test", aws_secret_access_key="test")
    with Stubber(s3) as stubber:
        stubber.add_client_error("put_object", service_error_code="AccessDenied", http_status_code=403)
        with pytest.raises(StorageUploadError, match="S3_ACCESS_DENIED"):
            uploader.upload_text("AWS_S3", "builds/demo/1.log", "hello", s3_bucket="cloudops-bucket", s3_client=s3)


def test_ecs_deployment_and_failure_handling():
    deployer = EcsFargateDeployer()
    ecs = boto3.client("ecs", region_name="ap-south-1", aws_access_key_id="test", aws_secret_access_key="test")
    payload = DeployJobPayload(
        deploymentId="dep-1",
        projectId="proj-1",
        projectSlug="demo",
        environmentName="DEV",
        targetType="AWS_ECS",
        namespaceOrCluster="cloudops-dev",
        desiredReplicas=1,
        cpuMillicores=256,
        memoryMb=512,
        containerPort=8080,
        imageUri="123456789012.dkr.ecr.ap-south-1.amazonaws.com/demo:v1",
        revisionNumber=1,
    )
    import os
    os.environ["ECS_EXECUTION_ROLE_ARN"] = "arn:aws:iam::123456789012:role/ecsTaskExecutionRole"
    with Stubber(ecs) as stubber:
        stubber.add_response(
            "register_task_definition",
            {"taskDefinition": {"taskDefinitionArn": "arn:aws:ecs:ap-south-1:123456789012:task-definition/demo-dev:1"}},
        )
        stubber.add_response(
            "describe_services",
            {"services": [{"serviceName": "demo-dev", "status": "ACTIVE", "serviceArn": "arn:aws:ecs:ap-south-1:123456789012:service/cloudops-dev/demo-dev"}]},
        )
        stubber.add_response(
            "update_service",
            {"service": {"serviceArn": "arn:aws:ecs:ap-south-1:123456789012:service/cloudops-dev/demo-dev"}},
        )
        res = deployer.deploy(payload, ecs_client=ecs)
        assert res["status"] == "HEALTHY"
        assert "demo-dev" in res["externalResourceId"]

    with Stubber(ecs) as stubber:
        stubber.add_client_error("register_task_definition", service_error_code="ClientException")
        with pytest.raises(EcsDeployError, match="ECS_DEPLOYMENT_FAILED"):
            deployer.deploy(payload, ecs_client=ecs)


def test_k8s_crashloopbackoff_detection_raises_explicit_error():
    deployer = KubernetesDeployer()
    apps = MagicMock()
    core = MagicMock()

    dep_status = MagicMock()
    dep_status.status.ready_replicas = 0
    apps.read_namespaced_deployment.return_value = dep_status

    cs = MagicMock()
    cs.state.waiting.reason = "CrashLoopBackOff"
    cs.state.waiting.message = "back-off 5m0s restarting failed container"
    pod = MagicMock()
    pod.metadata.name = "demo-dev-abc123"
    pod.status.container_statuses = [cs]
    core.list_namespaced_pod.return_value = MagicMock(items=[pod])

    with pytest.raises(KubernetesDeployError, match="CrashLoopBackOff"):
        deployer._wait_for_rollout(apps, core, "cloudops-apps", "demo-dev", 1, timeout_seconds=5, poll_interval=0.01)


def test_lambda_artifact_cleanup_and_failure(monkeypatch):
    monkeypatch.setenv("S3_BUCKET_NAME", "cloudops-artifacts")
    monkeypatch.setenv("ARTIFACT_RETENTION_DAYS", "30")
    monkeypatch.setenv("ECR_REPOSITORIES", "demo-repo")

    s3 = boto3.client("s3", region_name="ap-south-1", aws_access_key_id="test", aws_secret_access_key="test")
    ecr = boto3.client("ecr", region_name="ap-south-1", aws_access_key_id="test", aws_secret_access_key="test")

    old_ts = datetime.now(timezone.utc) - timedelta(days=45)
    with Stubber(s3) as s3_stub, Stubber(ecr) as ecr_stub:
        s3_stub.add_response("list_objects_v2", {"Contents": [{"Key": "builds/old.log", "LastModified": old_ts}], "IsTruncated": False})
        s3_stub.add_response("delete_object", {})
        s3_stub.add_response("list_objects_v2", {"Contents": [], "IsTruncated": False})

        ecr_stub.add_response("list_images", {"imageIds": [{"imageDigest": "sha256:stale"}]})
        ecr_stub.add_response("batch_delete_image", {"imageIds": [{"imageDigest": "sha256:stale"}], "failures": []})

        out = cleanup_handler({}, s3_client=s3, ecr_client=ecr)
        assert out["status"] == "SUCCEEDED"
        assert out["deletedS3Count"] == 1
        assert out["deletedEcrUntaggedCount"] == 1

    # Scenario 11: Lambda execution failure raises when RAISE_ON_ERROR=true
    monkeypatch.setenv("RAISE_ON_ERROR", "true")
    with Stubber(s3) as s3_stub:
        s3_stub.add_client_error("list_objects_v2", service_error_code="AccessDenied")
        with pytest.raises(RuntimeError, match="S3 cleanup failed"):
            cleanup_handler({}, s3_client=s3, ecr_client=ecr)


def test_lambda_deployment_events_publishes_sns_on_abnormal_stop(monkeypatch):
    monkeypatch.setenv("ALERT_SNS_TOPIC_ARN", "arn:aws:sns:ap-south-1:123456789012:cloudops-alerts")
    sns = boto3.client("sns", region_name="ap-south-1", aws_access_key_id="test", aws_secret_access_key="test")
    event = {
        "detail": {
            "clusterArn": "arn:aws:ecs:ap-south-1:123456789012:cluster/cloudops-dev",
            "taskArn": "arn:aws:ecs:ap-south-1:123456789012:task/123",
            "lastStatus": "STOPPED",
            "desiredStatus": "RUNNING",
            "stoppedReason": "Essential container in task exited",
        }
    }
    with Stubber(sns) as sns_stub:
        sns_stub.add_response("publish", {"MessageId": "msg-1"})
        res = deploy_events_handler(event, sns_client=sns)
        assert res["abnormalStop"] is True
        assert res["snsNotified"] is True
