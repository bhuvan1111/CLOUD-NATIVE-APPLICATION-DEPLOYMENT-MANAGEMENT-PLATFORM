from pydantic import BaseModel, Field, field_validator


class BuildJobPayload(BaseModel):
    buildJobId: str
    projectId: str
    projectSlug: str = Field(min_length=1, max_length=140)
    buildNumber: int = Field(ge=1)
    cloneUrl: str
    branch: str = Field(min_length=1, max_length=120)
    commitSha: str = "HEAD"
    dockerfilePath: str = "Dockerfile"
    gitToken: str | None = None
    ecrRegistry: str | None = None
    storageProvider: str = "LOCAL_FS"
    s3Bucket: str | None = None

    @field_validator("cloneUrl")
    @classmethod
    def validate_clone_url(cls, value: str) -> str:
        if not value.startswith("https://"):
            raise ValueError("cloneUrl must use https://")
        return value

    @field_validator("dockerfilePath")
    @classmethod
    def validate_dockerfile_path(cls, value: str) -> str:
        cleaned = value.replace("\\", "/").lstrip("/")
        if ".." in cleaned.split("/"):
            raise ValueError("dockerfilePath cannot traverse parent directories")
        return cleaned


class DeployJobPayload(BaseModel):
    deploymentId: str
    projectId: str
    projectSlug: str = Field(min_length=1, max_length=140)
    environmentName: str = Field(min_length=1, max_length=40)
    targetType: str = Field(pattern="^(KUBERNETES|AWS_ECS)$")
    namespaceOrCluster: str = Field(min_length=1, max_length=120)
    desiredReplicas: int = Field(ge=0, le=20)
    cpuMillicores: int = Field(ge=100, le=8000)
    memoryMb: int = Field(ge=128, le=16384)
    containerPort: int = Field(ge=1, le=65535)
    envVars: dict[str, str] = Field(default_factory=dict)
    imageUri: str = Field(min_length=1)
    revisionNumber: int = Field(ge=1)
    awsRegion: str = "ap-south-1"


class ScaleJobPayload(BaseModel):
    projectSlug: str = Field(min_length=1, max_length=140)
    environmentName: str = Field(min_length=1, max_length=40)
    targetType: str = Field(pattern="^(KUBERNETES|AWS_ECS)$")
    namespaceOrCluster: str = Field(min_length=1, max_length=120)
    desiredReplicas: int = Field(ge=0, le=20)
    awsRegion: str = "ap-south-1"
