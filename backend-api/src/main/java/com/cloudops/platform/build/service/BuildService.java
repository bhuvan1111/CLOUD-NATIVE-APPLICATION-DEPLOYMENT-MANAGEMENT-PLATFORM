package com.cloudops.platform.build.service;

import com.cloudops.platform.audit.service.AuditService;
import com.cloudops.platform.auth.entity.User;
import com.cloudops.platform.auth.repository.UserRepository;
import com.cloudops.platform.auth.security.UserPrincipal;
import com.cloudops.platform.build.dto.BuildDtos.*;
import com.cloudops.platform.build.entity.BuildJob;
import com.cloudops.platform.build.entity.BuildLog;
import com.cloudops.platform.build.entity.ContainerImage;
import com.cloudops.platform.build.repository.BuildJobRepository;
import com.cloudops.platform.build.repository.BuildLogRepository;
import com.cloudops.platform.build.repository.ContainerImageRepository;
import com.cloudops.platform.common.exception.CloudIntegrationException;
import com.cloudops.platform.common.exception.CloudOpsException;
import com.cloudops.platform.common.exception.ResourceNotFoundException;
import com.cloudops.platform.common.security.AesGcmSecretService;
import com.cloudops.platform.common.security.LogSanitizer;
import com.cloudops.platform.config.CloudOpsProperties;
import com.cloudops.platform.notification.service.NotificationService;
import com.cloudops.platform.project.entity.Project;
import com.cloudops.platform.project.service.ProjectAuthorizationService;
import com.cloudops.platform.scm.entity.RepositoryEntity;
import com.cloudops.platform.scm.repository.RepositoryJpaRepository;
import com.cloudops.platform.storage.StorageService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.*;

@Service
public class BuildService {

    private static final Logger log = LoggerFactory.getLogger(BuildService.class);

    private final BuildJobRepository buildJobRepository;
    private final BuildLogRepository buildLogRepository;
    private final ContainerImageRepository containerImageRepository;
    private final RepositoryJpaRepository repositoryJpaRepository;
    private final UserRepository userRepository;
    private final ProjectAuthorizationService authorizationService;
    private final AesGcmSecretService secretService;
    private final WorkerDispatchClient workerClient;
    private final StorageService storageService;
    private final AuditService auditService;
    private final NotificationService notificationService;
    private final CloudOpsProperties properties;

    public BuildService(BuildJobRepository buildJobRepository,
                        BuildLogRepository buildLogRepository,
                        ContainerImageRepository containerImageRepository,
                        RepositoryJpaRepository repositoryJpaRepository,
                        UserRepository userRepository,
                        ProjectAuthorizationService authorizationService,
                        AesGcmSecretService secretService,
                        WorkerDispatchClient workerClient,
                        StorageService storageService,
                        AuditService auditService,
                        NotificationService notificationService,
                        CloudOpsProperties properties) {
        this.buildJobRepository = buildJobRepository;
        this.buildLogRepository = buildLogRepository;
        this.containerImageRepository = containerImageRepository;
        this.repositoryJpaRepository = repositoryJpaRepository;
        this.userRepository = userRepository;
        this.authorizationService = authorizationService;
        this.secretService = secretService;
        this.workerClient = workerClient;
        this.storageService = storageService;
        this.auditService = auditService;
        this.notificationService = notificationService;
        this.properties = properties;
    }

    @Transactional
    public BuildJobResponse triggerManualBuild(UUID projectId, TriggerBuildRequest req,
                                               UserPrincipal principal, String ipAddress) {
        Project project = authorizationService.requireAccessibleProject(projectId, principal);
        User user = userRepository.findById(principal.getUserId())
                .orElseThrow(() -> new ResourceNotFoundException("User", principal.getUserId()));
        return createAndDispatchBuild(project, user, "MANUAL", req.branch(), req.commitSha(), req.commitMessage(), ipAddress);
    }

    @Transactional
    public BuildJobResponse triggerWebhookBuild(Project project, String branch, String commitSha,
                                                String commitMessage, String ipAddress) {
        return createAndDispatchBuild(project, project.getOwner(), "WEBHOOK", branch, commitSha, commitMessage, ipAddress);
    }

