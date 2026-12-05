package com.cloudops.platform.deployment.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;
import java.util.UUID;

public final class DeploymentDtos {

    private DeploymentDtos() {}

    public record TriggerDeploymentRequest(
            @NotNull UUID containerImageId
    ) {}

    public record ScaleEnvironmentRequest(
            @Min(0) @Max(20) int desiredReplicas
    ) {}

    public record DeploymentResponse(
            UUID id,
            UUID projectId,
            String projectName,
            UUID environmentId,
            String environmentName,
            UUID containerImageId,
            String imageTag,
            UUID rollbackFromId,
            int revisionNumber,
            String targetType,
            String status,
            String externalResourceId,
            String serviceEndpoint,
            String failureReason,
            Integer durationSeconds,
            Instant startedAt,
            Instant completedAt
    ) {}

    public record InternalDeploymentStatusUpdate(
            @NotBlank String status,
            String externalResourceId,
            String serviceEndpoint,
            String failureReason
    ) {}
}
