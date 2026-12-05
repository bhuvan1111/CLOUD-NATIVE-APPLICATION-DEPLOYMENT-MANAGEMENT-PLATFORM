import os
from dataclasses import dataclass


@dataclass(frozen=True)
class WorkerConfig:
    port: int
    worker_hmac_secret: str
    backend_callback_base_url: str
    max_concurrent_jobs: int
    docker_memory_limit: str
    docker_cpu_quota: int
    trivy_binary: str
    trivy_fail_on_critical: bool
    local_artifact_dir: str
    aws_region: str
    k8s_in_cluster: bool
    k8s_default_namespace: str
    # Optional plain OCI registry (e.g. localhost:5000) used for local Kubernetes
    # development when AWS ECR is not configured. Empty disables local pushes.
    local_registry: str = ""

    @classmethod
    def from_env(cls) -> "WorkerConfig":
        secret = os.getenv(
            "WORKER_HMAC_SECRET",
            "cloudops-local-dev-worker-hmac-secret-at-least-32-chars",
        )
        if len(secret) < 16:
            raise ValueError("WORKER_HMAC_SECRET must be at least 16 characters.")

        return cls(
            port=int(os.getenv("WORKER_PORT", "5001")),
            worker_hmac_secret=secret,
            backend_callback_base_url=os.getenv("BACKEND_CALLBACK_BASE_URL", "http://localhost:8080").rstrip("/"),
            max_concurrent_jobs=int(os.getenv("WORKER_MAX_CONCURRENT_JOBS", "4")),
            docker_memory_limit=os.getenv("DOCKER_BUILD_MEMORY_LIMIT", "512m"),
            docker_cpu_quota=int(os.getenv("DOCKER_BUILD_CPU_QUOTA", "100000")),
            trivy_binary=os.getenv("TRIVY_BINARY", "trivy"),
            trivy_fail_on_critical=os.getenv("TRIVY_FAIL_ON_CRITICAL", "true").lower() == "true",
            local_artifact_dir=os.getenv("LOCAL_ARTIFACT_DIR", "./artifacts"),
            aws_region=os.getenv("AWS_REGION", "ap-south-1"),
            k8s_in_cluster=os.getenv("K8S_IN_CLUSTER", "false").lower() == "true",
            k8s_default_namespace=os.getenv("K8S_DEFAULT_NAMESPACE", "cloudops-apps"),
            local_registry=os.getenv("LOCAL_REGISTRY", "").strip().rstrip("/"),
        )
