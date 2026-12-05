-- ============================================================================
-- V3: Build Jobs, Build Logs, Container Images, and Deployments
-- ============================================================================

CREATE TABLE build_jobs (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    project_id UUID NOT NULL REFERENCES projects(id) ON DELETE CASCADE,
    repository_id UUID NOT NULL REFERENCES repositories(id) ON DELETE CASCADE,
    triggered_by UUID REFERENCES users(id) ON DELETE SET NULL,
    build_number INT NOT NULL,
    trigger_type VARCHAR(32) NOT NULL,
    branch VARCHAR(120) NOT NULL,
    commit_sha VARCHAR(64),
    commit_message VARCHAR(500),
    status VARCHAR(32) NOT NULL,
    log_storage_uri VARCHAR(600),
    error_summary TEXT,
    started_at TIMESTAMPTZ,
    finished_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_project_build_number UNIQUE (project_id, build_number)
);

CREATE TABLE build_logs (
    id BIGSERIAL PRIMARY KEY,
    build_job_id UUID NOT NULL REFERENCES build_jobs(id) ON DELETE CASCADE,
    sequence_no INT NOT NULL,
    step_name VARCHAR(64) NOT NULL,
    log_level VARCHAR(16) NOT NULL,
    message TEXT NOT NULL,
    logged_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_build_log_seq UNIQUE (build_job_id, sequence_no)
);

CREATE TABLE container_images (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    project_id UUID NOT NULL REFERENCES projects(id) ON DELETE CASCADE,
    build_job_id UUID NOT NULL UNIQUE REFERENCES build_jobs(id) ON DELETE CASCADE,
    registry_uri VARCHAR(300) NOT NULL,
    image_tag VARCHAR(160) NOT NULL,
    image_digest VARCHAR(128),
    size_bytes BIGINT,
    scan_status VARCHAR(32) NOT NULL DEFAULT 'PENDING',
    critical_vulns INT NOT NULL DEFAULT 0,
    high_vulns INT NOT NULL DEFAULT 0,
    scan_report_uri VARCHAR(600),
    is_retained BOOLEAN NOT NULL DEFAULT TRUE,
    pushed_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_project_image_tag UNIQUE (project_id, image_tag)
);

CREATE TABLE deployments (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    project_id UUID NOT NULL REFERENCES projects(id) ON DELETE CASCADE,
    environment_id UUID NOT NULL REFERENCES deployment_environments(id) ON DELETE CASCADE,
    container_image_id UUID NOT NULL REFERENCES container_images(id) ON DELETE RESTRICT,
    deployed_by UUID REFERENCES users(id) ON DELETE SET NULL,
    rollback_from_id UUID REFERENCES deployments(id) ON DELETE SET NULL,
    revision_number INT NOT NULL,
    target_type VARCHAR(32) NOT NULL,
    status VARCHAR(32) NOT NULL,
    external_resource_id VARCHAR(255),
    service_endpoint VARCHAR(500),
    failure_reason TEXT,
    duration_seconds INT,
    started_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    completed_at TIMESTAMPTZ,
    CONSTRAINT uq_env_revision UNIQUE (environment_id, revision_number)
);

CREATE INDEX idx_build_jobs_project_created ON build_jobs (project_id, created_at DESC);
CREATE INDEX idx_build_jobs_status ON build_jobs (status);
CREATE INDEX idx_build_logs_job_seq ON build_logs (build_job_id, sequence_no ASC);
CREATE INDEX idx_images_project_pushed ON container_images (project_id, pushed_at DESC);
CREATE INDEX idx_deployments_env_started ON deployments (environment_id, started_at DESC);
CREATE INDEX idx_deployments_project_status ON deployments (project_id, status);
