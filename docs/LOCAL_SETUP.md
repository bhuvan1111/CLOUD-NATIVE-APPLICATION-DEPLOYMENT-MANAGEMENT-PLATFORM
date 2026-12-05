# Local Development Setup Guide

## 1. Prerequisites & Verified Versions

| Tool | Required Version | Purpose |
| :--- | :--- | :--- |
| **Java JDK** | 21 LTS (Temurin) | Spring Boot 3.4 backend |
| **Apache Maven** | 3.9.9+ | Backend build & test |
| **Python** | 3.12.x | Flask automation worker & Lambda tests |
| **Node.js & npm** | 22+ (tested on 24.18) | React TypeScript frontend |
| **PostgreSQL** | 16+ (tested on 18.6) | Primary relational database |
| **Docker Desktop** | 27+ (optional for unit tests; required for Compose/`kind`) | Containers, DinD, local K8s |
| **kubectl & kind** | `1.31+` / `0.25+` | Local Kubernetes cluster |
| **Terraform** | 1.9.8+ | AWS IaC validation & provisioning |

## 2. Environment Configuration

```bash
cp .env.example .env
```

Generate cryptographically strong local secrets:
```bash
python -c "import os, base64; print('AES_KEY=' + base64.b64encode(os.urandom(32)).decode())"
python -c "import secrets; print('JWT_SECRET=' + secrets.token_hex(32))"
```

> **Windows Path Tip:** Avoid running `.cmd` wrappers (`mvn.cmd`, `npm.cmd`) in folders containing `&` or special shell characters. Prefer invoking `java.exe` / `node.exe` directly or placing your clone under a clean path like `C:\projects\cloudops`.

## 3. Running with Docker Compose (Recommended Full Stack)

```bash
docker compose up --build
```
- Frontend UI: `http://localhost:3000`
- Backend API: `http://localhost:8080/actuator/health`
- Python Worker: `http://localhost:5001/healthz`
- Prometheus: `http://localhost:9090`
- Grafana: `http://localhost:3001` (user: `admin`)

## 4. Running Services Natively (Development Mode)

### 4.1 PostgreSQL
Ensure PostgreSQL is running and create databases `cloudops` and `cloudops_test` owned by user `cloudops`.

### 4.2 Java Backend (`backend-api/`)
```bash
cd backend-api
mvn spring-boot:run -Dspring-boot.run.profiles=dev
```

### 4.3 Python Automation Worker (`automation-worker/`)
```bash
cd automation-worker
python -m venv .venv
# Windows: .venv\Scripts\activate  |  Linux/macOS: source .venv/bin/activate
pip install -r requirements.txt
python -m app.main
```

### 4.4 React Frontend (`frontend/`)
```bash
cd frontend
npm install
npm run dev
```
Open `http://localhost:5173`.
