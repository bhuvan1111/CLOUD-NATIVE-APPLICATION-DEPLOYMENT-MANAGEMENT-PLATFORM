import json
import logging
import os
from typing import Any

import boto3
from botocore.exceptions import BotoCoreError, ClientError

logger = logging.getLogger("cloudops.lambda.deploy_events")
logger.setLevel(logging.INFO)


def lambda_handler(event: dict[str, Any], context: Any = None, sns_client=None) -> dict[str, Any]:
    """
    Processes Amazon EventBridge ECS Task State Change events.
    Logs structured diagnostics and publishes alerts via SNS when tasks stop abnormally.
    """
    detail = event.get("detail", {})
    cluster_arn = detail.get("clusterArn", "unknown")
    task_arn = detail.get("taskArn", "unknown")
    last_status = detail.get("lastStatus", "UNKNOWN")
    desired_status = detail.get("desiredStatus", "UNKNOWN")
    stopped_reason = detail.get("stoppedReason", "")

    abnormal = last_status == "STOPPED" and (
        "Essential container" in stopped_reason
        or "OutOfMemory" in stopped_reason
        or "Error" in stopped_reason
        or desired_status == "RUNNING"
    )

    alert_payload = {
        "clusterArn": cluster_arn,
        "taskArn": task_arn,
        "lastStatus": last_status,
        "desiredStatus": desired_status,
        "stoppedReason": stopped_reason,
        "abnormalStop": abnormal,
    }

    topic_arn = os.getenv("ALERT_SNS_TOPIC_ARN", "")
    notified = False
    if abnormal and topic_arn:
        sns = sns_client or boto3.client("sns", region_name=os.getenv("AWS_REGION", "ap-south-1"))
        try:
            sns.publish(
                TopicArn=topic_arn,
                Subject="CloudOps Alert: ECS Task Stopped Abnormally",
                Message=json.dumps(alert_payload, indent=2),
            )
            notified = True
        except (ClientError, BotoCoreError) as exc:
            logger.error("Failed to publish SNS alert: %s", exc)
            raise RuntimeError(f"SNS publish failed: {exc}") from exc

    logger.info("Processed ECS event: %s", json.dumps({**alert_payload, "snsNotified": notified}))
    return {**alert_payload, "snsNotified": notified}
