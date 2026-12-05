from dataclasses import replace
from pathlib import Path
from unittest.mock import MagicMock

from app.builders.build_executor import BuildExecutor
from app.core.config import WorkerConfig
from app.core.logging import configure_logging
from app.core.schemas import BuildJobPayload, DeployJobPayload
from app.deployers.k8s_deployer import KubernetesDeployer


def _cfg(tmp_path: Path, local_registry: str = "") -> WorkerConfig:
    return WorkerConfig(
        port=5001,
        worker_hmac_secret="test-worker-hmac-secret-at-least-32-chars",
        backend_callback_base_url="http://localhost:8080",
        max_concurrent_jobs=1,
        docker_memory_limit="512m",
        docker_cpu_quota=100000,
        trivy_binary="trivy",
        trivy_fail_on_critical=True,
        local_artifact_dir=str(tmp_path / "artifacts"),
        aws_region="ap-south-1",
        k8s_in_cluster=False,
        k8s_default_namespace="cloudops-apps",
        local_registry=local_registry,
    )


def _build_payload(**overrides) -> BuildJobPayload:
    base = dict(
        buildJobId="b-1",
        projectId="p-1",
        projectSlug="demo",
        buildNumber=3,
        cloneUrl="https://github.com/org/demo.git",
        branch="main",
    )
    base.update(overrides)
    return BuildJobPayload(**base)


def _deploy_payload(**overrides) -> DeployJobPayload:
    base = dict(
        deploymentId="d-1",
        projectId="p-1",
        projectSlug="demo",
        environmentName="DEV",
        targetType="KUBERNETES",
        namespaceOrCluster="cloudops-apps",
        desiredReplicas=1,
        cpuMillicores=100,
        memoryMb=128,
        containerPort=8000,
        imageUri="localhost:5000/demo:demo-abc-3",
        revisionNumber=1,
    )
    base.update(overrides)
    return DeployJobPayload(**base)


def test_registry_resolution_prefers_ecr_then_local_registry(tmp_path: Path):
    logger = configure_logging()
    no_registry = BuildExecutor(_cfg(tmp_path), logger, callback_client=MagicMock())
    assert no_registry._resolve_registry(_build_payload()) == "local.registry/cloudops"

    local = BuildExecutor(_cfg(tmp_path, "localhost:5000"), logger, callback_client=MagicMock())
    assert local._resolve_registry(_build_payload()) == "localhost:5000"

    ecr = "123456789012.dkr.ecr.ap-south-1.amazonaws.com/"
    assert local._resolve_registry(_build_payload(ecrRegistry=ecr)) == ecr.rstrip("/")


def test_successful_build_pushes_to_local_registry_after_scan(tmp_path: Path, monkeypatch):
    cb = MagicMock()
    executor = BuildExecutor(_cfg(tmp_path, "localhost:5000"), configure_logging(), callback_client=cb)
    calls: list[str] = []

    def fake_clone(payload, target_dir):
        (Path(target_dir) / "Dockerfile").write_text("FROM busybox\n")
        return "abcdef1234567890"

    monkeypatch.setattr(executor, "_clone_repository", fake_clone)
    monkeypatch.setattr(
        executor, "_build_docker_image", lambda ctx, df, ref: (calls.append(f"build:{ref}"), ("sha256:x", 10, "ok"))[1]
    )
    monkeypatch.setattr(
        executor, "_run_trivy_scan", lambda ref: (calls.append(f"scan:{ref}"), ("PASSED", 0, 0, {}))[1]
    )
    monkeypatch.setattr(executor, "_push_to_local_registry", lambda ref: calls.append(f"push:{ref}"))

    result = executor.execute_build(_build_payload())
    ref = "localhost:5000/demo:demo-abcdef12-3"
    assert result["status"] == "SUCCEEDED"
    assert calls == [f"build:{ref}", f"scan:{ref}", f"push:{ref}"]

    statuses = [c.args[2]["status"] for c in cb.send_signed.call_args_list if c.args[0] == "PATCH"]
    assert statuses == ["CLONING", "BUILDING", "SCANNING", "PUSHING", "SUCCEEDED"]
    final_image = cb.send_signed.call_args_list[-1].args[2]["image"]
    assert final_image["registryUri"] == "localhost:5000/demo"


def test_k8s_probes_default_to_tcp_and_honour_health_check_path():
    liveness, readiness = KubernetesDeployer._build_probes(_deploy_payload())
    assert liveness.tcp_socket.port == 8000 and liveness.http_get is None
    assert readiness.tcp_socket.port == 8000

    liveness, _ = KubernetesDeployer._build_probes(_deploy_payload(envVars={"HEALTH_CHECK_PATH": "/healthz"}))
    assert liveness.http_get.path == "/healthz" and liveness.tcp_socket is None


def test_k8s_deploy_security_context_and_service_patch(tmp_path: Path):
    deployer = KubernetesDeployer()
    apps, core = MagicMock(), MagicMock()
    ready = MagicMock()
    ready.status.ready_replicas = 1
    apps.read_namespaced_deployment.return_value = ready

    result = deployer.deploy(_deploy_payload(), apps_api=apps, core_api=core)
    assert result["status"] == "HEALTHY"

    body = apps.replace_namespaced_deployment.call_args.args[2]
    sc = body.spec.template.spec.containers[0].security_context
    assert sc.allow_privilege_escalation is False
    assert sc.run_as_non_root is None
    assert sc.capabilities.drop == ["ALL"]
    core.patch_namespaced_service.assert_called_once()

    low_port = deployer.deploy(_deploy_payload(containerPort=80), apps_api=apps, core_api=core)
    assert low_port["status"] == "HEALTHY"
    body = apps.replace_namespaced_deployment.call_args.args[2]
    assert body.spec.template.spec.containers[0].security_context.capabilities is None


def test_config_reads_local_registry_from_env(monkeypatch, tmp_path: Path):
    monkeypatch.setenv("LOCAL_REGISTRY", " localhost:5000/ ")
    assert WorkerConfig.from_env().local_registry == "localhost:5000"
    assert replace(_cfg(tmp_path), local_registry="").local_registry == ""
