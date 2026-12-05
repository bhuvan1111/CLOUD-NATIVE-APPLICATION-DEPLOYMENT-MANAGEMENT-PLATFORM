# CloudOps – PostgreSQL Database Schema

## 1. Schema Governance Principles

- **Migration Tool:** Flyway (`classpath:db/migration`), versioned `V1__` through `V4__`.
- **Hibernate Mode:** `spring.jpa.hibernate.ddl-auto=validate` across all profiles (`dev`, `test`, `prod`). Hibernate is never permitted to mutate production schemas.
- **Primary Keys:** `UUID` (`gen_random_uuid()`) across domain entities to prevent ID enumeration; `BIGSERIAL` for high-volume ordered `build_logs`.
- **Timestamps:** All timestamps use `TIMESTAMPTZ` in UTC (`CURRENT_TIMESTAMP`).
- **Dev Sample Data:** Isolated in `classpath:db/dev-seed` and loaded only when the `dev` profile is active.

---

## 2. Entity-Relationship Diagram

```mermaid
erDiagram
    USERS ||--o{ USER_ROLES : "has"
    ROLES ||--o{ USER_ROLES : "assigned_to"
    USERS ||--o{ PROJECTS : "owns"
    USERS ||--o{ REFRESH_TOKENS : "holds"
    USERS ||--o{ NOTIFICATIONS : "receives"
    USERS ||--o{ AUDIT_EVENTS : "triggers"

    PROJECTS ||--o| REPOSITORIES : "connects"
    PROJECTS ||--o{ DEPLOYMENT_ENVIRONMENTS : "configures"
    PROJECTS ||--o{ BUILD_JOBS : "runs"
    PROJECTS ||--o{ CONTAINER_IMAGES : "produces"
    PROJECTS ||--o{ INFRASTRUCTURE_RESOURCES : "tracks"

    REPOSITORIES ||--o{ BUILD_JOBS : "sources"
    BUILD_JOBS ||--o{ BUILD_LOGS : "emits"
    BUILD_JOBS ||--o| CONTAINER_IMAGES : "publishes"

    DEPLOYMENT_ENVIRONMENTS ||--o{ DEPLOYMENTS : "hosts"
    CONTAINER_IMAGES ||--o{ DEPLOYMENTS : "deployed_as"
    DEPLOYMENTS ||--o| DEPLOYMENTS : "rolls_back_to"
```

---

## 3. Table Definitions & Constraints

### 3.1 `roles`, `users`, `user_roles`, `refresh_tokens` (`V1__init_auth_and_users.sql`)
- **`roles`**: `id UUID PK`, `name VARCHAR(50) UNIQUE NOT NULL` (`ROLE_ADMIN`, `ROLE_DEVELOPER`), `description VARCHAR(255)`.
- **`users`**: `id UUID PK`, `email VARCHAR(255) UNIQUE NOT NULL`, `username VARCHAR(100) UNIQUE NOT NULL`, `password_hash VARCHAR(255) NOT NULL`, `full_name VARCHAR(150) NOT NULL`, `is_active BOOLEAN NOT NULL DEFAULT TRUE`, `last_login_at TIMESTAMPTZ`, `created_at TIMESTAMPTZ NOT NULL`, `updated_at TIMESTAMPTZ NOT NULL`.
- **`user_roles`**: Composite PK `(user_id, role_id)` with cascading FKs to `users(id)` and `roles(id)` + `granted_at TIMESTAMPTZ`.
- **`refresh_tokens`**: `id UUID PK`, `user_id UUID FK -> users(id)`, `token_hash VARCHAR(128) UNIQUE NOT NULL` (SHA-256 hex), `expires_at TIMESTAMPTZ NOT NULL`, `revoked BOOLEAN NOT NULL DEFAULT FALSE`, `created_at TIMESTAMPTZ NOT NULL`.

### 3.2 `projects`, `repositories`, `deployment_environments` (`V2__projects_repos_environments.sql`)
- **`projects`**: `id UUID PK`, `name VARCHAR(120) NOT NULL`, `slug VARCHAR(140) UNIQUE NOT NULL`, `description TEXT`, `owner_id UUID FK -> users(id)`, `runtime_type VARCHAR(50) NOT NULL`, `status VARCHAR(32) NOT NULL` (`ACTIVE`, `ARCHIVED`), `created_at`, `updated_at`.
- **`repositories`**: `id UUID PK`, `project_id UUID UNIQUE FK -> projects(id)`, `provider VARCHAR(32) NOT NULL DEFAULT 'GITHUB'`, `repo_owner VARCHAR(120) NOT NULL`, `repo_name VARCHAR(150) NOT NULL`, `clone_url VARCHAR(500) NOT NULL`, `default_branch VARCHAR(120) NOT NULL DEFAULT 'main'`, `dockerfile_path VARCHAR(255) NOT NULL DEFAULT 'Dockerfile'`, `encrypted_access_token TEXT`, `token_iv VARCHAR(64)`, `webhook_secret_encrypted TEXT`, `webhook_secret_iv VARCHAR(64)`, `last_synced_at TIMESTAMPTZ`, `created_at TIMESTAMPTZ NOT NULL`.
- **`deployment_environments`**: `id UUID PK`, `project_id UUID FK -> projects(id)`, `name VARCHAR(40) NOT NULL` (`DEV`, `STAGING`, `PROD`), `target_type VARCHAR(32) NOT NULL` (`KUBERNETES`, `AWS_ECS`), `namespace_or_cluster VARCHAR(120) NOT NULL`, `desired_replicas INT NOT NULL CHECK (desired_replicas BETWEEN 0 AND 20)`, `cpu_millicores INT NOT NULL CHECK (cpu_millicores BETWEEN 100 AND 8000)`, `memory_mb INT NOT NULL CHECK (memory_mb BETWEEN 128 AND 16384)`, `container_port INT NOT NULL CHECK (container_port BETWEEN 1 AND 65535)`, `env_config_non_secret JSONB NOT NULL DEFAULT '{}'`, `auto_deploy_on_push BOOLEAN NOT NULL DEFAULT FALSE`, `created_at`, `updated_at`, `UNIQUE (project_id, name)`.

