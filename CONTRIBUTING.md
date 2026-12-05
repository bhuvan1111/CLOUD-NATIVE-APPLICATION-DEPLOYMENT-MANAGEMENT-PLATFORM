# Contributing to CloudOps

Thank you for contributing to **CloudOps**. Follow these engineering standards for every change.

## 1. Branching & Commit Convention

Use focused feature branches (`feat/<topic>`, `fix/<topic>`, `docs/<topic>`) and Conventional Commits:
- `feat(backend): ...`
- `feat(worker): ...`
- `feat(frontend): ...`
- `feat(infra): ...`
- `fix(...): ...`
- `test(...): ...`
- `docs(...): ...`

Never commit `.env`, Terraform `.tfstate`, private keys, or credentials.

## 2. Code Quality Standards

- **Java 21 (`backend-api/`)**: Follow controller -> service -> repository separation, use DTO records for API boundaries, never use `@SuppressWarnings` without justification, and maintain Flyway migrations (`ddl-auto: validate`).
- **Python 3.12 (`automation-worker/`, `infra/lambda/`)**: Use type hints, Pydantic v2 input schemas, structured logging with `scrub_secrets()`, and pass `ruff check`.
- **React + TypeScript (`frontend/`)**: Use functional components, strict TypeScript (`tsc --noEmit`), centralized `apiClient`, and reusable UI primitives from `src/components/ui.tsx`.
- **Terraform (`infra/terraform/`)**: Format with `terraform fmt -recursive`, validate with `terraform validate`, and keep least-privilege IAM policies.

## 3. Verification Before Opening a Pull Request

1. Backend Java tests: `mvn test -B` (against PostgreSQL).
2. Python lint & tests: `ruff check app tests ../infra/lambda && pytest -v`.
3. Frontend checks: `npm run lint && npm test && npm run build`.
4. Terraform checks: `terraform fmt -check -recursive && terraform validate`.
