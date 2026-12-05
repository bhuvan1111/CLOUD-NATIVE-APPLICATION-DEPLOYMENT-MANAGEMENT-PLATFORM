from pathlib import Path

import boto3
from botocore.exceptions import BotoCoreError, ClientError


class StorageUploadError(RuntimeError):
    """Raised when artifact upload to S3 or local filesystem fails."""


class ArtifactStorageUploader:
    def __init__(self, local_base_dir: str, aws_region: str):
        self.local_base_dir = Path(local_base_dir).resolve()
        self.aws_region = aws_region

    def upload_text(
        self,
        provider: str,
        object_key: str,
        content: str,
        s3_bucket: str | None = None,
        content_type: str = "text/plain",
        s3_client=None,
    ) -> str:
        clean_key = object_key.replace("\\", "/").lstrip("/")
        if provider.upper() == "AWS_S3":
            if not s3_bucket:
                raise StorageUploadError("STORAGE_PROVIDER is AWS_S3 but s3Bucket is not configured.")
            client = s3_client or boto3.client("s3", region_name=self.aws_region)
            try:
                client.put_object(
                    Bucket=s3_bucket,
                    Key=clean_key,
                    Body=content.encode("utf-8"),
                    ContentType=content_type,
                    ServerSideEncryption="AES256",
                )
                return f"s3://{s3_bucket}/{clean_key}"
            except ClientError as exc:
                code = exc.response.get("Error", {}).get("Code", "Unknown")
                if code in ("AccessDenied", "403"):
                    raise StorageUploadError(
                        f"S3_ACCESS_DENIED: IAM role lacks s3:PutObject permission on s3://{s3_bucket}/{clean_key}"
                    ) from exc
                raise StorageUploadError(f"S3 upload failed ({code}): {exc}") from exc
            except BotoCoreError as exc:
                raise StorageUploadError(f"AWS SDK error during S3 upload: {exc}") from exc

        target = (self.local_base_dir / clean_key).resolve()
        if not str(target).startswith(str(self.local_base_dir)):
            raise StorageUploadError("Invalid object key escapes local artifact directory.")
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_text(content, encoding="utf-8")
        return f"local://{clean_key}"
