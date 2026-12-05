package com.cloudops.platform.deployment.service;

import com.cloudops.platform.audit.service.AuditService;
import com.cloudops.platform.auth.entity.User;
import com.cloudops.platform.auth.repository.UserRepository;
import com.cloudops.platform.auth.security.UserPrincipal;
import com.cloudops.platform.build.entity.ContainerImage;
import com.cloudops.platform.build.repository.ContainerImageRepository;
import com.cloudops.platform.build.service.WorkerDispatchClient;
import com.cloudops.platform.common.exception.CloudIntegrationException;
import com.cloudops.platform.common.exception.CloudOpsException;
import com.cloudops.platform.common.exception.ResourceNotFoundException;
import com.cloudops.platform.common.security.LogSanitizer;
import com.cloudops.platform.config.CloudOpsProperties;
import com.cloudops.platform.deployment.dto.DeploymentDtos.*;
import com.cloudops.platform.deployment.entity.Deployment;
import com.cloudops.platform.deployment.repository.DeploymentRepository;
import com.cloudops.platform.notification.service.NotificationService;
import com.cloudops.platform.project.entity.DeploymentEnvironment;
import com.cloudops.platform.project.service.ProjectAuthorizationService;
import com.cloudops.platform.project.service.ProjectService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.*;

@Service
public class DeploymentService {

    private final DeploymentRepository deploymentRepository;
    private final ContainerImageRepository imageRepository;
    private final UserRepository userRepository;
    private final ProjectService projectService;
    private final ProjectAuthorizationService authorizationService;
    private final WorkerDispatchClient workerClient;
    private final AuditService auditService;
    private final NotificationService notificationService;
    private final CloudOpsProperties properties;

    public DeploymentService(DeploymentRepository deploymentRepository,
                             ContainerImageRepository imageRepository,
                             UserRepository userRepository,
                             ProjectService projectService,
                             ProjectAuthorizationService authorizationService,
                             WorkerDispatchClient workerClient,
                             AuditService auditService,
                             NotificationService notificationService,
                             CloudOpsProperties properties) {
        this.deploymentRepository = deploymentRepository;
        this.imageRepository = imageRepository;
        this.userRepository = userRepository;
        this.projectService = projectService;
        this.authorizationService = authorizationService;
        this.workerClient = workerClient;
        this.auditService = auditService;
        this.notificationService = notificationService;
        this.properties = properties;
    }

    @Transactional
    public DeploymentResponse triggerDeployment(UUID envId, TriggerDeploymentRequest req,
                                                UserPrincipal principal, String ipAddress) {
        DeploymentEnvironment env = projectService.requireAccessibleEnvironment(envId, principal);
        ContainerImage image = imageRepository.findById(req.containerImageId())
                .orElseThrow(() -> new ResourceNotFoundException("ContainerImage", req.containerImageId()));
        if (!image.getProject().getId().equals(env.getProject().getId())) {
            throw new CloudOpsException(HttpStatus.BAD_REQUEST, "IMAGE_PROJECT_MISMATCH",
                    "Container image does not belong to the target environment's project.");
        }
        if ("BLOCKED_CRITICAL_CVE".equalsIgnoreCase(image.getScanStatus())) {
            throw new CloudOpsException(HttpStatus.UNPROCESSABLE_ENTITY, "IMAGE_SECURITY_GATE_FAILED",
                    "Cannot deploy image with unresolved CRITICAL vulnerabilities.");
        }

        User user = userRepository.findById(principal.getUserId())
                .orElseThrow(() -> new ResourceNotFoundException("User", principal.getUserId()));

        return dispatchDeployment(env, image, user, null, "/internal/v1/jobs/deploy", "DEPLOYMENT_TRIGGER", ipAddress);
    }