    private BuildJobResponse createAndDispatchBuild(Project project, User actor, String triggerType,
                                                    String requestedBranch, String commitSha,
                                                    String commitMessage, String ipAddress) {
        RepositoryEntity repo = repositoryJpaRepository.findByProjectId(project.getId())
                .orElseThrow(() -> new CloudOpsException(HttpStatus.BAD_REQUEST, "REPOSITORY_NOT_CONNECTED",
                        "Connect a GitHub repository before triggering builds."));

        int nextBuildNo = buildJobRepository.findMaxBuildNumberByProjectId(project.getId()) + 1;
        String branch = (requestedBranch != null && !requestedBranch.isBlank())
                ? requestedBranch.trim()
                : repo.getDefaultBranch();

        BuildJob job = new BuildJob();
        job.setProject(project);
        job.setRepository(repo);
        job.setTriggeredBy(actor);
        job.setBuildNumber(nextBuildNo);
        job.setTriggerType(triggerType);
        job.setBranch(branch);
        job.setCommitSha(commitSha != null && !commitSha.isBlank() ? commitSha.trim() : "HEAD");
        job.setCommitMessage(commitMessage);
        job.setStatus("QUEUED");
        BuildJob saved = buildJobRepository.save(job);

        appendLogLine(saved, 1, "QUEUE", "INFO",
                "Build #" + nextBuildNo + " queued for " + repo.getRepoOwner() + "/" + repo.getRepoName() + "@" + branch);

        String decryptedToken = null;
        if (repo.getEncryptedAccessToken() != null && repo.getTokenIv() != null) {
            decryptedToken = secretService.decrypt(repo.getEncryptedAccessToken(), repo.getTokenIv());
        }

        Map<String, Object> workerPayload = new LinkedHashMap<>();
        workerPayload.put("buildJobId", saved.getId().toString());
        workerPayload.put("projectId", project.getId().toString());
        workerPayload.put("projectSlug", project.getSlug());
        workerPayload.put("buildNumber", nextBuildNo);
        workerPayload.put("cloneUrl", repo.getCloneUrl());
        workerPayload.put("branch", branch);
        workerPayload.put("commitSha", saved.getCommitSha());
        workerPayload.put("dockerfilePath", repo.getDockerfilePath());
        workerPayload.put("gitToken", decryptedToken);
        workerPayload.put("ecrRegistry", properties.aws().ecrRegistry());
        workerPayload.put("storageProvider", properties.storage().provider());
        workerPayload.put("s3Bucket", properties.storage().s3Bucket());

        try {
            workerClient.postSigned("/internal/v1/jobs/build", workerPayload);
            auditService.record(actor != null ? actor.getId() : null,
                    actor != null ? actor.getUsername() : "webhook",
                    "BUILD_TRIGGER", "BUILD", saved.getId().toString(), "SUCCESS", ipAddress,
                    Map.of("projectId", project.getId().toString(), "buildNumber", nextBuildNo, "triggerType", triggerType));
        } catch (CloudIntegrationException ex) {
            String safeErr = LogSanitizer.scrub(ex.getMessage());
            saved.setStatus("FAILED");
            saved.setErrorSummary(safeErr);
            saved.setFinishedAt(Instant.now());
            buildJobRepository.save(saved);
            appendLogLine(saved, 2, "DISPATCH", "ERROR", safeErr);
            auditService.record(actor != null ? actor.getId() : null,
                    actor != null ? actor.getUsername() : "webhook",
                    "BUILD_TRIGGER", "BUILD", saved.getId().toString(), "FAILURE", ipAddress,
                    Map.of("error", safeErr));
            if (actor != null) {
                notificationService.notifyUser(actor.getId(), "ERROR",
                        "Build #" + nextBuildNo + " failed to dispatch", safeErr, "/builds");
            }
        }

        return toBuildResponse(saved);
    }

    @Transactional(readOnly = true)
    public List<BuildJobResponse> listRecentBuilds(UserPrincipal principal) {
        List<BuildJob> jobs = principal.isAdmin()
                ? buildJobRepository.findTop50ByOrderByCreatedAtDesc()
                : buildJobRepository.findTop50ByProjectOwnerIdOrderByCreatedAtDesc(principal.getUserId());
        return jobs.stream().map(this::toBuildResponse).toList();
    }

