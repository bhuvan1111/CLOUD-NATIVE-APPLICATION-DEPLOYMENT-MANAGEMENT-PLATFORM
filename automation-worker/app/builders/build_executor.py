import base64
import json
import os
import shutil
import subprocess
import tempfile
import time
from datetime import datetime, timezone
from pathlib import Path
from typing import Any

import boto3
import requests
from botocore.exceptions import BotoCoreError, ClientError

from app.core.config import WorkerConfig
from app.core.logging import scrub_secrets
from app.core.schemas import BuildJobPayload
from app.core.security import sign_internal_payload
from app.storage.storage_uploader import ArtifactStorageUploader


class BuildPipelineError(RuntimeError):
    """Explicit pipeline failure with diagnostic context."""


class CallbackClient:
    def __init__(self, config: WorkerConfig):
        self.config = config

    def send_signed(self, method: str, path: str, payload: dict[str, Any]) -> None:
        raw_json = json.dumps(payload, separators=(",", ":"))
        ts = int(time.time())
        sig = sign_internal_payload(self.config.worker_hmac_secret, ts, raw_json)
        url = f"{self.config.backend_callback_base_url}{path}"
        headers = {
            "Content-Type": "application/json",
            "X-CloudOps-Timestamp": str(ts),
            "X-CloudOps-Signature": sig,
        }
        resp = requests.request(method, url, data=raw_json, headers=headers, timeout=8)
        resp.raise_for_status()


def parse_trivy_report(report_json: dict[str, Any]) -> tuple[int, int]:
    critical = 0
    high = 0
    for result in report_json.get("Results", []):
        for vuln in result.get("Vulnerabilities", []) or []:
            sev = str(vuln.get("Severity", "")).upper()
            if sev == "CRITICAL":
                critical += 1
            elif sev == "HIGH":
                high += 1
    return critical, high


