# CloudOps Testing & Verification Strategy

## 1. Multi-Layer Test Architecture

| Layer | Framework | Scope | Execution Command |
| :--- | :--- | :--- | :--- |
| **Java Core & Security** | JUnit 5 + Mockito | AES-256-GCM encryption/tamper rejection, HMAC-SHA256 replay window, secret scrubbing, DB/S3/config failure handlers | `cd backend-api && mvn test -B` |
| **Java Integration (Real DB)** | Spring Boot Test + MockMvc + PostgreSQL + Flyway | Full `V1`–`V4` schema migration, JWT lifecycle & refresh rotation, RBAC (`ROLE_ADMIN` vs `ROLE_DEVELOPER`), IDOR protection, encrypted repo tokens, webhook HMAC verification, worker callbacks, deployment & rollback | `cd backend-api && mvn test -B` |
| **Python Automation Worker** | Pytest + `botocore.stub.Stubber` + Ruff | Flask internal API, HMAC verification, Pydantic path-traversal validation, Docker build failure & secret scrubbing, ECR auth failure, S3 `AccessDenied`, ECS Fargate rollout & failure, K8s `CrashLoopBackOff` detection | `cd automation-worker && pytest -v` |
| **AWS Lambda Functions** | Pytest + `botocore.stub.Stubber` | Expired S3/ECR cleanup, Lambda `AccessDenied` failure, EventBridge ECS abnormal-stop SNS notification | `cd automation-worker && pytest -v` |
| **React Frontend** | Vitest + React Testing Library + TypeScript | Reusable components, login API error states, registration form validation, authenticated project listing, strict `tsc --noEmit` & Vite production bundle | `cd frontend && npm run lint && npm test && npm run build` |
| **Infrastructure as Code** | Terraform CLI | HCL formatting (`fmt -check`) & module graph validation (`validate`) for both `dev` and `prod` | `terraform fmt -check -recursive && terraform validate` |

## 2. Failure & Recovery Verification Matrix (14 Scenarios)

1. **Invalid Login:** `AuthAndRbacIntegrationTest` verifies HTTP `401 AUTHENTICATION_FAILED` + audit failure record without secret leakage.
2. **Expired JWT:** `AuthAndRbacIntegrationTest` submits an expired JWT (`401 UNAUTHORIZED`) and recovers via `POST /api/v1/auth/refresh` token rotation.
3. **Database Connection Failure:** `FailureRecoveryIntegrationTest` verifies `DataAccessResourceFailureException` maps to HTTP `503 DATABASE_UNAVAILABLE` with sanitized error message.
4. **GitHub Webhook HMAC Failure:** `ProjectBuildDeploymentIntegrationTest` verifies invalid `X-Hub-Signature-256` returns `401 GITHUB_WEBHOOK_SIGNATURE_INVALID` and logs an `AUDIT_EVENT` with outcome `DENIED`.
5. **Docker Build Failure & Secret Scrubbing:** `test_failure_recovery.py::test_docker_build_failure_and_secret_scrubbing` verifies failed builds redact `ghp_*` tokens and emit `FAILED` status callbacks.
6. **ECR Auth Failure:** `test_failure_recovery.py::test_ecr_auth_failure_reports_explicit_error` verifies `ECR_AUTH_FAILED` is surfaced explicitly when `GetAuthorizationToken` denies access.
7. **ECS Deployment Failure:** `test_failure_recovery.py::test_ecs_deployment_and_failure_handling` verifies `ECS_DEPLOYMENT_FAILED` on `ClientException`.
8. **Kubernetes Pod Crash:** `test_failure_recovery.py::test_k8s_crashloopbackoff_detection_raises_explicit_error` verifies `CrashLoopBackOff` detection aborts rollout early with `K8S_POD_FAILURE`.
9. **Missing Environment Variables:** `FailureRecoveryIntegrationTest` verifies invalid `JWT_SECRET` / `CLOUDOPS_ENCRYPTION_KEY` fail fast on startup with `IllegalStateException`.
10. **S3 Permission Denial:** Verified in both Java (`FailureRecoveryIntegrationTest` -> `403 S3_ACCESS_DENIED`) and Python (`test_s3_permission_denial_raises_explicit_error`).
11. **Lambda Execution Failure:** `test_lambda_artifact_cleanup_and_failure` verifies explicit exception propagation when `RAISE_ON_ERROR=true`.
12. **CI/CD Pipeline Failure Gate:** `.github/workflows/cd.yml` runs `needs: ci-gate` and Trivy `exit-code: "1"` on `CRITICAL` CVEs so failing tests or vulnerable images block deployment.
13. **Health Check Failure:** Dockerfiles (`HEALTHCHECK`), Kubernetes (`livenessProbe`/`readinessProbe`), ECS target group health checks, and `cd.yml` post-deploy `/actuator/health` probe prevent routing to unhealthy containers.
14. **Rollback & Rollback Failure Recovery:** `ProjectBuildDeploymentIntegrationTest` verifies revision-based rollback, while `DeploymentService` and `routes.py` transition failed rollbacks to `ROLLBACK_FAILED` without overwriting prior healthy revision metadata.