    @Transactional(readOnly = true)
    public List<BuildJobResponse> listProjectBuilds(UUID projectId, UserPrincipal principal) {
        authorizationService.requireAccessibleProject(projectId, principal);
        return buildJobRepository.findAllByProjectIdOrderByBuildNumberDesc(projectId)
                .stream().map(this::toBuildResponse).toList();
    }

    @Transactional(readOnly = true)
    public BuildJobResponse getBuild(UUID buildId, UserPrincipal principal) {
        BuildJob job = buildJobRepository.findById(buildId)
                .orElseThrow(() -> new ResourceNotFoundException("BuildJob", buildId));
        authorizationService.requireAccessibleProject(job.getProject().getId(), principal);
        return toBuildResponse(job);
    }

    @Transactional(readOnly = true)
    public List<BuildLogEntryDto> getBuildLogs(UUID buildId, UserPrincipal principal) {
        BuildJob job = buildJobRepository.findById(buildId)
                .orElseThrow(() -> new ResourceNotFoundException("BuildJob", buildId));
        authorizationService.requireAccessibleProject(job.getProject().getId(), principal);
        return buildLogRepository.findAllByBuildJobIdOrderBySequenceNoAsc(buildId).stream()
                .map(l -> new BuildLogEntryDto(l.getId(), l.getSequenceNo(), l.getStepName(),
                        l.getLogLevel(), l.getMessage(), l.getLoggedAt()))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<ContainerImageResponse> listProjectImages(UUID projectId, UserPrincipal principal) {
        authorizationService.requireAccessibleProject(projectId, principal);
        return containerImageRepository.findAllByProjectIdOrderByPushedAtDesc(projectId)
                .stream().map(this::toImageResponse).toList();
    }

    @Transactional
    public void deleteImage(UUID imageId, UserPrincipal principal, String ipAddress) {
        ContainerImage img = containerImageRepository.findById(imageId)
                .orElseThrow(() -> new ResourceNotFoundException("ContainerImage", imageId));
        authorizationService.requireAccessibleProject(img.getProject().getId(), principal);
        img.setRetained(false);
        containerImageRepository.save(img);
        auditService.record(principal.getUserId(), principal.getUsername(), "IMAGE_MARK_PRUNED",
                "IMAGE", imageId.toString(), "SUCCESS", ipAddress, Map.of("tag", img.getImageTag()));
    }

    @Transactional
    public BuildJobResponse handleWorkerStatusUpdate(UUID buildId, InternalBuildStatusUpdate update) {
        BuildJob job = buildJobRepository.findById(buildId)
                .orElseThrow(() -> new ResourceNotFoundException("BuildJob", buildId));

        String nextStatus = update.status().toUpperCase(Locale.ROOT);
        job.setStatus(nextStatus);
        if (update.commitSha() != null && !update.commitSha().isBlank()) {
            job.setCommitSha(update.commitSha());
        }
        if ("CLONING".equals(nextStatus) && job.getStartedAt() == null) {
            job.setStartedAt(Instant.now());
        }
        if ("SUCCEEDED".equals(nextStatus) || "FAILED".equals(nextStatus)) {
            job.setFinishedAt(Instant.now());
            if (update.logStorageUri() != null && !update.logStorageUri().isBlank()) {
                job.setLogStorageUri(update.logStorageUri());
            } else {
                archiveBuildLogsIfPresent(job);
            }
        }
        if (update.errorSummary() != null) {
            job.setErrorSummary(LogSanitizer.scrub(update.errorSummary()));
        }

        BuildJob saved = buildJobRepository.save(job);

        if (update.image() != null && "SUCCEEDED".equals(nextStatus)) {
            ContainerImage img = containerImageRepository.findByBuildJobId(buildId).orElseGet(ContainerImage::new);
            img.setProject(job.getProject());
            img.setBuildJob(saved);
            img.setRegistryUri(update.image().registryUri());
            img.setImageTag(update.image().imageTag());
            img.setImageDigest(update.image().imageDigest());
            img.setSizeBytes(update.image().sizeBytes());
            img.setScanStatus(update.image().scanStatus() != null ? update.image().scanStatus() : "PASSED");
            img.setCriticalVulns(update.image().criticalVulns());
            img.setHighVulns(update.image().highVulns());
            img.setScanReportUri(update.image().scanReportUri());
            img.setRetained(true);
            img.setPushedAt(Instant.now());
            containerImageRepository.save(img);
        }

        if (job.getTriggeredBy() != null && ("SUCCEEDED".equals(nextStatus) || "FAILED".equals(nextStatus))) {
            String sev = "SUCCEEDED".equals(nextStatus) ? "SUCCESS" : "ERROR";
            String msg = "SUCCEEDED".equals(nextStatus)
                    ? "Build #" + job.getBuildNumber() + " completed and image pushed."
                    : "Build #" + job.getBuildNumber() + " failed: " + saved.getErrorSummary();
            notificationService.notifyUser(job.getTriggeredBy().getId(), sev,
                    "Build #" + job.getBuildNumber() + " " + nextStatus, msg, "/builds");
        }

        return toBuildResponse(saved);
    }

    @Transactional
    public void handleWorkerLogBatch(UUID buildId, InternalLogBatchRequest req) {
        BuildJob job = buildJobRepository.findById(buildId)
                .orElseThrow(() -> new ResourceNotFoundException("BuildJob", buildId));
        if (req.lines() == null || req.lines().isEmpty()) {
            return;
        }
        int nextSeq = buildLogRepository.findMaxSequenceByBuildJobId(buildId);
        List<BuildLog> entities = new ArrayList<>();
        for (InternalLogLine line : req.lines()) {
            BuildLog bl = new BuildLog();
            bl.setBuildJob(job);
            bl.setSequenceNo(line.sequenceNo() > nextSeq ? line.sequenceNo() : ++nextSeq);
            bl.setStepName(line.stepName() != null ? line.stepName() : "BUILD");
            bl.setLogLevel(line.logLevel() != null ? line.logLevel() : "INFO");
            bl.setMessage(LogSanitizer.scrub(line.message()));
            bl.setLoggedAt(line.loggedAt() != null ? line.loggedAt() : Instant.now());
            entities.add(bl);
        }
        buildLogRepository.saveAll(entities);
    }

    private void archiveBuildLogsIfPresent(BuildJob job) {
        List<BuildLog> logs = buildLogRepository.findAllByBuildJobIdOrderBySequenceNoAsc(job.getId());
        if (logs.isEmpty()) {
            return;
        }
        StringBuilder sb = new StringBuilder();
        for (BuildLog entry : logs) {
            sb.append(entry.getLoggedAt()).append(" [").append(entry.getStepName()).append("] ")
                    .append(entry.getLogLevel()).append(": ").append(entry.getMessage()).append("\n");
        }
        try {
            String key = "builds/" + job.getProject().getSlug() + "/build-" + job.getBuildNumber() + ".log";
            var loc = storageService.storeText(key, sb.toString(), "text/plain");
            job.setLogStorageUri(loc.uri());
        } catch (Exception ex) {
            log.warn("Unable to archive logs for build {}: {}", job.getId(), ex.getMessage());
        }
    }

    private void appendLogLine(BuildJob job, int seq, String step, String level, String message) {
        BuildLog bl = new BuildLog();
        bl.setBuildJob(job);
        bl.setSequenceNo(seq);
        bl.setStepName(step);
        bl.setLogLevel(level);
        bl.setMessage(LogSanitizer.scrub(message));
        bl.setLoggedAt(Instant.now());
        buildLogRepository.save(bl);
    }

    public BuildJobResponse toBuildResponse(BuildJob b) {
        return new BuildJobResponse(
                b.getId(), b.getProject().getId(), b.getProject().getName(),
                b.getRepository().getId(), b.getBuildNumber(), b.getTriggerType(),
                b.getBranch(), b.getCommitSha(), b.getCommitMessage(),
                b.getStatus(), b.getLogStorageUri(), b.getErrorSummary(),
                b.getStartedAt(), b.getFinishedAt(), b.getCreatedAt()
        );
    }

    public ContainerImageResponse toImageResponse(ContainerImage i) {
        return new ContainerImageResponse(
                i.getId(), i.getProject().getId(), i.getBuildJob().getId(),
                i.getRegistryUri(), i.getImageTag(), i.getImageDigest(),
                i.getSizeBytes(), i.getScanStatus(), i.getCriticalVulns(),
                i.getHighVulns(), i.getScanReportUri(), i.isRetained(), i.getPushedAt()
        );
    }
}