class BuildExecutor:
    def __init__(
        self,
        config: WorkerConfig,
        logger,
        callback_client: CallbackClient | None = None,
        storage_uploader: ArtifactStorageUploader | None = None,
    ):
        self.config = config
        self.logger = logger
        self.callback = callback_client or CallbackClient(config)
        self.storage = storage_uploader or ArtifactStorageUploader(
            config.local_artifact_dir, config.aws_region
        )

    def execute_build(self, payload: BuildJobPayload) -> dict[str, Any]:
        logs: list[dict[str, Any]] = []
        seq = 10

        def add_log(step: str, level: str, message: str) -> None:
            nonlocal seq
            seq += 1
            entry = {
                "sequenceNo": seq,
                "stepName": step,
                "logLevel": level,
                "message": scrub_secrets(message),
                "loggedAt": datetime.now(timezone.utc).isoformat(),
            }
            logs.append(entry)
            self.logger.info("[%s][%s] %s", payload.buildJobId, step, entry["message"])

        def flush_logs() -> None:
            if not logs:
                return
            try:
                self.callback.send_signed(
                    "POST",
                    f"/internal/v1/builds/{payload.buildJobId}/logs",
                    {"lines": logs},
                )
                logs.clear()
            except Exception as exc:
                self.logger.warning("Failed to flush logs for %s: %s", payload.buildJobId, exc)

        def update_status(status: str, **extra: Any) -> None:
            body: dict[str, Any] = {"status": status, **extra}
            self.callback.send_signed(
                "PATCH",
                f"/internal/v1/builds/{payload.buildJobId}/status",
                body,
            )

        collected_text: list[str] = []

        def record(step: str, level: str, msg: str) -> None:
            collected_text.append(f"{datetime.now(timezone.utc).isoformat()} [{step}] {level}: {scrub_secrets(msg)}")
            add_log(step, level, msg)

        workspace_dir = tempfile.mkdtemp(prefix=f"cloudops-build-{payload.buildNumber}-")
        try:
            # Step 1: Clone source repository
            update_status("CLONING")
            record("CLONE", "INFO", f"Cloning {payload.cloneUrl} (branch={payload.branch}) into isolated workspace")
            flush_logs()

            commit_sha = self._clone_repository(payload, workspace_dir)
            record("CLONE", "INFO", f"Checked out commit {commit_sha}")

            # Step 2: Validate Dockerfile exists inside isolated repo root
            repo_root = Path(workspace_dir).resolve()
            dockerfile_full = (repo_root / payload.dockerfilePath).resolve()
            if not str(dockerfile_full).startswith(str(repo_root)) or not dockerfile_full.is_file():
                raise BuildPipelineError(
                    f"Dockerfile not found at '{payload.dockerfilePath}' inside repository."
                )

            # Step 3: Build Docker image with resource limits
            update_status("BUILDING", commitSha=commit_sha)
            short_sha = commit_sha[:8] if commit_sha and commit_sha != "HEAD" else "head"
            image_tag = f"{payload.projectSlug}-{short_sha}-{payload.buildNumber}"
            registry_uri = self._resolve_registry(payload)
            full_image_ref = f"{registry_uri}/{payload.projectSlug}:{image_tag}"

            record("DOCKER_BUILD", "INFO", f"Building Docker image {full_image_ref}")
            flush_logs()

            image_digest, size_bytes, build_output = self._build_docker_image(
                dockerfile_full.parent, dockerfile_full, full_image_ref
            )
            for line in build_output.splitlines()[-30:]:
                if line.strip():
                    record("DOCKER_BUILD", "INFO", line)

            # Step 4: Vulnerability Scan (Trivy)
            update_status("SCANNING", commitSha=commit_sha)
            record("TRIVY_SCAN", "INFO", f"Scanning {full_image_ref} for OS/library CVEs")
            flush_logs()

            scan_status, critical_vulns, high_vulns, scan_report_json = self._run_trivy_scan(full_image_ref)
            scan_key = f"scans/{payload.projectSlug}/build-{payload.buildNumber}-trivy.json"
            scan_uri = self.storage.upload_text(
                payload.storageProvider,
                scan_key,
                json.dumps(scan_report_json, indent=2),
                s3_bucket=payload.s3Bucket,
                content_type="application/json",
            )
            record(
                "TRIVY_SCAN",
                "WARN" if critical_vulns > 0 else "INFO",
                f"Scan status={scan_status}, critical={critical_vulns}, high={high_vulns}",
            )

            if self.config.trivy_fail_on_critical and critical_vulns > 0:
                raise BuildPipelineError(
                    f"Security gate failed: {critical_vulns} CRITICAL vulnerabilities detected in {full_image_ref}."
                )

            # Step 5: Push image to ECR if ecrRegistry is configured
            if payload.ecrRegistry:
                update_status("PUSHING", commitSha=commit_sha)
                record("ECR_PUSH", "INFO", f"Authenticating and pushing {full_image_ref} to AWS ECR")
                flush_logs()
                self._push_to_ecr(full_image_ref)
                record("ECR_PUSH", "INFO", f"Successfully pushed {full_image_ref}")
            elif self.config.local_registry:
                update_status("PUSHING", commitSha=commit_sha)
                record("REGISTRY_PUSH", "INFO", f"Pushing {full_image_ref} to local OCI registry")
                flush_logs()
                self._push_to_local_registry(full_image_ref)
                record("REGISTRY_PUSH", "INFO", f"Successfully pushed {full_image_ref}")

            log_key = f"builds/{payload.projectSlug}/build-{payload.buildNumber}.log"
            log_uri = self.storage.upload_text(
                payload.storageProvider,
                log_key,
                "\n".join(collected_text),
                s3_bucket=payload.s3Bucket,
            )
            flush_logs()

            update_status(
                "SUCCEEDED",
                commitSha=commit_sha,
                logStorageUri=log_uri,
                image={
                    "registryUri": f"{registry_uri}/{payload.projectSlug}",
                    "imageTag": image_tag,
                    "imageDigest": image_digest,
                    "sizeBytes": size_bytes,
                    "scanStatus": scan_status,
                    "criticalVulns": critical_vulns,
                    "highVulns": high_vulns,
                    "scanReportUri": scan_uri,
                },
            )
            return {"status": "SUCCEEDED", "imageRef": full_image_ref, "logUri": log_uri}

        except Exception as exc:
            safe_err = scrub_secrets(str(exc))
            record("ERROR", "ERROR", safe_err)
            log_uri = None
            try:
                log_key = f"builds/{payload.projectSlug}/build-{payload.buildNumber}-failed.log"
                log_uri = self.storage.upload_text(
                    payload.storageProvider,
                    log_key,
                    "\n".join(collected_text),
                    s3_bucket=payload.s3Bucket,
                )
            except Exception as upload_exc:
                self.logger.warning("Could not archive failed build logs: %s", upload_exc)
            flush_logs()
            try:
                update_status("FAILED", errorSummary=safe_err, logStorageUri=log_uri)
            except Exception as cb_exc:
                self.logger.error("Failed to report FAILED status for %s: %s", payload.buildJobId, cb_exc)
            return {"status": "FAILED", "error": safe_err}
        finally:
            shutil.rmtree(workspace_dir, ignore_errors=True)

    def _resolve_registry(self, payload: BuildJobPayload) -> str:
        if payload.ecrRegistry:
            return payload.ecrRegistry.rstrip("/")
        if self.config.local_registry:
            return self.config.local_registry
        return "local.registry/cloudops"

    def _push_to_local_registry(self, image_ref: str) -> None:
        proc = subprocess.run(
            ["docker", "push", image_ref],
            capture_output=True,
            text=True,
            timeout=300,
        )
        if proc.returncode != 0:
            raise BuildPipelineError(
                f"REGISTRY_PUSH_FAILED: {scrub_secrets((proc.stderr or proc.stdout)[-1500:])}"
            )

    def _clone_repository(self, payload: BuildJobPayload, target_dir: str) -> str:
        clone_url = payload.cloneUrl
        if payload.gitToken:
            clone_url = clone_url.replace("https://", f"https://x-access-token:{payload.gitToken}@", 1)

        env = {**os.environ, "GIT_TERMINAL_PROMPT": "0"}
        cmd = [
            "git",
            "clone",
            "--depth",
            "1",
            "--branch",
            payload.branch,
            clone_url,
            target_dir,
        ]
        proc = subprocess.run(cmd, capture_output=True, text=True, timeout=120, env=env)
        if proc.returncode != 0:
            raise BuildPipelineError(f"Git clone failed: {scrub_secrets(proc.stderr or proc.stdout)}")

        sha_proc = subprocess.run(
            ["git", "-C", target_dir, "rev-parse", "HEAD"],
            capture_output=True,
            text=True,
            timeout=15,
        )
        return sha_proc.stdout.strip() if sha_proc.returncode == 0 else payload.commitSha

    def _build_docker_image(self, context_dir: Path, dockerfile: Path, image_ref: str) -> tuple[str, int, str]:
        if shutil.which("docker") is None:
            raise BuildPipelineError(
                "DOCKER_DAEMON_UNAVAILABLE: 'docker' CLI is not installed or unavailable on PATH."
            )
        cmd = [
            "docker",
            "build",
            "-f",
            str(dockerfile),
            "-t",
            image_ref,
            "--memory",
            self.config.docker_memory_limit,
            str(context_dir),
        ]
        # Classic builder honours --memory and does not require the buildx plugin.
        build_env = {**os.environ, "DOCKER_BUILDKIT": os.getenv("DOCKER_BUILDKIT", "0")}
        proc = subprocess.run(cmd, capture_output=True, text=True, timeout=600, env=build_env)
        combined = f"{proc.stdout}\n{proc.stderr}".strip()
        if proc.returncode != 0:
            raise BuildPipelineError(f"Docker build failed: {scrub_secrets(combined[-1500:])}")

        inspect = subprocess.run(
            ["docker", "image", "inspect", image_ref, "--format", "{{.Id}}|{{.Size}}"],
            capture_output=True,
            text=True,
            timeout=15,
        )
        digest = "sha256:unknown"
        size_bytes = 0
        if inspect.returncode == 0 and "|" in inspect.stdout:
            parts = inspect.stdout.strip().split("|", 1)
            digest = parts[0]
            try:
                size_bytes = int(parts[1])
            except ValueError:
                size_bytes = 0
        return digest, size_bytes, combined

    def _run_trivy_scan(self, image_ref: str) -> tuple[str, int, int, dict[str, Any]]:
        trivy_bin = shutil.which(self.config.trivy_binary)
        if trivy_bin is None:
            return (
                "SCANNER_UNAVAILABLE",
                0,
                0,
                {
                    "status": "SCANNER_UNAVAILABLE",
                    "diagnostic": f"Trivy binary '{self.config.trivy_binary}' not found on host.",
                    "image": image_ref,
                },
            )
        proc = subprocess.run(
            [trivy_bin, "image", "--format", "json", "--quiet", image_ref],
            capture_output=True,
            text=True,
            timeout=180,
        )
        if proc.returncode != 0:
            raise BuildPipelineError(f"Trivy scan execution failed: {scrub_secrets(proc.stderr)}")
        report = json.loads(proc.stdout or "{}")
        crit, high = parse_trivy_report(report)
        status = "BLOCKED_CRITICAL_CVE" if crit > 0 else "PASSED"
        return status, crit, high, report

    def _push_to_ecr(self, image_ref: str, ecr_client=None) -> None:
        registry_host = image_ref.split("/", 1)[0]
        client = ecr_client or boto3.client("ecr", region_name=self.config.aws_region)
        try:
            auth_resp = client.get_authorization_token()
            auth_data = auth_resp["authorizationData"][0]
            decoded = base64.b64decode(auth_data["authorizationToken"]).decode("utf-8")
            username, password = decoded.split(":", 1)
        except (ClientError, BotoCoreError, KeyError, IndexError) as exc:
            raise BuildPipelineError(f"ECR_AUTH_FAILED: Unable to obtain ECR authorization token: {exc}") from exc

        login_proc = subprocess.run(
            ["docker", "login", "--username", username, "--password-stdin", registry_host],
            input=password,
            capture_output=True,
            text=True,
            timeout=30,
        )
        if login_proc.returncode != 0:
            raise BuildPipelineError(f"ECR_LOGIN_FAILED: {scrub_secrets(login_proc.stderr)}")

        push_proc = subprocess.run(
            ["docker", "push", image_ref],
            capture_output=True,
            text=True,
            timeout=300,
        )
        if push_proc.returncode != 0:
            raise BuildPipelineError(f"ECR_PUSH_FAILED: {scrub_secrets(push_proc.stderr)}")
