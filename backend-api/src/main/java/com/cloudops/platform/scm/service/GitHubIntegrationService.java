package com.cloudops.platform.scm.service;

import com.cloudops.platform.audit.service.AuditService;
import com.cloudops.platform.auth.security.UserPrincipal;
import com.cloudops.platform.build.service.BuildService;
import com.cloudops.platform.common.exception.CloudIntegrationException;
import com.cloudops.platform.common.exception.CloudOpsException;
import com.cloudops.platform.common.exception.ResourceNotFoundException;
import com.cloudops.platform.common.security.AesGcmSecretService;
import com.cloudops.platform.common.security.HmacSignatureService;
import com.cloudops.platform.project.entity.Project;
import com.cloudops.platform.project.service.ProjectAuthorizationService;
import com.cloudops.platform.scm.dto.ScmDtos.*;
import com.cloudops.platform.scm.entity.RepositoryEntity;
import com.cloudops.platform.scm.repository.RepositoryJpaRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.*;

@Service
public class GitHubIntegrationService {

    private final RepositoryJpaRepository repositoryJpaRepository;
    private final ProjectAuthorizationService authorizationService;
    private final AesGcmSecretService secretService;
    private final HmacSignatureService hmacSignatureService;
    private final BuildService buildService;
    private final AuditService auditService;
    private final RestClient githubRestClient;
    private final ObjectMapper objectMapper;

