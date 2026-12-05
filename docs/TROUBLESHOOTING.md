# CloudOps Troubleshooting & Failure Recovery Playbook

This guide documents all 14 operational failure scenarios, their root causes, diagnostic signals, and verified recovery procedures.

| # | Failure Mode | Diagnostic Signal / Error Code | Root Cause | Recovery Procedure |
| :--- | :--- | :--- | :--- | :--- |
| 1 | **Invalid Login** | `401 AUTHENTICATION_FAILED` | Wrong password, deactivated account, or mistyped identifier | Verify email/username; if locked/deactivated, an admin restores `active=true` via `PATCH /api/v1/admin/users/{id}/status`. |
| 2 | **Expired JWT** | `401 UNAUTHORIZED` (`Access token is invalid or expired`) | 15-minute access token expired | Frontend Axios interceptor automatically calls `POST /api/v1/auth/refresh`; if refresh token expired (7d), sign in again. |
| 3 | **Database Connection Failure** | `503 DATABASE_UNAVAILABLE` | PostgreSQL stopped, wrong `POSTGRES_HOST`/`PORT`, or pool exhausted | Check `pg_isready` / Docker `postgres` healthcheck, verify credentials in `.env`, and restart database service. |
| 4 | **GitHub Webhook Auth Failure** | `401 GITHUB_WEBHOOK_SIGNATURE_INVALID` | Mismatched webhook secret in GitHub vs CloudOps | Re-save identical webhook secret in Project -> Repository Settings and GitHub repo Webhooks (`application/json`). |
| 5 | **Docker Build Failure** | Build status `FAILED` + `[DOCKER_BUILD]` logs | Syntax error in `Dockerfile`, missing file, or `DOCKER_DAEMON_UNAVAILABLE` | Inspect scrubbed logs on Build History page, fix `Dockerfile`, or start Docker Desktop / `dind` container. |
| 6 | **ECR Auth Failure** | `ECR_AUTH_FAILED` | Missing `ecr:GetAuthorizationToken` IAM permission or expired AWS SSO | Verify IAM task role includes `ecr:GetAuthorizationToken` and `AWS_REGION` matches registry URI. |
| 7 | **ECS Deployment Failure** | `FAILED` + `ECS_DEPLOYMENT_FAILED` | Missing `ECS_EXECUTION_ROLE_ARN`, invalid subnet/SG, or task crash | Check CloudWatch `/ecs/...` logs, fix task definition/image, and click **Rollback** to last `HEALTHY` revision. |
| 8 | **Kubernetes Pod Crash** | `K8S_POD_FAILURE` (`CrashLoopBackOff` / `ImagePullBackOff`) | App crashing on startup or image missing from `kind` node | Check Application Logs (`/infrastructure/k8s/pods/{name}/logs`), verify port/env vars, or `kind load docker-image ...`. |
| 9 | **Missing Environment Variables** | Startup `IllegalStateException` | `JWT_SECRET < 32 bytes` or `CLOUDOPS_ENCRYPTION_KEY != 32 bytes` | Generate valid keys per `docs/LOCAL_SETUP.md` and restart service. |
| 10 | **S3 Permission Denial** | `403 S3_ACCESS_DENIED` | Bucket policy or IAM role lacks `s3:PutObject`/`s3:GetObject` | Run `terraform apply` on `modules/iam` and verify `S3_BUCKET_NAME` matches IAM ARN. |
| 11 | **Lambda Execution Failure** | CloudWatch error + `PARTIAL_FAILURE` | Missing S3/ECR permissions or malformed EventBridge event | Inspect `/aws/lambda/cloudops-*-cleanup` logs in CloudWatch and re-run after fixing IAM policy. |
| 12 | **CI/CD Pipeline Failure** | GitHub Actions red status on `ci-gate` or Trivy | Failing JUnit/Pytest/Vitest check or `CRITICAL` CVE detected | Fix failing test or upgrade vulnerable base image/package before re-pushing to `main`. |
| 13 | **Health Check Failure** | Container unhealthy / K8s readiness probe failing | `/actuator/health` or `/healthz` returning non-200 or port mismatch | Align `containerPort` in Environment settings with the app's exposed port. |
| 14 | **Rollback Failure** | `ROLLBACK_FAILED` or `422 ROLLBACK_IMAGE_UNAVAILABLE` | Target image pruned or target cluster unreachable | Verify cluster connectivity, or trigger a fresh build (`POST /api/v1/projects/{id}/builds`) and deploy the new image. |
