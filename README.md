# CloudOps – Cloud-Native Application Deployment & Management Platform

CloudOps is an enterprise-style Platform-as-a-Service (PaaS) control plane and automation engine. It enables software teams to register applications, securely connect GitHub repositories, automate isolated Docker builds and Trivy CVE scans, publish container images to AWS ECR, deploy and roll back across **Kubernetes** and **AWS ECS Fargate**, archive artifacts in **AWS S3**, and monitor live workload health via **Prometheus/Grafana** and **AWS CloudWatch**.

---

## Core Architecture

- **`backend-api/` (Java 21 + Spring Boot 3.4):** Modular control plane owning JWT + rotating refresh-token authentication, `ROLE_ADMIN`/`ROLE_DEVELOPER` RBAC, AES-256-GCM secret encryption, GitHub REST & HMAC webhook verification, Flyway-managed PostgreSQL 16+ persistence, S3 presigned URLs, Prometheus/CloudWatch telemetry aggregation, and immutable audit logging.
- **`automation-worker/` (Python 3.12 + Flask 3.1 + Pydantic v2):** Isolated execution engine for shallow Git clones, memory-bounded Docker image builds, Trivy vulnerability scanning, ECR publishing, Kubernetes reconciliation (`Deployment`, `Service`, probes, non-root `securityContext`), and AWS ECS Fargate rollouts/scaling.
- **`frontend/` (React 18 + TypeScript + Vite + Tailwind CSS):** Responsive 15-screen SaaS dashboard built with React Router, Axios token-refresh interceptor, TanStack React Query, and reusable UI primitives.
- **`infra/`:**
  - `infra/k8s/`: `kind` cluster config, namespaces, ConfigMaps, Secrets template, StatefulSet PostgreSQL, non-root Deployments, Services, Ingress, and HPA.
  - `infra/terraform/`: Modular AWS IaC (`network`, `iam`, `s3`, `ecr`, `ecs`, `lambda`, `monitoring`) with student-budget `dev` (\$5 budget alert, zero NAT Gateway) and `prod` profiles.
  - `infra/lambda/`: Python 3.12 AWS Lambda functions for expired S3/ECR cleanup and EventBridge ECS abnormal-stop alerting.
  - `infra/docker/`: Prometheus & Grafana provisioning configs.
- **`.github/workflows/`:** CI quality gates (`ci.yml`) and OIDC-authenticated Trivy-gated CD pipeline (`cd.yml`).
- **`sample-workload/`:** Containerizable demo microservice with `/healthz` and `/metrics` for testing CloudOps pipelines.

---

## Quick Start

### 1. Local Full Stack (Docker Compose)
```bash
cp .env.example .env
docker compose up --build
```
- **Web Console:** `http://localhost:3000`
- **Backend API:** `http://localhost:8080/actuator/health`
- **Automation Worker:** `http://localhost:5001/healthz`
- **Prometheus / Grafana:** `http://localhost:9090` / `http://localhost:3001`

### 2. Documentation Index
- [Architecture & Mermaid Diagrams](docs/ARCHITECTURE.md)
- [PostgreSQL Database Schema](docs/DATABASE_SCHEMA.md)
- [REST API Reference](docs/API_DOCUMENTATION.md)
- [Local Setup Guide](docs/LOCAL_SETUP.md)
- [Deployment Guide (Kubernetes & ECS)](docs/DEPLOYMENT_GUIDE.md)
- [AWS Setup & Student Cost Management](docs/AWS_SETUP.md)
- [Testing & Failure-Recovery Matrix](docs/TESTING.md)
- [Troubleshooting Playbook](docs/TROUBLESHOOTING.md)
- [Security Architecture](SECURITY.md)
- [Contributing](CONTRIBUTING.md)
- [Changelog](CHANGELOG.md)
- [Final Engineering Audit Report](docs/FINAL_AUDIT_REPORT.md)
- [Career & Interview Preparation Pack](docs/CAREER_DELIVERABLES.md)
