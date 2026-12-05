package com.cloudops.platform.scm.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class ScmDtos {

    private ScmDtos() {}

    public record ConnectRepositoryRequest(
            @NotBlank @Size(max = 120) String repoOwner,
            @NotBlank @Size(max = 150) String repoName,
            @NotBlank @Size(max = 500)
            @Pattern(regexp = "^https://github\\.com/[^\\s]+$", message = "Clone URL must be a valid https://github.com/ URL")
            String cloneUrl,
            @NotBlank @Size(max = 120) String defaultBranch,
            @NotBlank @Size(max = 255) String dockerfilePath,
            @Size(max = 500) String accessToken,
            @Size(max = 255) String webhookSecret
    ) {}

    public record RepositoryResponse(
            UUID id,
            UUID projectId,
            String provider,
            String repoOwner,
            String repoName,
            String cloneUrl,
            String defaultBranch,
            String dockerfilePath,
            boolean hasAccessToken,
            boolean hasWebhookSecret,
            Instant lastSyncedAt,
            Instant createdAt
    ) {}

    public record GitHubBranchInfo(
            String name,
            String commitSha,
            boolean isProtected
    ) {}

    public record GitHubSyncResponse(
            String fullName,
            String defaultBranch,
            boolean isPrivate,
            String htmlUrl,
            List<GitHubBranchInfo> branches
    ) {}
}