    public GitHubIntegrationService(RepositoryJpaRepository repositoryJpaRepository,
                                    ProjectAuthorizationService authorizationService,
                                    AesGcmSecretService secretService,
                                    HmacSignatureService hmacSignatureService,
                                    BuildService buildService,
                                    AuditService auditService,
                                    @Qualifier("githubRestClient") RestClient githubRestClient,
                                    ObjectMapper objectMapper) {
        this.repositoryJpaRepository = repositoryJpaRepository;
        this.authorizationService = authorizationService;
        this.secretService = secretService;
        this.hmacSignatureService = hmacSignatureService;
        this.buildService = buildService;
        this.auditService = auditService;
        this.githubRestClient = githubRestClient;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public RepositoryResponse connectOrUpdateRepository(UUID projectId, ConnectRepositoryRequest req,
                                                      UserPrincipal principal, String ipAddress) {
        Project project = authorizationService.requireAccessibleProject(projectId, principal);
        RepositoryEntity entity = repositoryJpaRepository.findByProjectId(projectId)
                .orElseGet(RepositoryEntity::new);

        entity.setProject(project);
        entity.setProvider("GITHUB");
        entity.setRepoOwner(req.repoOwner().trim());
        entity.setRepoName(req.repoName().trim());
        entity.setCloneUrl(req.cloneUrl().trim());
        entity.setDefaultBranch(req.defaultBranch().trim());
        entity.setDockerfilePath(req.dockerfilePath().trim());

        if (req.accessToken() != null && !req.accessToken().isBlank()) {
            var enc = secretService.encrypt(req.accessToken().trim());
            entity.setEncryptedAccessToken(enc.ciphertextBase64());
            entity.setTokenIv(enc.ivBase64());
        }

        if (req.webhookSecret() != null && !req.webhookSecret().isBlank()) {
            var enc = secretService.encrypt(req.webhookSecret().trim());
            entity.setWebhookSecretEncrypted(enc.ciphertextBase64());
            entity.setWebhookSecretIv(enc.ivBase64());
        }

        RepositoryEntity saved = repositoryJpaRepository.save(entity);
        auditService.record(principal.getUserId(), principal.getUsername(), "REPOSITORY_CONNECT",
                "PROJECT", projectId.toString(), "SUCCESS", ipAddress,
                Map.of("repo", saved.getRepoOwner() + "/" + saved.getRepoName()));
        return toResponse(saved);
    }

    @Transactional(readOnly = true)
    public RepositoryResponse getRepository(UUID projectId, UserPrincipal principal) {
        authorizationService.requireAccessibleProject(projectId, principal);
        RepositoryEntity repo = repositoryJpaRepository.findByProjectId(projectId)
                .orElseThrow(() -> new ResourceNotFoundException("Repository for project", projectId));
        return toResponse(repo);
    }

    @Transactional
    public GitHubSyncResponse syncFromGitHub(UUID projectId, UserPrincipal principal, String ipAddress) {
        authorizationService.requireAccessibleProject(projectId, principal);
        RepositoryEntity repo = repositoryJpaRepository.findByProjectId(projectId)
                .orElseThrow(() -> new ResourceNotFoundException("Repository for project", projectId));

        String token = null;
        if (repo.getEncryptedAccessToken() != null && repo.getTokenIv() != null) {
            token = secretService.decrypt(repo.getEncryptedAccessToken(), repo.getTokenIv());
        }

        try {
            var repoSpec = githubRestClient.get()
                    .uri("/repos/{owner}/{repo}", repo.getRepoOwner(), repo.getRepoName());
            if (token != null) {
                repoSpec = repoSpec.header("Authorization", "Bearer " + token);
            }
            Map<String, Object> repoMeta = repoSpec.retrieve().body(new ParameterizedTypeReference<>() {});

            var branchSpec = githubRestClient.get()
                    .uri("/repos/{owner}/{repo}/branches?per_page=30", repo.getRepoOwner(), repo.getRepoName());
            if (token != null) {
                branchSpec = branchSpec.header("Authorization", "Bearer " + token);
            }
            List<Map<String, Object>> branchesRaw = branchSpec.retrieve().body(new ParameterizedTypeReference<>() {});

            List<GitHubBranchInfo> branches = new ArrayList<>();
            if (branchesRaw != null) {
                for (Map<String, Object> b : branchesRaw) {
                    String name = String.valueOf(b.get("name"));
                    boolean prot = Boolean.TRUE.equals(b.get("protected"));
                    String sha = "";
                    if (b.get("commit") instanceof Map<?, ?> commitMap && commitMap.get("sha") != null) {
                        sha = String.valueOf(commitMap.get("sha"));
                    }
                    branches.add(new GitHubBranchInfo(name, sha, prot));
                }
            }

            repo.setLastSyncedAt(Instant.now());
            repositoryJpaRepository.save(repo);

            auditService.record(principal.getUserId(), principal.getUsername(), "REPOSITORY_SYNC",
                    "PROJECT", projectId.toString(), "SUCCESS", ipAddress,
                    Map.of("branchCount", branches.size()));

            String fullName = repoMeta != null ? String.valueOf(repoMeta.get("full_name"))
                    : repo.getRepoOwner() + "/" + repo.getRepoName();
            String defBranch = repoMeta != null && repoMeta.get("default_branch") != null
                    ? String.valueOf(repoMeta.get("default_branch")) : repo.getDefaultBranch();
            boolean isPriv = repoMeta != null && Boolean.TRUE.equals(repoMeta.get("private"));
            String htmlUrl = repoMeta != null && repoMeta.get("html_url") != null
                    ? String.valueOf(repoMeta.get("html_url")) : repo.getCloneUrl();

            return new GitHubSyncResponse(fullName, defBranch, isPriv, htmlUrl, branches);
        } catch (RestClientResponseException ex) {
            throw new CloudIntegrationException(HttpStatus.BAD_GATEWAY, "GITHUB_API_ERROR",
                    "GitHub API returned HTTP " + ex.getStatusCode().value() + " for "
                            + repo.getRepoOwner() + "/" + repo.getRepoName() + ".", ex);
        } catch (Exception ex) {
            throw new CloudIntegrationException(HttpStatus.SERVICE_UNAVAILABLE, "GITHUB_UNREACHABLE",
                    "Unable to reach GitHub API: " + ex.getMessage(), ex);
        }
    }

    @Transactional
    public Map<String, Object> processWebhook(String eventType, String signatureHeader, byte[] rawBody, String ipAddress) {
        JsonNode root;
        try {
            root = objectMapper.readTree(rawBody);
        } catch (Exception ex) {
            throw new CloudOpsException(HttpStatus.BAD_REQUEST, "INVALID_WEBHOOK_PAYLOAD", "Malformed JSON payload.");
        }

        String fullName = root.path("repository").path("full_name").asText("");
        if (!fullName.contains("/")) {
            throw new CloudOpsException(HttpStatus.BAD_REQUEST, "MISSING_REPOSITORY_NAME",
                    "Webhook payload missing repository.full_name.");
        }
        String[] parts = fullName.split("/", 2);
        List<RepositoryEntity> candidates = repositoryJpaRepository
                .findAllByRepoOwnerIgnoreCaseAndRepoNameIgnoreCase(parts[0], parts[1]);

        if (candidates.isEmpty()) {
            throw new ResourceNotFoundException("Connected repository", fullName);
        }

        RepositoryEntity matched = null;
        for (RepositoryEntity candidate : candidates) {
            if (candidate.getWebhookSecretEncrypted() != null && candidate.getWebhookSecretIv() != null) {
                String secret = secretService.decrypt(candidate.getWebhookSecretEncrypted(), candidate.getWebhookSecretIv());
                if (hmacSignatureService.verifyGitHubSignature(secret, rawBody, signatureHeader)) {
                    matched = candidate;
                    break;
                }
            }
        }

        if (matched == null) {
            auditService.record(null, "github-webhook", "GITHUB_WEBHOOK", "REPOSITORY", fullName,
                    "DENIED", ipAddress, Map.of("reason", "invalid_hmac_signature"));
            throw new CloudOpsException(HttpStatus.UNAUTHORIZED, "GITHUB_WEBHOOK_SIGNATURE_INVALID",
                    "Webhook HMAC-SHA256 signature verification failed.");
        }

        if ("ping".equalsIgnoreCase(eventType)) {
            return Map.of("accepted", true, "event", "ping", "repository", fullName);
        }

        String ref = root.path("ref").asText("");
        String branch = ref.startsWith("refs/heads/") ? ref.substring("refs/heads/".length()) : matched.getDefaultBranch();
        String commitSha = root.path("after").asText(root.path("head_commit").path("id").asText("HEAD"));
        String commitMsg = root.path("head_commit").path("message").asText("GitHub webhook push");
        if (commitMsg.length() > 480) {
            commitMsg = commitMsg.substring(0, 480);
        }

        var build = buildService.triggerWebhookBuild(matched.getProject(), branch, commitSha, commitMsg, ipAddress);
        return Map.of(
                "accepted", true,
                "event", eventType != null ? eventType : "push",
                "repository", fullName,
                "buildJobId", build.id().toString(),
                "buildNumber", build.buildNumber()
        );
    }

    private RepositoryResponse toResponse(RepositoryEntity r) {
        return new RepositoryResponse(
                r.getId(), r.getProject().getId(), r.getProvider(),
                r.getRepoOwner(), r.getRepoName(), r.getCloneUrl(),
                r.getDefaultBranch(), r.getDockerfilePath(),
                r.getEncryptedAccessToken() != null && !r.getEncryptedAccessToken().isBlank(),
                r.getWebhookSecretEncrypted() != null && !r.getWebhookSecretEncrypted().isBlank(),
                r.getLastSyncedAt(), r.getCreatedAt()
        );
    }
}
