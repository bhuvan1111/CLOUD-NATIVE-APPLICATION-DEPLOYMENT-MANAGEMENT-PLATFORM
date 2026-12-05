# CloudOps Security Architecture & Hardening Guide

## 1. Implemented Security Controls

| Layer | Control | Implementation |
| :--- | :--- | :--- |
| **Password Storage** | Salted adaptive hashing | BCrypt cost factor 12 (`SecurityConfig.passwordEncoder`) |
| **Session Auth** | Short-lived JWT + Rotating Refresh Tokens | 15-min HS256 JWT access tokens + 7-day SHA-256 hashed refresh tokens in PostgreSQL (`refresh_tokens`) with immediate logout revocation |
| **Authorization** | RBAC + Ownership (IDOR Prevention) | `@PreAuthorize("hasRole('ADMIN')")` on `/api/v1/admin/**` + `ProjectAuthorizationService` verifying owner or admin on every project/env/build/deployment call |
| **Integration Secrets** | Authenticated Encryption at Rest | GitHub PATs and webhook secrets encrypted via **AES-256-GCM** (`AesGcmSecretService`) with unique 96-bit random IV per secret; never returned in API responses |
| **Webhook Integrity** | Constant-Time HMAC-SHA256 | `GitHubWebhookController` verifies `X-Hub-Signature-256` against raw request bytes using `MessageDigest.isEqual` |
| **Internal Service Auth** | Replay-Protected HMAC | Control Plane ↔ Python Worker requests signed with `X-CloudOps-Timestamp` (60-second window) + `X-CloudOps-Signature` (`v1=HMAC-SHA256`) |
| **Abuse Protection** | Sliding-Window Rate Limiting | `RateLimitingFilter` throttles `/api/v1/auth/**` (30 req/min default) and `/api/v1/webhooks/**` (60 req/min default) with HTTP `429` |
| **Log & Error Hygiene** | Credential Scrubbing | `LogSanitizer.scrub()` (Java) & `scrub_secrets()` (Python) redact `ghp_*`, `github_pat_*`, `AKIA*`, `Bearer *`, and URL basic-auth credentials |
| **Build Isolation** | No Arbitrary Shell Execution | Java API never executes shell commands; Python worker clones/builds inside isolated ephemeral directories with `--memory` bounds and path-traversal checks |
| **Container Security** | Non-Root Multi-Stage Images + CVE Gate | Backend, Worker, Frontend, and Sample Workload run as non-root UID `10001`/`101` with dropped Linux capabilities (`drop: ["ALL"]`) and Trivy `CRITICAL` CVE blocking |
| **AWS Least Privilege** | Scoped IAM & Encrypted S3 | S3 public access blocked, `SSE-S3` (`AES256`) enforced, IAM policies scoped to bucket/ECR ARNs |

## 2. Known Security Assumptions & Limitations

1. **Docker Build Daemon Isolation (`docker:dind`)**: In local Docker Compose, the Python worker connects to an isolated `docker:27-dind` container over a private bridge network rather than mounting the host `/var/run/docker.sock`. For multi-tenant untrusted builds in production, migrate builds to rootless BuildKit / Kaniko / AWS CodeBuild inside isolated VPC subnets.
2. **HTTPS Termination**: Local development uses HTTP on `localhost`. Production deployments MUST terminate TLS 1.2+ at the AWS Application Load Balancer (ACM certificate) or Kubernetes Ingress Controller (`cert-manager`) and restrict `CORS_ALLOWED_ORIGINS` to HTTPS origins.
3. **Secret Injection**: Production deployments must inject `JWT_SECRET`, `CLOUDOPS_ENCRYPTION_KEY`, and `WORKER_HMAC_SECRET` via AWS Secrets Manager or encrypted Kubernetes SealedSecrets/ExternalSecrets rather than `.env` files.
4. **H2/Mock Never Used for Prod**: All environments require PostgreSQL with `ddl-auto: validate`.
