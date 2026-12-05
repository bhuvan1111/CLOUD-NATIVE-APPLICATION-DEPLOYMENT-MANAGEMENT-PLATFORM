# Changelog

All notable changes to CloudOps are documented in this file.

## [1.0.0] - 2026-12-05

### Added
- **Core Control Plane (`backend-api/`)**: Java 21 + Spring Boot 3.4 modular REST API with Flyway migrations (`V1`–`V4`), BCrypt + JWT/refresh-token auth, `ROLE_ADMIN`/`ROLE_DEVELOPER` RBAC, AES-256-GCM secret vault, GitHub API & HMAC webhook integration, async build/deployment orchestration, S3 & local storage providers, Prometheus & CloudWatch telemetry queries, and immutable audit logging.
- **Automation Execution Engine (`automation-worker/`)**: Python 3.12 + Flask 3.1 + Pydantic v2 worker supporting isolated Git clones, memory-bounded Docker builds, Trivy CVE scan parsing, ECR push, Kubernetes reconciliation (`Deployment`, `Service`, probes, non-root `securityContext`), and AWS ECS Fargate rollouts/scaling.
- **Serverless Maintenance (`infra/lambda/`)**: Python 3.12 AWS Lambda functions for expired S3/ECR artifact pruning and EventBridge ECS abnormal-stop alerting.
- **Web SaaS Console (`frontend/`)**: React 18 + TypeScript + Vite + Tailwind CSS application implementing all 15 operational screens with Axios refresh-token handling, TanStack React Query, loading/empty/error states, and confirmation dialogs.
- **Containers, Kubernetes, CI/CD & Terraform**: Multi-stage non-root Dockerfiles, `docker-compose.yml` (with DinD, Prometheus, Grafana), `kind` + Kubernetes manifests (`HPA`, `Ingress`, `RBAC`), GitHub Actions CI/CD workflows, and modular Terraform (`network`, `iam`, `s3`, `ecr`, `ecs`, `lambda`, `monitoring`) with student-budget `$5` cost guardrails.