    @Transactional
    public DeploymentResponse rollbackDeployment(UUID deploymentId, UserPrincipal principal, String ipAddress) {
        Deployment targetDep = deploymentRepository.findById(deploymentId)
                .orElseThrow(() -> new ResourceNotFoundException("Deployment", deploymentId));
        DeploymentEnvironment env = projectService.requireAccessibleEnvironment(targetDep.getEnvironment().getId(), principal);
        User user = userRepository.findById(principal.getUserId())
                .orElseThrow(() -> new ResourceNotFoundException("User", principal.getUserId()));

        if (!targetDep.getContainerImage().isRetained()) {
            throw new CloudOpsException(HttpStatus.UNPROCESSABLE_ENTITY, "ROLLBACK_IMAGE_UNAVAILABLE",
                    "Target container image is no longer retained for rollback.");
        }

        return dispatchDeployment(env, targetDep.getContainerImage(), user, targetDep,
                "/internal/v1/jobs/rollback", "DEPLOYMENT_ROLLBACK", ipAddress);
    }

    private DeploymentResponse dispatchDeployment(DeploymentEnvironment env, ContainerImage image,
                                                  User actor, Deployment rollbackFrom,
                                                  String workerPath, String auditAction, String ipAddress) {
        int nextRevision = deploymentRepository.findMaxRevisionByEnvironmentId(env.getId()) + 1;

        Deployment dep = new Deployment();
        dep.setProject(env.getProject());
        dep.setEnvironment(env);
        dep.setContainerImage(image);
        dep.setDeployedBy(actor);
        dep.setRollbackFrom(rollbackFrom);
        dep.setRevisionNumber(nextRevision);
        dep.setTargetType(env.getTargetType());
        dep.setStatus("IN_PROGRESS");
        dep.setStartedAt(Instant.now());
        Deployment saved = deploymentRepository.save(dep);

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("deploymentId", saved.getId().toString());
        payload.put("projectId", env.getProject().getId().toString());
        payload.put("projectSlug", env.getProject().getSlug());
        payload.put("environmentName", env.getName());
        payload.put("targetType", env.getTargetType());
        payload.put("namespaceOrCluster", env.getNamespaceOrCluster());
        payload.put("desiredReplicas", env.getDesiredReplicas());
        payload.put("cpuMillicores", env.getCpuMillicores());
        payload.put("memoryMb", env.getMemoryMb());
        payload.put("containerPort", env.getContainerPort());
        payload.put("envVars", env.getEnvConfigNonSecret());
        payload.put("imageUri", image.getRegistryUri() + ":" + image.getImageTag());
        payload.put("revisionNumber", nextRevision);
        payload.put("awsRegion", properties.aws().region());

        try {
            workerClient.postSigned(workerPath, payload);
            auditService.record(actor.getId(), actor.getUsername(), auditAction, "DEPLOYMENT",
                    saved.getId().toString(), "SUCCESS", ipAddress,
                    Map.of("environment", env.getName(), "revision", nextRevision, "target", env.getTargetType()));
        } catch (CloudIntegrationException ex) {
            String safeErr = LogSanitizer.scrub(ex.getMessage());
            saved.setStatus(rollbackFrom != null ? "ROLLBACK_FAILED" : "FAILED");
            saved.setFailureReason(safeErr);
            saved.setCompletedAt(Instant.now());
            saved.setDurationSeconds((int) Duration.between(saved.getStartedAt(), saved.getCompletedAt()).getSeconds());
            deploymentRepository.save(saved);
            auditService.record(actor.getId(), actor.getUsername(), auditAction, "DEPLOYMENT",
                    saved.getId().toString(), "FAILURE", ipAddress, Map.of("error", safeErr));
            notificationService.notifyUser(actor.getId(), "ERROR",
                    "Deployment rev #" + nextRevision + " failed", safeErr, "/deployments");
        }

        return toResponse(saved);
    }

    @Transactional
    public Map<String, Object> scaleEnvironment(UUID envId, ScaleEnvironmentRequest req,
                                                UserPrincipal principal, String ipAddress) {
        DeploymentEnvironment env = projectService.requireAccessibleEnvironment(envId, principal);
        env.setDesiredReplicas(req.desiredReplicas());
        Map<String, Object> payload = Map.of(
                "projectSlug", env.getProject().getSlug(),
                "environmentName", env.getName(),
                "targetType", env.getTargetType(),
                "namespaceOrCluster", env.getNamespaceOrCluster(),
                "desiredReplicas", req.desiredReplicas(),
                "awsRegion", properties.aws().region()
        );
        Map<String, Object> result = workerClient.postSigned("/internal/v1/jobs/scale", payload);
        auditService.record(principal.getUserId(), principal.getUsername(), "ENVIRONMENT_SCALE",
                "PROJECT", env.getProject().getId().toString(), "SUCCESS", ipAddress,
                Map.of("environment", env.getName(), "replicas", req.desiredReplicas()));
        return result;
    }

