# AWS Cloud Setup & Student Cost Management Guide

> **Budget Rule:** Never assume AWS Free Tier eligibility. Follow every step below to keep AWS spend near **\$0.00–\$1.08** during validation and **\$0.00** after teardown.

---

## 1. Cost Protection Strategy Before Provisioning

1. **Configure an AWS Billing Alarm / Budget First:** Our Terraform `monitoring` module creates an `aws_budgets_budget` alert at **\$5.00 USD/month** notifying your email at 50% (\$2.50).
2. **Avoid NAT Gateways in `dev`:** Managed NAT Gateways cost ~\$32.85/month even at zero traffic. Our `dev` VPC uses `create_private_subnets = false` and ECS Fargate tasks in public subnets locked down by Security Groups (**\$0.00** idle networking cost).
3. **Avoid Always-On EKS (~\$73/mo) & Always-On ALB (~\$16.20/mo):** Kubernetes runs locally on `kind` (\$0), and `enable_alb = false` by default in `dev` until you run a live demo.
4. **Scale to Zero (`desired_count = 0`):** Fargate bills per second only while tasks run.

## 2. Estimated Pricing Breakdown (On-Demand Reference)

| Resource | Purpose | Pricing Model | Idle Cost | Cleanup / Deletion |
| :--- | :--- | :--- | :--- | :--- |
| **IAM / VPC / Security Groups** | Least-privilege roles & network boundaries | Free | \$0.00 | `terraform destroy` |
| **Amazon S3** | Build logs & Trivy reports (SSE-S3, 30d expiry) | ~\$0.023/GB-mo | ~\$0.03/mo | `force_destroy = true` -> `terraform destroy` |
| **Amazon ECR** | Private Docker image registry (keep last 5 tags) | \$0.10/GB-mo | ~\$0.15/mo | `force_delete = true` -> `terraform destroy` |
| **AWS ECS Fargate** | Serverless containers (`0.25 vCPU`, `0.5 GB`) | ~\$0.0124/task-hr | \$0.00 (`desired_count=0`) | Set `desired_count = 0` or `terraform destroy` |
| **AWS Lambda + EventBridge** | Daily cleanup & ECS abnormal-stop alerts | \$0.20/1M invocations | < \$0.01/mo | `terraform destroy` |
| **Amazon CloudWatch** | Container logs (7-day retention) | \$0.50/GB ingested | ~\$0.03/mo | `terraform destroy` |

## 3. IAM & CLI Setup

1. Create a dedicated IAM user or AWS IAM Identity Center (SSO) profile for local CLI usage—never use the AWS root account.
2. Authenticate locally:
   ```bash
   aws configure --profile cloudops-dev
   aws sts get-caller-identity --profile cloudops-dev
   ```
3. Export credentials in your shell when testing AWS integration (`STORAGE_PROVIDER=AWS_S3`, `AWS_REGION=ap-south-1`):
   ```bash
   export AWS_PROFILE=cloudops-dev
   export AWS_REGION=ap-south-1
   ```
4. For GitHub Actions CI/CD, configure an **IAM OIDC Identity Provider** (`token.actions.githubusercontent.com`) so GitHub Actions exchanges short-lived OIDC tokens without storing long-lived `AWS_ACCESS_KEY_ID` secrets.
