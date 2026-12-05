-- ============================================================================
-- Optional DEV-ONLY repeatable sample data seed (never loaded in prod profile).
-- Passwords use BCrypt hashes generated for local onboarding only.
-- ============================================================================
-- Intentionally idempotent: inserts only if no users exist yet.
DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM users LIMIT 1) THEN
        INSERT INTO users (id, email, username, password_hash, full_name, is_active)
        VALUES (
            '11111111-1111-1111-1111-111111111111',
            'admin@cloudops.local',
            'cloudops-admin',
            '$2b$12$2kT9uR3b4Q8yX6q5yG9oMe6O0hA4k6E2j9e1mY8y4L1qT4h7s2rK2',
            'CloudOps Platform Admin',
            TRUE
        );

        INSERT INTO user_roles (user_id, role_id)
        SELECT '11111111-1111-1111-1111-111111111111', id
        FROM roles WHERE name = 'ROLE_ADMIN';
    END IF;
END $$;