    @Transactional(readOnly = true)
    public List<DeploymentResponse> listRecent(UserPrincipal principal) {
        List<Deployment> list = principal.isAdmin()
                ? deploymentRepository.findTop50ByOrderByStartedAtDesc()
                : deploymentRepository.findTop50ByProjectOwnerIdOrderByStartedAtDesc(principal.getUserId());
        return list.stream().map(this::toResponse).toList();
    }

    @Transactional(readOnly = true)
    public List<DeploymentResponse> listByEnvironment(UUID envId, UserPrincipal principal) {
        projectService.requireAccessibleEnvironment(envId, principal);
        return deploymentRepository.findAllByEnvironmentIdOrderByRevisionNumberDesc(envId)
                .stream().map(this::toResponse).toList();
    }

    @Transactional(readOnly = true)
    public DeploymentResponse getDeployment(UUID deploymentId, UserPrincipal principal) {
        Deployment d = deploymentRepository.findById(deploymentId)
                .orElseThrow(() -> new ResourceNotFoundException("Deployment", deploymentId));
        authorizationService.requireAccessibleProject(d.getProject().getId(), principal);
        return toResponse(d);
    }

    @Transactional
    public DeploymentResponse handleWorkerStatusUpdate(UUID deploymentId, InternalDeploymentStatusUpdate update) {
        Deployment dep = deploymentRepository.findById(deploymentId)
                .orElseThrow(() -> new ResourceNotFoundException("Deployment", deploymentId));

        String nextStatus = update.status().toUpperCase(Locale.ROOT);
        dep.setStatus(nextStatus);
        if (update.externalResourceId() != null) {
            dep.setExternalResourceId(update.externalResourceId());
        }
        if (update.serviceEndpoint() != null) {
            dep.setServiceEndpoint(update.serviceEndpoint());
        }
        if (update.failureReason() != null) {
            dep.setFailureReason(LogSanitizer.scrub(update.failureReason()));
        }
        if (Set.of("HEALTHY", "FAILED", "ROLLED_BACK", "ROLLBACK_FAILED").contains(nextStatus)) {
            Instant done = Instant.now();
            dep.setCompletedAt(done);
            dep.setDurationSeconds((int) Math.max(0, Duration.between(dep.getStartedAt(), done).getSeconds()));
        }

        Deployment saved = deploymentRepository.save(dep);
        if (dep.getDeployedBy() != null && ("HEALTHY".equals(nextStatus) || "FAILED".equals(nextStatus) || "ROLLBACK_FAILED".equals(nextStatus))) {
            String sev = "HEALTHY".equals(nextStatus) ? "SUCCESS" : "ERROR";
            String msg = "HEALTHY".equals(nextStatus)
                    ? "Deployment rev #" + dep.getRevisionNumber() + " is healthy on " + dep.getTargetType()
                    : "Deployment rev #" + dep.getRevisionNumber() + " status: " + nextStatus + " - " + saved.getFailureReason();
            notificationService.notifyUser(dep.getDeployedBy().getId(), sev,
                    "Deployment rev #" + dep.getRevisionNumber() + " " + nextStatus, msg, "/deployments");
        }
        return toResponse(saved);
    }

    public DeploymentResponse toResponse(Deployment d) {
        return new DeploymentResponse(
                d.getId(),
                d.getProject().getId(),
                d.getProject().getName(),
                d.getEnvironment().getId(),
                d.getEnvironment().getName(),
                d.getContainerImage().getId(),
                d.getContainerImage().getImageTag(),
                d.getRollbackFrom() != null ? d.getRollbackFrom().getId() : null,
                d.getRevisionNumber(),
                d.getTargetType(),
                d.getStatus(),
                d.getExternalResourceId(),
                d.getServiceEndpoint(),
                d.getFailureReason(),
                d.getDurationSeconds(),
                d.getStartedAt(),
                d.getCompletedAt()
        );
    }
}
