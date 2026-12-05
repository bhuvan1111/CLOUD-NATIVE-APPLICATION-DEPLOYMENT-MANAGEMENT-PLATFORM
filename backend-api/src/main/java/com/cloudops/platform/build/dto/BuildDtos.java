package com.cloudops.platform.build.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class BuildDtos {

    private BuildDtos() {}

    public record TriggerBuildRequest(
            @Size(max = 120) String branch,
            @Size(max = 64) String commitSha,
            @Size(max = 500) String commitMessage
    ) {}

    public record BuildJobResponse(
            UUID id,
            UUID projectId,
            String projectName,
            UUID repositoryId,
            int buildNumber,
            String triggerType,
            String branch,
            String commitSha,
            String commitMessage,
            String status,
            String logStorageUri,
            String errorSummary,
            Instant startedAt,
            Instant finishedAt,
            Instant createdAt
    ) {}

    public record BuildLogEntryDto(
            long id,
            int sequenceNo,
            String stepName,
            String logLevel,
            String message,
            Instant loggedAt
    ) {}

    public record ContainerImageResponse(
            UUID id,
            UUID projectId,
            UUID buildJobId,
            String registryUri,
            String imageTag,
            String imageDigest,
            Long sizeBytes,
            String scanStatus,
            int criticalVulns,
            int highVulns,
            String scanReportUri,
            boolean retained,
            Instant pushedAt
    ) {}

    public record InternalBuildStatusUpdate(
            @NotBlank String status,
            String commitSha,
            String logStorageUri,
            String errorSummary,
            InternalImageResult image
    ) {}

    public record InternalImageResult(
            String registryUri,
            String imageTag,
            String imageDigest,
            Long sizeBytes,
            String scanStatus,
            int criticalVulns,
            int highVulns,
            String scanReportUri
    ) {}

    public record InternalLogBatchRequest(
            List<InternalLogLine> lines
    ) {}

    public record InternalLogLine(
            int sequenceNo,
            String stepName,
            String logLevel,
            String message,
            Instant loggedAt
    ) {}
}
