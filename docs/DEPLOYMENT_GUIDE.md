# CloudOps Deployment Guide (Kubernetes & AWS ECS Fargate)

## 1. Local Kubernetes Deployment with `kind`

### 1.1 Create Local Multi-Node Cluster
```bash
kind create cluster --config infra/k8s/kind-config.yaml
```

### 1.2 Build and Load Container Images into `kind`
```bash
docker build -t cloudops/backend-api:1.0.0 ./backend-api
docker build -t cloudops/automation-worker:1.0.0 ./automation-worker
docker build -t cloudops/frontend:1.0.0 ./frontend

kind load docker-image cloudops/backend-api:1.0.0 --name cloudops-local
kind load docker-image cloudops/automation-worker:1.0.0 --name cloudops-local
kind load docker-image cloudops/frontend:1.0.0 --name cloudops-local
```

### 1.3 Apply Kubernetes Manifests
```bash
cp infra/k8s/02-secrets.example.yaml infra/k8s/02-secrets.yaml
# Edit infra/k8s/02-secrets.yaml with real strong secrets

kubectl apply -f infra/k8s/00-namespace.yaml
kubectl apply -f infra/k8s/01-configmap.yaml
kubectl apply -f infra/k8s/02-secrets.yaml
kubectl apply -f infra/k8s/03-postgres.yaml
kubectl apply -f infra/k8s/04-backend-deployment.yaml
kubectl apply -f infra/k8s/05-worker-deployment.yaml
kubectl apply -f infra/k8s/06-frontend-deployment.yaml
kubectl apply -f infra/k8s/07-ingress.yaml
kubectl apply -f infra/k8s/08-hpa.yaml
```

Verify rollouts:
```bash
kubectl -n cloudops-system get pods,svc,hpa
```

---

## 2. Hosted AWS ECS Fargate Deployment (Terraform)

### 2.1 Provision Infrastructure (`dev` Cost-Protected Profile)
```bash
cd infra/terraform/environments/dev
cp terraform.tfvars.example terraform.tfvars
# Set globally unique s3_bucket_name and your alert_email
terraform init
terraform plan -out=tfplan
terraform apply tfplan
```

### 2.2 Push Images to ECR & Scale Services Up for Demo
```bash
aws ecr get-login-password --region ap-south-1 | docker login --username AWS --password-stdin <ACCOUNT_ID>.dkr.ecr.ap-south-1.amazonaws.com
# Tag & push backend-api, automation-worker, frontend
terraform apply -var="desired_count=1" -var="enable_alb=true"
```

### 2.3 Scale Down / Destroy After Testing (Avoid Ongoing Charges)
```bash
# Option A: Keep ECR/S3 idle (< \$0.25/mo) with 0 running tasks and no ALB:
terraform apply -var="desired_count=0" -var="enable_alb=false"

# Option B: Complete teardown (\$0.00/mo):
terraform destroy
```