### 3.3 `build_jobs`, `build_logs`, `container_images`, `deployments` (`V3__builds_images_deployments.sql`)
- **`build_jobs`**: `id UUID PK`, `project_id UUID FK -> projects(id)`, `repository_id UUID FK -> repositories(id)`, `triggered_by UUID FK -> users(id)`, `build_number INT NOT NULL`, `trigger_type VARCHAR(32) NOT NULL` (`MANUAL`, `WEBHOOK`, `CI`), `branch VARCHAR(120) NOT NULL`, `commit_sha VARCHAR(64)`, `commit_message VARCHAR(500)`, `status VARCHAR(32) NOT NULL` (`QUEUED`, `CLONING`, `BUILDING`, `SCANNING`, `PUSHING`, `SUCCEEDED`, `FAILED`), `log_storage_uri VARCHAR(600)`, `error_summary TEXT`, `started_at TIMESTAMPTZ`, `finished_at TIMESTAMPTZ`, `created_at TIMESTAMPTZ NOT NULL`, `UNIQUE (project_id, build_number)`.
- **`build_logs`**: `id BIGSERIAL PK`, `build_job_id UUID FK -> build_jobs(id) ON DELETE CASCADE`, `sequence_no INT NOT NULL`, `step_name VARCHAR(64) NOT NULL`, `log_level VARCHAR(16) NOT NULL`, `message TEXT NOT NULL`, `logged_at TIMESTAMPTZ NOT NULL`, `UNIQUE (build_job_id, sequence_no)`.
- **`container_images`**: `id UUID PK`, `project_id UUID FK -> projects(id)`, `build_job_id UUID UNIQUE FK -> build_jobs(id)`, `registry_uri VARCHAR(300) NOT NULL`, `image_tag VARCHAR(160) NOT NULL`, `image_digest VARCHAR(128)`, `size_bytes BIGINT`, `scan_status VARCHAR(32) NOT NULL`, `critical_vulns INT NOT NULL DEFAULT 0`, `high_vulns INT NOT NULL DEFAULT 0`, `scan_report_uri VARCHAR(600)`, `is_retained BOOLEAN NOT NULL DEFAULT TRUE`, `pushed_at TIMESTAMPTZ NOT NULL`, `UNIQUE (project_id, image_tag)`.
- **`deployments`**: `id UUID PK`, `project_id UUID FK -> projects(id)`, `environment_id UUID FK -> deployment_environments(id)`, `container_image_id UUID FK -> container_images(id)`, `deployed_by UUID FK -> users(id)`, `rollback_from_id UUID FK -> deployments(id)`, `revision_number INT NOT NULL`, `target_type VARCHAR(32) NOT NULL`, `status VARCHAR(32) NOT NULL` (`PENDING`, `IN_PROGRESS`, `HEALTHY`, `DEGRADED`, `FAILED`, `ROLLED_BACK`, `ROLLBACK_FAILED`), `external_resource_id VARCHAR(255)`, `service_endpoint VARCHAR(500)`, `failure_reason TEXT`, `duration_seconds INT`, `started_at TIMESTAMPTZ NOT NULL`, `completed_at TIMESTAMPTZ`, `UNIQUE (environment_id, revision_number)`.

### 3.4 `infrastructure_resources`, `audit_events`, `notifications` (`V4__infra_audit_notifications.sql`)
- **`infrastructure_resources`**: `id UUID PK`, `project_id UUID FK -> projects(id)`, `provider VARCHAR(32) NOT NULL` (`KUBERNETES`, `AWS_ECS`, `AWS_ECR`, `AWS_S3`, `AWS_LAMBDA`), `resource_type VARCHAR(64) NOT NULL`, `resource_identifier VARCHAR(255) NOT NULL`, `region_or_namespace VARCHAR(120) NOT NULL`, `status VARCHAR(32) NOT NULL`, `metadata JSONB NOT NULL DEFAULT '{}'`, `last_checked_at TIMESTAMPTZ NOT NULL`.
- **`audit_events`**: `id UUID PK`, `actor_user_id UUID` (non-locking reference so immutable `REQUIRES_NEW` audit transactions never contend with user lifecycle transactions), `actor_username VARCHAR(100)`, `action VARCHAR(80) NOT NULL`, `resource_type VARCHAR(64) NOT NULL`, `resource_id VARCHAR(128)`, `outcome VARCHAR(32) NOT NULL` (`SUCCESS`, `FAILURE`, `DENIED`), `ip_address VARCHAR(64)`, `details JSONB NOT NULL DEFAULT '{}'`, `created_at TIMESTAMPTZ NOT NULL`.
- **`notifications`**: `id UUID PK`, `user_id UUID FK -> users(id) ON DELETE CASCADE`, `severity VARCHAR(24) NOT NULL` (`INFO`, `SUCCESS`, `WARNING`, `ERROR`), `title VARCHAR(180) NOT NULL`, `message TEXT NOT NULL`, `link_path VARCHAR(255)`, `is_read BOOLEAN NOT NULL DEFAULT FALSE`, `created_at TIMESTAMPTZ NOT NULL`.
