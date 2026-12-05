# CloudOps – System Architecture Specification

## 1. Architectural Overview

CloudOps is an enterprise-style Cloud-Native Application Deployment and Management Platform built around a **clean separation between the Control Plane and the Execution Plane**:

1. **Web Client (`frontend/`)**: React 18 + TypeScript SPA powered by Vite, Tailwind CSS, React Router, Axios, and TanStack React Query.
2. **Core Control Plane (`backend-api/`)**: Java 21 LTS + Spring Boot 3.4 modular backend handling authentication/RBAC, project & environment management, AES-256-GCM encrypted GitHub credentials, webhook HMAC validation, PostgreSQL persistence via Flyway, S3 presigned URLs, Prometheus/CloudWatch telemetry aggregation, and immutable audit logging.
3. **Automation Execution Engine (`automation-worker/`)**: Isolated Python 3.12 + Flask 3.1 worker handling shallow Git clones, bounded Docker image builds, Trivy CVE scans, ECR pushes, Kubernetes reconciliation, and AWS ECS Fargate rollouts/rollbacks.
4. **Serverless Maintenance (`infra/lambda/`)**: AWS Lambda functions triggered by Amazon EventBridge for S3 artifact pruning, stale ECR tag cleanup, and ECS deployment failure alerts.

### Why Two Backend Services (Java + Python) Instead of Many Microservices?
- **Security Isolation:** The Spring Boot API never executes arbitrary `git` or `docker` subprocesses on the main control-plane server.
- **Right Tool for Each Domain:** Java/Spring excels at strict transactional APIs, Flyway schema governance, JWT/RBAC security, and enterprise validation; Python excels at Docker SDK automation, `kubernetes` API orchestration, `boto3` ECS workflows, and AWS Lambda parity.
- **Avoids Microservice Sprawl:** Two well-bounded services communicate over authenticated HMAC-SHA256 internal REST contracts with asynchronous status callbacks (`202 Accepted` dispatch model).

---

## 2. High-Level Architecture Diagram

```mermaid
flowchart TB
    Dev["Developer / Admin Browser"] -->|"HTTPS / REST JSON"| SPA["React + TypeScript SPA"]
    GitHub["GitHub Cloud (API & Webhooks)"] -->|"HMAC-SHA256 Webhook"| API["Spring Boot Core API (Java 21)"]
    SPA -->|"JWT Bearer Auth"| API

    API -->|"JPA + Flyway (TCP 5432)"| DB[("PostgreSQL 16 Database")]
    API -->|"HMAC Internal REST"| Worker["Python Automation Service (Flask)"]
    Worker -->|"Signed Status & Log Callbacks"| API

    Worker -->|"HTTPS Git Clone"| GitHub
    Worker -->|"Isolated Build & Trivy Scan"| DockerEngine["Isolated Docker Build Daemon"]
    Worker -->|"Push Tagged Images"| ECR["AWS ECR Registry"]
    Worker -->|"Upload Logs & Scan Reports"| S3["AWS S3 Artifact Bucket"]
    API -->|"Presigned URLs & Metadata"| S3

    Worker -->|"Kubernetes API"| K8s["Local Kubernetes Cluster (kind)"]
    Worker -->|"AWS ECS API (boto3)"| ECS["AWS ECS Fargate Cluster"]

    K8s -->|"Metrics Scrape"| Prom["Prometheus & Grafana"]
    ECS -->|"Logs & Container Insights"| CW["AWS CloudWatch"]
    EventBridge["Amazon EventBridge"] -->|"Scheduled & ECS Events"| Lambda["AWS Lambda Maintenance Functions"]
    Lambda -->|"Prune & Archive"| S3
    Lambda -->|"Cleanup Stale Tags"| ECR

    API -->|"PromQL Queries"| Prom
    API -->|"Metrics & Logs SDK"| CW
```

---

## 3. Component Architecture Diagram

