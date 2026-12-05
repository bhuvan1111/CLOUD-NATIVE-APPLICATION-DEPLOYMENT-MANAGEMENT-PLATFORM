import json
import time
from unittest.mock import MagicMock

from app.api.routes import create_app
from app.core.config import WorkerConfig
from app.core.security import sign_internal_payload, verify_internal_signature


def _test_config() -> WorkerConfig:
    return WorkerConfig(
        port=5001,
        worker_hmac_secret="test-worker-hmac-secret-at-least-32-chars",
        backend_callback_base_url="http://localhost:8080",
        max_concurrent_jobs=2,
        docker_memory_limit="512m",
        docker_cpu_quota=100000,
        trivy_binary="trivy",
        trivy_fail_on_critical=True,
        local_artifact_dir="./tmp-test-artifacts",
        aws_region="ap-south-1",
        k8s_in_cluster=False,
        k8s_default_namespace="cloudops-apps",
    )


def test_healthz_endpoint():
    app = create_app(config=_test_config())
    client = app.test_client()
    resp = client.get("/healthz")
    assert resp.status_code == 200
    assert resp.get_json()["status"] == "UP"


def test_hmac_rejects_missing_or_stale_signature():
    cfg = _test_config()
    app = create_app(config=cfg)
    client = app.test_client()

    resp = client.post("/internal/v1/jobs/build", data="{}")
    assert resp.status_code == 401

    stale_ts = int(time.time()) - 120
    stale_sig = sign_internal_payload(cfg.worker_hmac_secret, stale_ts, "{}")
    assert not verify_internal_signature(cfg.worker_hmac_secret, str(stale_ts), stale_sig, "{}")


def test_submit_build_validates_payload_and_returns_202():
    cfg = _test_config()
    fake_pool = MagicMock()
    app = create_app(config=cfg, executor=fake_pool)
    client = app.test_client()

    payload = {
        "buildJobId": "job-123",
        "projectId": "proj-123",
        "projectSlug": "demo-app",
        "buildNumber": 1,
        "cloneUrl": "https://github.com/org/demo-app.git",
        "branch": "main",
        "dockerfilePath": "Dockerfile",
    }
    raw = json.dumps(payload)
    ts = int(time.time())
    sig = sign_internal_payload(cfg.worker_hmac_secret, ts, raw)

    resp = client.post(
        "/internal/v1/jobs/build",
        data=raw,
        content_type="application/json",
        headers={"X-CloudOps-Timestamp": str(ts), "X-CloudOps-Signature": sig},
    )
    assert resp.status_code == 202
    assert resp.get_json()["accepted"] is True
    fake_pool.submit.assert_called_once()


def test_submit_build_rejects_path_traversal_dockerfile():
    cfg = _test_config()
    app = create_app(config=cfg)
    client = app.test_client()

    payload = {
        "buildJobId": "job-123",
        "projectId": "proj-123",
        "projectSlug": "demo-app",
        "buildNumber": 1,
        "cloneUrl": "https://github.com/org/demo-app.git",
        "branch": "main",
        "dockerfilePath": "../../etc/passwd",
    }
    raw = json.dumps(payload)
    ts = int(time.time())
    sig = sign_internal_payload(cfg.worker_hmac_secret, ts, raw)

    resp = client.post(
        "/internal/v1/jobs/build",
        data=raw,
        content_type="application/json",
        headers={"X-CloudOps-Timestamp": str(ts), "X-CloudOps-Signature": sig},
    )
    assert resp.status_code == 400
    assert resp.get_json()["error"] == "VALIDATION_ERROR"
