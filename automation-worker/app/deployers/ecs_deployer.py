import os
from typing import Any

import boto3
from botocore.exceptions import BotoCoreError, ClientError

from app.core.schemas import DeployJobPayload, ScaleJobPayload


class EcsDeployError(RuntimeError):
    """Raised when AWS ECS Fargate deployment or scaling fails."""


class EcsFargateDeployer:
    def deploy(self, payload: DeployJobPayload, ecs_client=None) -> dict[str, Any]:
        client = ecs_client or boto3.client("ecs", region_name=payload.awsRegion)
        family = f"{payload.projectSlug}-{payload.environmentName.lower()}"
        execution_role = os.getenv("ECS_EXECUTION_ROLE_ARN", "")
        task_role = os.getenv("ECS_TASK_ROLE_ARN", "")
        subnets = [s.strip() for s in os.getenv("ECS_SUBNET_IDS", "").split(",") if s.strip()]
        sgs = [s.strip() for s in os.getenv("ECS_SECURITY_GROUP_IDS", "").split(",") if s.strip()]

        if not execution_role:
            raise EcsDeployError("ECS_EXECUTION_ROLE_ARN environment variable is required for Fargate deployment.")

        try:
            task_def_args: dict[str, Any] = {
                "family": family,
                "networkMode": "awsvpc",
                "requiresCompatibilities": ["FARGATE"],
                "cpu": str(max(256, payload.cpuMillicores)),
                "memory": str(max(512, payload.memoryMb)),
                "executionRoleArn": execution_role,
                "containerDefinitions": [
                    {
                        "name": family,
                        "image": payload.imageUri,
                        "essential": True,
                        "portMappings": [{"containerPort": payload.containerPort, "protocol": "tcp"}],
                        "environment": [{"name": k, "value": str(v)} for k, v in payload.envVars.items()],
                    }
                ],
            }
            if task_role:
                task_def_args["taskRoleArn"] = task_role

            td_resp = client.register_task_definition(**task_def_args)
            td_arn = td_resp["taskDefinition"]["taskDefinitionArn"]

            desc = client.describe_services(cluster=payload.namespaceOrCluster, services=[family])
            existing = [s for s in desc.get("services", []) if s.get("status") != "INACTIVE"]

            if existing:
                svc_resp = client.update_service(
                    cluster=payload.namespaceOrCluster,
                    service=family,
                    taskDefinition=td_arn,
                    desiredCount=payload.desiredReplicas,
                    forceNewDeployment=True,
                )
                service_arn = svc_resp["service"]["serviceArn"]
            else:
                if not subnets or not sgs:
                    raise EcsDeployError("ECS_SUBNET_IDS and ECS_SECURITY_GROUP_IDS are required to create a new ECS service.")
                svc_resp = client.create_service(
                    cluster=payload.namespaceOrCluster,
                    serviceName=family,
                    taskDefinition=td_arn,
                    desiredCount=payload.desiredReplicas,
                    launchType="FARGATE",
                    networkConfiguration={
                        "awsvpcConfiguration": {
                            "subnets": subnets,
                            "securityGroups": sgs,
                            "assignPublicIp": "ENABLED",
                        }
                    },
                )
                service_arn = svc_resp["service"]["serviceArn"]

            return {
                "status": "HEALTHY",
                "externalResourceId": service_arn,
                "serviceEndpoint": f"ecs://{payload.namespaceOrCluster}/{family}",
                "taskDefinitionArn": td_arn,
            }
        except (ClientError, BotoCoreError) as exc:
            raise EcsDeployError(f"ECS_DEPLOYMENT_FAILED: {exc}") from exc

    def scale(self, payload: ScaleJobPayload, ecs_client=None) -> dict[str, Any]:
        client = ecs_client or boto3.client("ecs", region_name=payload.awsRegion)
        family = f"{payload.projectSlug}-{payload.environmentName.lower()}"
        try:
            resp = client.update_service(
                cluster=payload.namespaceOrCluster,
                service=family,
                desiredCount=payload.desiredReplicas,
            )
            return {
                "status": "SCALED",
                "target": "AWS_ECS",
                "resource": resp["service"]["serviceArn"],
                "desiredReplicas": payload.desiredReplicas,
            }
        except (ClientError, BotoCoreError) as exc:
            raise EcsDeployError(f"ECS_SCALE_FAILED: {exc}") from exc
