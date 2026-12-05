# CloudOps – Career, Resume & Interview Defense Pack

> Every claim in this document reflects modules, tests, and infrastructure configurations genuinely implemented and verified in this repository.

---

## 1. One-Page ATS-Friendly Resume Entry

**CLOUDOPS – CLOUD-NATIVE APPLICATION DEPLOYMENT & MANAGEMENT PLATFORM** | *Java 21, Spring Boot 3, Python 3.12, React, TypeScript, PostgreSQL, Docker, Kubernetes, Terraform, AWS*

- Architected and built a two-plane PaaS control plane and isolated execution engine separating transactional REST APIs (**Java 21 / Spring Boot 3.4**) from containerized build/deployment workers (**Python 3.12 / Flask**) communicating over replay-protected HMAC-SHA256 callbacks (`X-CloudOps-Timestamp` + constant-time signature check).
- Designed a normalized 14-table **PostgreSQL** schema managed with versioned **Flyway** migrations (`ddl-auto: validate`), implementing BCrypt-hashed passwords, short-lived HS256 JWTs with SHA-256 hashed rotating refresh tokens, role-based access control (`ROLE_ADMIN`/`ROLE_DEVELOPER`), and **AES-256-GCM** encrypted GitHub PAT/webhook secrets.
- Implemented GitHub REST branch synchronization and `X-Hub-Signature-256` webhook validation to queue asynchronous Docker image builds, Trivy CVE vulnerability scans, and automated secret-scrubbed log archiving to **AWS S3** (with explicit `LOCAL_FS` dev parity).
- Built dual-target deployment orchestration supporting rolling updates, scaling, and revision rollbacks across **Kubernetes** (`Deployment`, `Service`, `Ingress`, `HPA`, probes, non-root `securityContext`) and **AWS ECS Fargate** (`boto3` task definitions/services), backed by **Prometheus/Grafana** and **AWS CloudWatch** telemetry queries.
- Authored modular **Terraform** IaC (`network`, `iam`, `s3`, `ecr`, `ecs`, `lambda`, `monitoring`) with student-budget cost guardrails (\$5 monthly AWS Budget, zero NAT Gateway in `dev`, 7-day CloudWatch retention) and **GitHub Actions** CI/CD pipelines gated by JUnit 5, Pytest, Vitest, Ruff, and Trivy scans.
- Built a responsive 15-screen **React 18 + TypeScript + Tailwind CSS** SaaS console using React Query and an automatic token-refresh Axios interceptor.

---

## 2. 5-Minute Live Demonstration Script

1. **0:00 – 0:45 (Problem & Architecture):** Show `docs/ARCHITECTURE.md` Mermaid diagram. Explain why the Java Spring Boot control plane never runs `git` or `docker` directly—delegating isolated builds to the Python Flask worker over HMAC-signed async jobs (`202 Accepted`).
2. **0:45 – 1:45 (Auth, RBAC & Project Setup):** Register/log in on the React UI (`/login`), create a project (`/projects`), configure a `DEV` Kubernetes environment (`/projects/:id`), and link a GitHub repository (`/projects/:id/repository`) showing `hasAccessToken: true` (encrypted via AES-256-GCM, never returned in plaintext).
3. **1:45 – 3:00 (Build Pipeline, Secret Scrubbing & Webhooks):** Trigger a build (or send a signed GitHub push webhook), inspect `/builds` live log streaming, and demonstrate how leaked token patterns (`ghp_*`) are automatically redacted to `[REDACTED]`.
4. **3:00 – 4:15 (Kubernetes / ECS Deployment, Rollback & Honest Telemetry):** Open `/deployments` to trigger a deployment and demonstrate one-click revision rollback. Visit `/infrastructure/kubernetes`, `/infrastructure/aws`, and `/monitoring` to show live cluster/cloud inspection and explicit diagnostics when external credentials are absent.
5. **4:15 – 5:00 (IaC, CI/CD & Cost Discipline):** Briefly walk through `.github/workflows/cd.yml` (Trivy CRITICAL CVE gate + OIDC) and `infra/terraform/environments/dev/main.tf` showing how NAT Gateways and 24/7 ALBs are avoided in `dev` to protect student budgets.

---

## 3. 12-Slide Technical Presentation Outline

1. Title & Product Vision (CloudOps PaaS Control Plane)
2. Problem Statement & Real-World Motivation
3. High-Level System Architecture (Java Control Plane + Python Execution Plane)
4. Security-by-Design (BCrypt vs AES-256-GCM, JWT Rotation, HMAC Webhooks, Log Scrubbing)
5. Database Engineering (14-Table Normalized PostgreSQL Schema + Flyway Governance)
6. Isolated Build & Trivy Vulnerability Scanning Pipeline
7. Dual Deployment Orchestration (Kubernetes `kind` vs AWS ECS Fargate)
8. AWS S3 Artifact Lifecycle & Serverless Lambda Maintenance
9. Observability Architecture (Prometheus/Grafana + CloudWatch)
10. Frontend SaaS UX (15-Screen React + TypeScript + TanStack Query Console)
11. CI/CD & Cost-Optimized Terraform IaC (Dev vs Prod Profiles)
12. Automated Testing, 14 Failure-Recovery Scenarios & Lessons Learned

---

## 4. Beginner-Friendly Guide to Every Technology Used