```mermaid
flowchart LR
    subgraph Frontend["Frontend SPA (React + TS + Vite)"]
        Router["React Router & Auth Guards"]
        Query["TanStack React Query Cache"]
        ModulesUI["Feature Modules (Projects, Builds, Deploys, Infra, Logs)"]
        APIClient["Axios Interceptor Client"]
        Router --> ModulesUI --> Query --> APIClient
    end

    subgraph CoreBackend["Core Backend (Spring Boot 3)"]
        SecFilter["Spring Security + JWT Filter + Rate Limiter"]
        Controllers["REST Controllers (/api/v1 & /internal/v1)"]
        Services["Domain Services (Auth, Project, GitHub, Build, Deploy, Monitor, Audit)"]
        Crypto["AES-256-GCM Secret Vault Service"]
        Repos["Spring Data JPA Repositories"]
        SecFilter --> Controllers --> Services --> Repos
        Services --> Crypto
    end

    subgraph AutomationWorker["Automation Engine (Python Flask)"]
        InternalAPI["Flask Blueprints + Pydantic Validators"]
        JobRunner["Bounded ThreadPool Job Executor"]
        GitBuilder["Git Cloner + Docker Builder + Trivy Scanner"]
        DeployDrivers["Deployment Drivers (K8s Client / Boto3 ECS)"]
        CallbackClient["HMAC Callback & S3 Uploader"]
        InternalAPI --> JobRunner
        JobRunner --> GitBuilder
        JobRunner --> DeployDrivers
        GitBuilder --> CallbackClient
        DeployDrivers --> CallbackClient
    end

    APIClient -->|"REST / JSON"| SecFilter
    Services -->|"Signed Job Dispatch"| InternalAPI
    CallbackClient -->|"Signed Webhook Callback"| Controllers
```

---

## 4. End-to-End Build & Deployment Sequence Diagram

```mermaid
sequenceDiagram
    actor User as Developer
    participant UI as React SPA
    participant API as Spring Boot API
    participant DB as PostgreSQL
    participant PY as Python Worker
    participant REG as ECR / Registry
    participant S3 as AWS S3 / Artifact Store
    participant TARGET as K8s or ECS Fargate

    User->>UI: Click "Trigger Build & Deploy"
    UI->>API: POST /api/v1/projects/{id}/builds (JWT)
    API->>DB: Verify RBAC, decrypt repo token, insert build_job (QUEUED)
    API->>PY: POST /internal/v1/jobs/build (HMAC-signed payload)
    PY-->>API: 202 Accepted
    API-->>UI: 202 Accepted (buildJobId)

    PY->>API: PATCH /internal/v1/builds/{jobId}/status (CLONING)
    PY->>PY: Shallow git clone into isolated temp dir
    PY->>API: PATCH /internal/v1/builds/{jobId}/status (BUILDING)
    PY->>PY: docker build (non-root check, CPU/RAM limits)
    PY->>PY: Run Trivy image vulnerability scan

    alt Critical CVE Policy Violated or Build Error
        PY->>S3: Upload failure logs & Trivy report
        PY->>API: PATCH /internal/v1/builds/{jobId}/status (FAILED + log URI)
        API->>DB: Update build_job=FAILED, create Notification & AuditEvent
    else Build & Scan Passed
        PY->>REG: Push versioned image (sha + digest)
        PY->>S3: Archive build log & SBOM/Trivy JSON
        PY->>API: PATCH /internal/v1/builds/{jobId}/status (SUCCEEDED + imageDigest)
        API->>DB: Persist container_image & create deployment (IN_PROGRESS)
        API->>PY: POST /internal/v1/jobs/deploy (target=K8S or ECS)
        PY->>TARGET: Apply Deployment / Register ECS TaskDef & Update Service
        PY->>TARGET: Poll readiness probes / ECS deployment stability
        PY->>API: PATCH /internal/v1/deployments/{depId}/status (HEALTHY)
        API->>DB: Mark deployment ACTIVE, record duration & AuditEvent
    end

    UI->>API: Poll / Query build & deployment status
    API-->>UI: Live status, logs, image digest, and health metrics
```

