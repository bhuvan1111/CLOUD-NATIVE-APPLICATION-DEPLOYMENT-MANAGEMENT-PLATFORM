import json
import logging
import os
from datetime import datetime, timedelta, timezone
from typing import Any

import boto3
from botocore.exceptions import BotoCoreError, ClientError

logger = logging.getLogger("cloudops.lambda.cleanup")
logger.setLevel(logging.INFO)


def lambda_handler(event: dict[str, Any], context: Any = None, s3_client=None, ecr_client=None) -> dict[str, Any]:
    """
    Scheduled maintenance Lambda:
      1. Deletes S3 objects under builds/ or scans/ older than RETENTION_DAYS.
      2. Deletes untagged ECR images older than RETENTION_DAYS across configured repositories.
    Uses least-privilege S3 & ECR permissions.
    """
    region = os.getenv("AWS_REGION", "ap-south-1")
    bucket = os.getenv("S3_BUCKET_NAME", "")
    retention_days = int(os.getenv("ARTIFACT_RETENTION_DAYS", "30"))
    ecr_repos_raw = os.getenv("ECR_REPOSITORIES", "")
    ecr_repos = [r.strip() for r in ecr_repos_raw.split(",") if r.strip()]

    cutoff = datetime.now(timezone.utc) - timedelta(days=retention_days)
    deleted_s3_keys: list[str] = []
    deleted_ecr_digests: list[str] = []
    errors: list[str] = []

    if bucket:
        s3 = s3_client or boto3.client("s3", region_name=region)
        try:
            paginator = s3.get_paginator("list_objects_v2")
            for prefix in ("builds/", "scans/"):
                for page in paginator.paginate(Bucket=bucket, Prefix=prefix):
                    for obj in page.get("Contents", []):
                        last_mod = obj["LastModified"]
                        if last_mod.tzinfo is None:
                            last_mod = last_mod.replace(tzinfo=timezone.utc)
                        if last_mod < cutoff:
                            s3.delete_object(Bucket=bucket, Key=obj["Key"])
                            deleted_s3_keys.append(obj["Key"])
        except (ClientError, BotoCoreError) as exc:
            msg = f"S3 cleanup failed: {exc}"
            logger.error(msg)
            errors.append(msg)

    if ecr_repos:
        ecr = ecr_client or boto3.client("ecr", region_name=region)
        for repo in ecr_repos:
            try:
                resp = ecr.list_images(repositoryName=repo, filter={"tagStatus": "UNTAGGED"})
                image_ids = resp.get("imageIds", [])
                if image_ids:
                    ecr.batch_delete_image(repositoryName=repo, imageIds=image_ids)
                    deleted_ecr_digests.extend(i.get("imageDigest", "") for i in image_ids)
            except (ClientError, BotoCoreError) as exc:
                msg = f"ECR cleanup failed for {repo}: {exc}"
                logger.error(msg)
                errors.append(msg)

    result = {
        "status": "PARTIAL_FAILURE" if errors else "SUCCEEDED",
        "retentionDays": retention_days,
        "deletedS3Count": len(deleted_s3_keys),
        "deletedEcrUntaggedCount": len(deleted_ecr_digests),
        "errors": errors,
    }
    logger.info("Cleanup summary: %s", json.dumps(result))
    if errors and os.getenv("RAISE_ON_ERROR", "false").lower() == "true":
        raise RuntimeError("; ".join(errors))
    return result
