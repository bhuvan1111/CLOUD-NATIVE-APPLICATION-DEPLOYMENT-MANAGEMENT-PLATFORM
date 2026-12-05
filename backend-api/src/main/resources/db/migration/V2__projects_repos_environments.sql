-- ============================================================================
-- V2: Projects, Repositories (AES-256-GCM secrets), and Deployment Environments
-- ============================================================================

CREATE TABLE projects (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    name VARCHAR(120) NOT NULL,
    slug VARCHAR(140) NOT NULL UNIQUE,
    description TEXT,
    owner_id UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    runtime_type VARCHAR(50) NOT NULL,
    status VARCHAR(32) NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE repositories (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    project_id UUID NOT NULL UNIQUE REFERENCES projects(id) ON DELETE CASCADE,
    provider VARCHAR(32) NOT NULL DEFAULT 'GITHUB',
    repo_owner VARCHAR(120) NOT NULL,
    repo_name VARCHAR(150) NOT NULL,
    clone_url VARCHAR(500) NOT NULL,
    default_branch VARCHAR(120) NOT NULL DEFAULT 'main',
    dockerfile_path VARCHAR(255) NOT NULL DEFAULT 'Dockerfile',
    encrypted_access_token TEXT,
    token_iv VARCHAR(64),
    webhook_secret_encrypted TEXT,
    webhook_secret_iv VARCHAR(64),
    last_synced_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE deployment_environments (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    project_id UUID NOT NULL REFERENCES projects(id) ON DELETE CASCADE,
    name VARCHAR(40) NOT NULL,
    target_type VARCHAR(32) NOT NULL,
    namespace_or_cluster VARCHAR(120) NOT NULL,
    desired_replicas INT NOT NULL DEFAULT 1 CHECK (desired_replicas BETWEEN 0 AND 20),
    cpu_millicores INT NOT NULL DEFAULT 250 CHECK (cpu_millicores BETWEEN 100 AND 8000),
    memory_mb INT NOT NULL DEFAULT 512 CHECK (memory_mb BETWEEN 128 AND 16384),
    container_port INT NOT NULL DEFAULT 8080 CHECK (container_port BETWEEN 1 AND 65535),
    env_config_non_secret JSONB NOT NULL DEFAULT '{}'::jsonb,
    auto_deploy_on_push BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_project_env_name UNIQUE (project_id, name)
);

CREATE INDEX idx_projects_owner ON projects (owner_id, created_at DESC);
CREATE INDEX idx_repos_owner_name ON repositories (repo_owner, repo_name);
CREATE INDEX idx_deploy_envs_project ON deployment_environments (project_id);