---

## 5. CI/CD Workflow Diagram

```mermaid
flowchart LR
    PR["Push / Pull Request"] --> Lint["Lint & Static Analysis (Checkstyle, Ruff, ESLint)"]
    Lint --> BackendTests["Java 21 JUnit 5 + PostgreSQL"]
    Lint --> PythonTests["Python 3.12 Pytest Suite"]
    Lint --> FrontendTests["React TypeScript Check + Vitest"]

    BackendTests --> Gate{"All Checks Green?"}
    PythonTests --> Gate
    FrontendTests --> Gate

    Gate -->|"No"| Block["Fail Pipeline & Block Merge"]
    Gate -->|"Yes (on main)"| BuildImgs["Build Multi-Stage Non-Root Docker Images"]
    BuildImgs --> Scan["Trivy Container Image Vulnerability Scan"]
    Scan -->|"CRITICAL CVEs Found"| Block
    Scan -->|"Clean"| PushECR["Authenticate via OIDC & Push to AWS ECR"]
    PushECR --> DeployDev["Update ECS Service / K8s Manifests"]
    DeployDev --> SmokeTest["Post-Deployment /actuator/health & /healthz Check"]
    SmokeTest -->|"Unhealthy"| AutoRollback["Automatic Rollback to Previous Revision"]
    SmokeTest -->|"Healthy"| Done["Mark Release Verified"]
```

---

## 6. AWS Infrastructure Architecture Diagram

```mermaid
flowchart TB
    subgraph AWSCloud["AWS Cloud (Region: ap-south-1 or us-east-1)"]
        subgraph VPC["CloudOps VPC (10.20.0.0/16)"]
            subgraph PubSubnets["Public Subnets (AZ-a, AZ-b)"]
                ALB["Application Load Balancer (Optional / Prod)"]
                ECSService["ECS Fargate Services (API, Worker, Deployed Apps)"]
            end
            subgraph PrivSubnets["Isolated / Private Subnets (Prod Profile)"]
                RDSOpt["PostgreSQL (Containerized in Dev / RDS in Prod)"]
            end
            ALB -->|"Security Group Restricted"| ECSService
        end

        IAM["IAM Least-Privilege Roles (Execution, Task, Lambda, GitHub OIDC)"]
        ECRRepo["Amazon ECR Repositories (Lifecycle: Keep Last 5)"]
        S3Bucket["Amazon S3 Bucket (SSE-S3, Block Public Access, 30d Expiry)"]
        CWLogs["Amazon CloudWatch (Log Groups 7d Retention + CPU/Mem Metrics)"]
        EB["Amazon EventBridge Rules (Daily Cron + ECS State Change)"]
        LambdaFn["AWS Lambda (Python 3.12 Cleanup & Event Processor)"]

        ECSService -->|"Pull Images"| ECRRepo
        ECSService -->|"Read/Write Artifacts"| S3Bucket
        ECSService -->|"Stream Logs & Metrics"| CWLogs
        EB -->|"Invoke"| LambdaFn
        LambdaFn -->|"Clean Expired Objects"| S3Bucket
        LambdaFn -->|"Prune Untagged Images"| ECRRepo
        IAM -.->|"Governs"| ECSService
        IAM -.->|"Governs"| LambdaFn
    end
```

---

## 7. Security & Reliability Design Decisions

- **Passwords vs. Integration Secrets:** User passwords use one-way salted **BCrypt (cost 12)**. GitHub PATs and webhook secrets use authenticated **AES-256-GCM** encryption with unique 96-bit IVs per record so the worker can decrypt only when executing a build.
- **No Arbitrary User Shell Execution:** The Java backend never runs subprocesses. The Python worker executes constrained `docker build` operations in ephemeral directories with CPU and memory bounds.
- **Explicit Failure Semantics:** Missing AWS credentials, unreachable Kubernetes clusters, or unavailable Docker daemons never fabricate success responses or synthetic metrics—every provider returns structured status codes and diagnostic guidance.
