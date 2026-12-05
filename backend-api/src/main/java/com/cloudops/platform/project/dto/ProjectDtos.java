package com.cloudops.platform.project.dto;

import jakarta.validation.constraints.*;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public final class ProjectDtos {

    private ProjectDtos() {}

    public record CreateProjectRequest(
            @NotBlank @Size(min = 2, max = 120) String name,
            @Size(max = 1000) String description,
            @NotBlank @Pattern(regexp = "JAVA_SPRING|PYTHON_FLASK|NODE_EXPRESS|REACT_SPA|DOCKER_GENERIC")
            String runtimeType
    ) {}

    public record UpdateProjectRequest(
            @NotBlank @Size(min = 2, max = 120) String name,
            @Size(max = 1000) String description,
            @Pattern(regexp = "JAVA_SPRING|PYTHON_FLASK|NODE_EXPRESS|REACT_SPA|DOCKER_GENERIC")
            String runtimeType,
            @Pattern(regexp = "ACTIVE|ARCHIVED") String status
    ) {}

    public record ProjectResponse(
            UUID id,
            String name,
            String slug,
            String description,
            UUID ownerId,
            String ownerUsername,
            String runtimeType,
            String status,
            Instant createdAt,
            Instant updatedAt
    ) {}

    public record CreateEnvironmentRequest(
            @NotBlank @Pattern(regexp = "DEV|STAGING|PROD") String name,
            @NotBlank @Pattern(regexp = "KUBERNETES|AWS_ECS") String targetType,
            @NotBlank @Size(max = 120) String namespaceOrCluster,
            @Min(0) @Max(20) int desiredReplicas,
            @Min(100) @Max(8000) int cpuMillicores,
            @Min(128) @Max(16384) int memoryMb,
            @Min(1) @Max(65535) int containerPort,
            Map<String, String> envConfigNonSecret,
            boolean autoDeployOnPush
    ) {}

    public record UpdateEnvironmentRequest(
            @NotBlank @Pattern(regexp = "KUBERNETES|AWS_ECS") String targetType,
            @NotBlank @Size(max = 120) String namespaceOrCluster,
            @Min(0) @Max(20) int desiredReplicas,
            @Min(100) @Max(8000) int cpuMillicores,
            @Min(128) @Max(16384) int memoryMb,
            @Min(1) @Max(65535) int containerPort,
            Map<String, String> envConfigNonSecret,
            boolean autoDeployOnPush
    ) {}

    public record EnvironmentResponse(
            UUID id,
            UUID projectId,
            String name,
            String targetType,
            String namespaceOrCluster,
            int desiredReplicas,
            int cpuMillicores,
            int memoryMb,
            int containerPort,
            Map<String, String> envConfigNonSecret,
            boolean autoDeployOnPush,
            Instant createdAt,
            Instant updatedAt
    ) {}
}
