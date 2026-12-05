# CloudOps REST API Documentation

Base URL: `/api/v1`  
Authentication: `Authorization: Bearer <accessToken>` (15-minute HS256 JWT)

---

## 1. Standard Response Envelope

### Success
```json
{
  "success": true,
  "data": {},
  "timestamp": "2026-12-05T12:00:00Z"
}
```

### Error
```json
{
  "success": false,
  "error": {
    "code": "GITHUB_WEBHOOK_SIGNATURE_INVALID",
    "message": "Webhook HMAC-SHA256 signature verification failed.",
    "fieldErrors": {},
    "traceId": "9f8c2b1e4a7d"
  },
  "timestamp": "2026-12-05T12:00:00Z"
}
```

---

## 2. Endpoints by Module

### Authentication & Profile
| Method | Path | Auth | Description |
| :--- | :--- | :--- | :--- |
| `POST` | `/api/v1/auth/register` | Public (Rate-limited) | Register a `ROLE_DEVELOPER` account and issue JWT + refresh token |
| `POST` | `/api/v1/auth/login` | Public (Rate-limited) | Authenticate by email or username and return token pair |
| `POST` | `/api/v1/auth/refresh` | Public | Rotate refresh token and issue fresh JWT access token |
| `POST` | `/api/v1/auth/logout` | Authenticated | Revoke active refresh token(s) |
| `GET` | `/api/v1/users/me` | Authenticated | Fetch current user profile |
| `PATCH` | `/api/v1/users/me` | Authenticated | Update user's full name |

### Administration (`ROLE_ADMIN` Only)
| Method | Path | Description |
| :--- | :--- | :--- |
| `GET` | `/api/v1/admin/users` | List all registered users |
| `PATCH` | `/api/v1/admin/users/{userId}/roles` | Update role assignments (`ROLE_ADMIN`, `ROLE_DEVELOPER`) |
| `PATCH` | `/api/v1/admin/users/{userId}/status` | Activate or deactivate a user account |
| `GET` | `/api/v1/admin/audit-events` | Paginated immutable security & operational audit log |
| `POST` | `/api/v1/admin/maintenance/cleanup` | Purge expired or revoked refresh tokens |

### Projects & Environments
| Method | Path | Description |
| :--- | :--- | :--- |
| `GET` | `/api/v1/projects` | List projects owned by caller (or all for `ROLE_ADMIN`) |
| `POST` | `/api/v1/projects` | Create project (`JAVA_SPRING`, `PYTHON_FLASK`, `NODE_EXPRESS`, `REACT_SPA`, `DOCKER_GENERIC`) |
| `GET` | `/api/v1/projects/{projectId}` | Get project details |
| `PUT` | `/api/v1/projects/{projectId}` | Update project metadata or status |
| `DELETE` | `/api/v1/projects/{projectId}` | Delete project and cascading resources |
| `GET` | `/api/v1/projects/{projectId}/history` | Get project audit timeline |
| `GET` | `/api/v1/projects/{projectId}/environments` | List `DEV`/`STAGING`/`PROD` environments |
| `POST` | `/api/v1/projects/{projectId}/environments` | Create deployment environment (`KUBERNETES` or `AWS_ECS`) |
| `PUT` | `/api/v1/environments/{envId}` | Update environment configuration |
| `DELETE` | `/api/v1/environments/{envId}` | Delete environment |

### GitHub Integration & Webhooks
| Method | Path | Description |
| :--- | :--- | :--- |
| `GET` | `/api/v1/projects/{projectId}/repository` | Get connected repository metadata (secrets omitted; `hasAccessToken` boolean only) |
| `PUT` | `/api/v1/projects/{projectId}/repository` | Connect/update GitHub repo and encrypt PAT + webhook secret via AES-256-GCM |
| `POST` | `/api/v1/projects/{projectId}/repository/sync` | Sync metadata and branches from GitHub REST API |
| `POST` | `/api/v1/webhooks/github` | Receive GitHub `push`/`ping` webhooks verified via `X-Hub-Signature-256` |

### Builds, Images & Artifacts
| Method | Path | Description |
| :--- | :--- | :--- |
| `GET` | `/api/v1/builds` | List recent build jobs |
| `POST` | `/api/v1/projects/{projectId}/builds` | Queue async build (`202 Accepted`) and dispatch to Python worker |
| `GET` | `/api/v1/projects/{projectId}/builds` | List builds for a project |
| `GET` | `/api/v1/builds/{buildId}` | Get build job details |
| `GET` | `/api/v1/builds/{buildId}/logs` | Get scrubbed build log lines |
| `GET` | `/api/v1/projects/{projectId}/images` | List built container images & Trivy scan counts |
| `DELETE` | `/api/v1/images/{imageId}` | Mark image for cleanup (`retained = false`) |
| `GET` | `/api/v1/artifacts/download-url?uri=...` | Generate S3 presigned URL or local download endpoint |

### Deployments, Infrastructure, Monitoring & Notifications
| Method | Path | Description |
| :--- | :--- | :--- |
| `GET` | `/api/v1/deployments` | List recent deployments |
| `POST` | `/api/v1/environments/{envId}/deployments` | Trigger deployment (`202 Accepted`) |
| `GET` | `/api/v1/environments/{envId}/deployments` | List revisions for an environment |
| `POST` | `/api/v1/deployments/{deploymentId}/rollback` | Roll back environment to a prior deployment image (`202 Accepted`) |
| `PATCH` | `/api/v1/environments/{envId}/scale` | Scale replicas on Kubernetes or AWS ECS Fargate |
| `GET` | `/api/v1/infrastructure/k8s/resources` | Inspect live Kubernetes Deployments, Pods, and Services |
| `GET` | `/api/v1/infrastructure/k8s/pods/{podName}/logs` | Tail container logs from a Kubernetes Pod |
| `GET` | `/api/v1/infrastructure/aws/overview` | Live AWS STS, ECS, ECR, and S3 overview |
| `GET` | `/api/v1/monitoring/summary` | Aggregated DB operational metrics + Prometheus status |
| `GET` | `/api/v1/monitoring/environments/{envId}/metrics` | Query Prometheus (K8s) or CloudWatch (ECS) metrics |
| `GET` | `/api/v1/monitoring/environments/{envId}/logs` | Query CloudWatch Logs (ECS) |
| `GET` | `/api/v1/notifications` | List unread count and notifications |
| `PATCH` | `/api/v1/notifications/{id}/read` | Mark notification read |
| `POST` | `/api/v1/notifications/read-all` | Mark all notifications read |