- **Java 21 + Spring Boot 3.4:** Enterprise backend framework handling HTTP routing, validation, dependency injection, database transactions, and Spring Security JWT filters.
- **Flyway:** Version-controls SQL schema changes (`V1__...`, `V2__...`) so database tables match JPA entities predictably across dev, CI, and prod.
- **AES-256-GCM vs. BCrypt:** BCrypt is a *one-way* hash used for user passwords (we only check if login matches). AES-256-GCM is *two-way authenticated encryption* used for GitHub tokens because the Python worker needs the decrypted token at build time to clone private repos.
- **Python 3.12 + Flask + Pydantic:** Lightweight HTTP worker that validates incoming JSON strictly with Pydantic and runs `docker`, `kubernetes`, and AWS `boto3` SDK calls outside the Java JVM.
- **Docker Multi-Stage Builds + Non-Root:** Stage 1 compiles code (heavy JDK/Node tools); Stage 2 copies only the built `.jar` or static HTML into a tiny runtime image running as non-root UID `10001`.
- **Kubernetes (`kind`) vs. AWS ECS Fargate:** `kind` runs a real Kubernetes control plane inside local Docker containers at \$0 cost; ECS Fargate runs serverless containers in AWS without managing EC2 nodes.
- **Terraform:** Declarative Infrastructure as Code that creates/destroys VPCs, IAM roles, S3 buckets, ECR repos, ECS services, Lambdas, and CloudWatch alarms reproducibly.

---

## 5. Top 15 Technical Interview Questions & Strong Answers

1. **Why use both Java Spring Boot and Python Flask instead of one monolith or 10 microservices?**
   - Separating the **control plane** (Spring Boot: auth, RBAC, PostgreSQL state, audit trails) from the **execution plane** (Python Flask: `git clone`, `docker build`, `kubernetes`/`boto3`) isolates untrusted build workloads from the main API server without introducing microservice network sprawl.
2. **Why does CloudOps use `202 Accepted` + callbacks for builds and deployments?**
   - Container builds and rollouts take minutes, exceeding HTTP gateway timeouts (~30–60s). Returning `202` immediately and receiving HMAC-signed status callbacks keeps API threads non-blocking and resilient.
3. **Why couldn't you hash GitHub PATs with BCrypt?**
   - BCrypt is one-way; the worker could never recover the token to clone a private repository. AES-256-GCM encrypts with a 256-bit key and unique 96-bit IV per secret, providing both confidentiality and tamper detection.
4. **How did you prevent PostgreSQL transaction deadlocks during audit logging?**
   - `AuditService.record()` runs in `Propagation.REQUIRES_NEW` so even failed operations persist an audit record. Removing the locking foreign key from `audit_events.actor_user_id` to `users(id)` prevents `REQUIRES_NEW` transactions from blocking on uncommitted parent user inserts.
5. **How do you prevent IDOR (Insecure Direct Object Reference) vulnerabilities?**
   - `ProjectAuthorizationService` verifies on every read/mutate endpoint that the authenticated `UserPrincipal` is either the project owner or holds `ROLE_ADMIN`.
6. **How do you verify GitHub webhooks securely?**
   - We compute HMAC-SHA256 over the **raw request bytes** using the project's decrypted webhook secret and compare against `X-Hub-Signature-256` using constant-time `MessageDigest.isEqual` to prevent timing side-channel attacks.
7. **Why disable Hibernate `ddl-auto: update`?**
   - Auto-DDL in production risks silent column drops or schema drift. Using `ddl-auto: validate` with Flyway ensures every schema evolution is explicit, reviewed SQL.
8. **How do you handle expired JWTs smoothly in the React frontend?**
   - A centralized Axios response interceptor catches `401` responses, queues concurrent failed requests, calls `/api/v1/auth/refresh` once with the rotating refresh token, updates `localStorage`, and replays queued requests seamlessly.
9. **What happens if a container image has `CRITICAL` vulnerabilities?**
   - Both the Python build worker (`TRIVY_FAIL_ON_CRITICAL=true`) and GitHub Actions (`trivy-action` `exit-code: "1"`) block the pipeline, and `DeploymentService` rejects deploying any image with `scanStatus = BLOCKED_CRITICAL_CVE`.
10. **How did you avoid unexpected AWS bills while building an enterprise AWS architecture?**
    - Replaced AWS EKS (~\$73/mo) with local `kind`, omitted NAT Gateways (~\$33/mo) in `dev`, gated ALB creation behind `enable_alb = false`, set `desired_count = 0` when idle, enforced 7-day CloudWatch retention + keep-last-5 ECR lifecycle rules, and added a \$5 AWS Budget alert.
11. **How does Kubernetes detect a crashing application during deployment?**
    - Pods run with `livenessProbe` and `readinessProbe`. The Python deployer polls pod `container_statuses` and aborts immediately if a pod enters `CrashLoopBackOff`, `ImagePullBackOff`, or `ErrImagePull`.
12. **What happens if a rollback itself fails?**
    - The worker emits `ROLLBACK_FAILED` with the sanitized failure reason; the database records revision history transparently rather than faking a healthy state.
13. **How do you avoid leaking credentials into build logs?**
    - Both Java (`LogSanitizer`) and Python (`scrub_secrets`) redact `ghp_*`, `github_pat_*`, `AKIA*`, `Bearer *`, and `https://user:pass@` URLs before persisting logs to PostgreSQL or S3.
14. **Why avoid `mock` fallback metrics on the dashboard?**
    - Silent mock metrics mask real outages. CloudOps queries PostgreSQL, Prometheus, and CloudWatch directly and surfaces explicit diagnostic states (`CREDENTIALS_MISSING`, `CLUSTER_UNREACHABLE`, `PROMETHEUS_UNAVAILABLE`) whenever an integration is offline.
15. **How would you harden build isolation further for multi-tenant SaaS scale?**
    - Replace `docker:dind` with rootless BuildKit / Kaniko pods or AWS CodeBuild inside isolated VPC subnets with per-job ephemeral IAM credentials and a message broker (SQS/RabbitMQ) between the API and worker pool.
