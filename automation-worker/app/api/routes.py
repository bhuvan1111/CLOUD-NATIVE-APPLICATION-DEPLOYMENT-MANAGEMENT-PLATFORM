from concurrent.futures import ThreadPoolExecutor
from functools import wraps
from typing import Any

from flask import Blueprint, Flask, jsonify, request
from pydantic import ValidationError

from app.builders.build_executor import BuildExecutor, CallbackClient
from app.core.config import WorkerConfig
from app.core.schemas import BuildJobPayload, DeployJobPayload, ScaleJobPayload
from app.core.security import verify_internal_signature
from app.deployers.ecs_deployer import EcsFargateDeployer
from app.deployers.k8s_deployer import KubernetesDeployer


def create_app(
    config: WorkerConfig | None = None,
    executor: ThreadPoolExecutor | None = None,
    build_executor: BuildExecutor | None = None,
    k8s_deployer: KubernetesDeployer | None = None,
    ecs_deployer: EcsFargateDeployer | None = None,
    callback_client: CallbackClient | None = None,
) -> Flask:
    from app.core.logging import configure_logging

    cfg = config or WorkerConfig.from_env()
    logger = configure_logging()
    pool = executor or ThreadPoolExecutor(max_workers=cfg.max_concurrent_jobs, thread_name_prefix="cloudops-job")
    cb = callback_client or CallbackClient(cfg)
    builder = build_executor or BuildExecutor(cfg, logger, callback_client=cb)
    k8s = k8s_deployer or KubernetesDeployer(in_cluster=cfg.k8s_in_cluster)
    ecs = ecs_deployer or EcsFargateDeployer()

    app = Flask(__name__)
    bp = Blueprint("internal", __name__)

    def require_hmac(fn):
        @wraps(fn)
        def wrapper(*args, **kwargs):
            raw_body = request.get_data(as_text=True) or ""
            ts = request.headers.get("X-CloudOps-Timestamp")
            sig = request.headers.get("X-CloudOps-Signature")
            if not verify_internal_signature(cfg.worker_hmac_secret, ts, sig, raw_body):
                return jsonify({"success": False, "error": "INTERNAL_SIGNATURE_INVALID"}), 401
            return fn(*args, **kwargs)

        return wrapper

    @bp.get("/healthz")
    def healthz():
        return jsonify({"status": "UP", "service": "cloudops-automation-worker"}), 200

    @bp.post("/internal/v1/jobs/build")
    @require_hmac
    def submit_build():
        try:
            payload = BuildJobPayload.model_validate_json(request.get_data(as_text=True))
        except ValidationError as exc:
            return jsonify({"success": False, "error": "VALIDATION_ERROR", "details": exc.errors(include_context=False)}), 400

        pool.submit(builder.execute_build, payload)
        return jsonify({"accepted": True, "buildJobId": payload.buildJobId}), 202

    def _run_deploy(payload: DeployJobPayload, is_rollback: bool) -> None:
        try:
            if payload.targetType == "KUBERNETES":
                result = k8s.deploy(payload)
            else:
                result = ecs.deploy(payload)

            final_status = "ROLLED_BACK" if is_rollback else result.get("status", "HEALTHY")
            cb.send_signed(
                "PATCH",
                f"/internal/v1/deployments/{payload.deploymentId}/status",
                {
                    "status": final_status,
                    "externalResourceId": result.get("externalResourceId"),
                    "serviceEndpoint": result.get("serviceEndpoint"),
                },
            )
        except Exception as exc:
            fail_status = "ROLLBACK_FAILED" if is_rollback else "FAILED"
            logger.error("Deployment %s failed: %s", payload.deploymentId, exc)
            try:
                cb.send_signed(
                    "PATCH",
                    f"/internal/v1/deployments/{payload.deploymentId}/status",
                    {"status": fail_status, "failureReason": str(exc)},
                )
            except Exception as cb_exc:
                logger.error("Failed to send deployment failure callback: %s", cb_exc)

    @bp.post("/internal/v1/jobs/deploy")
    @require_hmac
    def submit_deploy():
        try:
            payload = DeployJobPayload.model_validate_json(request.get_data(as_text=True))
        except ValidationError as exc:
            return jsonify({"success": False, "error": "VALIDATION_ERROR", "details": exc.errors(include_context=False)}), 400
        pool.submit(_run_deploy, payload, False)
        return jsonify({"accepted": True, "deploymentId": payload.deploymentId}), 202

    @bp.post("/internal/v1/jobs/rollback")
    @require_hmac
    def submit_rollback():
        try:
            payload = DeployJobPayload.model_validate_json(request.get_data(as_text=True))
        except ValidationError as exc:
            return jsonify({"success": False, "error": "VALIDATION_ERROR", "details": exc.errors(include_context=False)}), 400
        pool.submit(_run_deploy, payload, True)
        return jsonify({"accepted": True, "deploymentId": payload.deploymentId, "rollback": True}), 202

    @bp.post("/internal/v1/jobs/scale")
    @require_hmac
    def scale_workload():
        try:
            payload = ScaleJobPayload.model_validate_json(request.get_data(as_text=True))
        except ValidationError as exc:
            return jsonify({"success": False, "error": "VALIDATION_ERROR", "details": exc.errors(include_context=False)}), 400
        try:
            result: dict[str, Any] = k8s.scale(payload) if payload.targetType == "KUBERNETES" else ecs.scale(payload)
            return jsonify(result), 200
        except Exception as exc:
            return jsonify({"success": False, "error": "SCALE_FAILED", "message": str(exc)}), 502

    @bp.get("/internal/v1/k8s/resources")
    @require_hmac
    def list_k8s_resources():
        ns = request.args.get("namespace", cfg.k8s_default_namespace)
        try:
            return jsonify(k8s.list_resources(ns)), 200
        except Exception as exc:
            return (
                jsonify({
                    "providerStatus": "CLUSTER_UNREACHABLE",
                    "namespace": ns,
                    "diagnostic": str(exc),
                    "deployments": [],
                    "pods": [],
                    "services": [],
                }),
                200,
            )

    @bp.get("/internal/v1/k8s/pods/<pod_name>/logs")
    @require_hmac
    def pod_logs(pod_name: str):
        ns = request.args.get("namespace", cfg.k8s_default_namespace)
        tail = min(int(request.args.get("tail", "200")), 1000)
        try:
            return jsonify(k8s.get_pod_logs(ns, pod_name, tail_lines=tail)), 200
        except Exception as exc:
            return (
                jsonify({
                    "providerStatus": "CLUSTER_UNREACHABLE",
                    "namespace": ns,
                    "podName": pod_name,
                    "diagnostic": str(exc),
                    "lines": [],
                }),
                200,
            )

    app.register_blueprint(bp)
    return app
