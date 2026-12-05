package com.cloudops.platform.project.service;

import com.cloudops.platform.audit.entity.AuditEvent;
import com.cloudops.platform.audit.service.AuditService;
import com.cloudops.platform.auth.entity.User;
import com.cloudops.platform.auth.repository.UserRepository;
import com.cloudops.platform.auth.security.UserPrincipal;
import com.cloudops.platform.common.exception.ConflictException;
import com.cloudops.platform.common.exception.ResourceNotFoundException;
import com.cloudops.platform.project.dto.ProjectDtos.*;
import com.cloudops.platform.project.entity.DeploymentEnvironment;
import com.cloudops.platform.project.entity.Project;
import com.cloudops.platform.project.repository.DeploymentEnvironmentRepository;
import com.cloudops.platform.project.repository.ProjectRepository;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@Service
public class ProjectService {

    private final ProjectRepository projectRepository;
    private final DeploymentEnvironmentRepository environmentRepository;
    private final UserRepository userRepository;
    private final ProjectAuthorizationService authorizationService;
    private final AuditService auditService;

    public ProjectService(ProjectRepository projectRepository,
                          DeploymentEnvironmentRepository environmentRepository,
                          UserRepository userRepository,
                          ProjectAuthorizationService authorizationService,
                          AuditService auditService) {
        this.projectRepository = projectRepository;
        this.environmentRepository = environmentRepository;
        this.userRepository = userRepository;
        this.authorizationService = authorizationService;
        this.auditService = auditService;
    }

    @Transactional(readOnly = true)
    public List<ProjectResponse> listProjects(UserPrincipal principal) {
        List<Project> projects = principal.isAdmin()
                ? projectRepository.findAllByOrderByCreatedAtDesc()
                : projectRepository.findAllByOwnerIdOrderByCreatedAtDesc(principal.getUserId());
        return projects.stream().map(this::toProjectResponse).toList();
    }

    @Transactional(readOnly = true)
    public ProjectResponse getProject(UUID projectId, UserPrincipal principal) {
        Project project = authorizationService.requireAccessibleProject(projectId, principal);
        return toProjectResponse(project);
    }

    @Transactional
    public ProjectResponse createProject(CreateProjectRequest req, UserPrincipal principal, String ipAddress) {
        User owner = userRepository.findById(principal.getUserId())
                .orElseThrow(() -> new ResourceNotFoundException("User", principal.getUserId()));

        String baseSlug = slugify(req.name());
        String slug = baseSlug;
        int suffix = 1;
        while (projectRepository.existsBySlug(slug)) {
            slug = baseSlug + "-" + (++suffix);
        }

        Project project = new Project();
        project.setName(req.name().trim());
        project.setSlug(slug);
        project.setDescription(req.description() != null ? req.description().trim() : null);
        project.setOwner(owner);
        project.setRuntimeType(req.runtimeType());
        project.setStatus("ACTIVE");

        Project saved = projectRepository.save(project);
        auditService.record(principal.getUserId(), principal.getUsername(), "PROJECT_CREATE",
                "PROJECT", saved.getId().toString(), "SUCCESS", ipAddress, Map.of("slug", saved.getSlug()));
        return toProjectResponse(saved);
    }

    @Transactional
    public ProjectResponse updateProject(UUID projectId, UpdateProjectRequest req, UserPrincipal principal, String ipAddress) {
        Project project = authorizationService.requireAccessibleProject(projectId, principal);
        project.setName(req.name().trim());
        project.setDescription(req.description() != null ? req.description().trim() : null);
        if (req.runtimeType() != null) {
            project.setRuntimeType(req.runtimeType());
        }
        if (req.status() != null) {
            project.setStatus(req.status());
        }
        Project saved = projectRepository.save(project);
        auditService.record(principal.getUserId(), principal.getUsername(), "PROJECT_UPDATE",
                "PROJECT", saved.getId().toString(), "SUCCESS", ipAddress, Map.of("name", saved.getName()));
        return toProjectResponse(saved);
    }

    @Transactional
    public void deleteProject(UUID projectId, UserPrincipal principal, String ipAddress) {
        Project project = authorizationService.requireAccessibleProject(projectId, principal);
        projectRepository.delete(project);
        auditService.record(principal.getUserId(), principal.getUsername(), "PROJECT_DELETE",
                "PROJECT", projectId.toString(), "SUCCESS", ipAddress, Map.of("slug", project.getSlug()));
    }

    @Transactional(readOnly = true)
    public List<AuditEvent> getProjectHistory(UUID projectId, UserPrincipal principal) {
        authorizationService.requireAccessibleProject(projectId, principal);
        return auditService.listForResource("PROJECT", projectId.toString());
    }

    @Transactional(readOnly = true)
    public List<EnvironmentResponse> listEnvironments(UUID projectId, UserPrincipal principal) {
        authorizationService.requireAccessibleProject(projectId, principal);
        return environmentRepository.findAllByProjectIdOrderByNameAsc(projectId)
                .stream().map(this::toEnvResponse).toList();
    }

    @Transactional
    public EnvironmentResponse createEnvironment(UUID projectId, CreateEnvironmentRequest req,
                                                 UserPrincipal principal, String ipAddress) {
        Project project = authorizationService.requireAccessibleProject(projectId, principal);
        if (environmentRepository.existsByProjectIdAndNameIgnoreCase(projectId, req.name())) {
            throw new ConflictException("Environment " + req.name().toUpperCase(Locale.ROOT) + " already exists for this project.");
        }

        DeploymentEnvironment env = new DeploymentEnvironment();
        env.setProject(project);
        env.setName(req.name().toUpperCase(Locale.ROOT));
        env.setTargetType(req.targetType());
        env.setNamespaceOrCluster(req.namespaceOrCluster().trim());
        env.setDesiredReplicas(req.desiredReplicas());
        env.setCpuMillicores(req.cpuMillicores());
        env.setMemoryMb(req.memoryMb());
        env.setContainerPort(req.containerPort());
        env.setEnvConfigNonSecret(req.envConfigNonSecret());
        env.setAutoDeployOnPush(req.autoDeployOnPush());

        DeploymentEnvironment saved = environmentRepository.save(env);
        auditService.record(principal.getUserId(), principal.getUsername(), "ENVIRONMENT_CREATE",
                "PROJECT", projectId.toString(), "SUCCESS", ipAddress,
                Map.of("environmentId", saved.getId().toString(), "name", saved.getName(), "target", saved.getTargetType()));
        return toEnvResponse(saved);
    }

    @Transactional
    public EnvironmentResponse updateEnvironment(UUID envId, UpdateEnvironmentRequest req,
                                                 UserPrincipal principal, String ipAddress) {
        DeploymentEnvironment env = requireAccessibleEnvironment(envId, principal);
        env.setTargetType(req.targetType());
        env.setNamespaceOrCluster(req.namespaceOrCluster().trim());
        env.setDesiredReplicas(req.desiredReplicas());
        env.setCpuMillicores(req.cpuMillicores());
        env.setMemoryMb(req.memoryMb());
        env.setContainerPort(req.containerPort());
        env.setEnvConfigNonSecret(req.envConfigNonSecret());
        env.setAutoDeployOnPush(req.autoDeployOnPush());

        DeploymentEnvironment saved = environmentRepository.save(env);
        auditService.record(principal.getUserId(), principal.getUsername(), "ENVIRONMENT_UPDATE",
                "PROJECT", saved.getProject().getId().toString(), "SUCCESS", ipAddress,
                Map.of("environmentId", saved.getId().toString(), "name", saved.getName()));
        return toEnvResponse(saved);
    }

    @Transactional
    public void deleteEnvironment(UUID envId, UserPrincipal principal, String ipAddress) {
        DeploymentEnvironment env = requireAccessibleEnvironment(envId, principal);
        UUID projectId = env.getProject().getId();
        String envName = env.getName();
        environmentRepository.delete(env);
        auditService.record(principal.getUserId(), principal.getUsername(), "ENVIRONMENT_DELETE",
                "PROJECT", projectId.toString(), "SUCCESS", ipAddress,
                Map.of("environmentId", envId.toString(), "name", envName));
    }

    @Transactional(readOnly = true)
    public DeploymentEnvironment requireAccessibleEnvironment(UUID envId, UserPrincipal principal) {
        DeploymentEnvironment env = environmentRepository.findById(envId)
                .orElseThrow(() -> new ResourceNotFoundException("DeploymentEnvironment", envId));
        if (!principal.isAdmin() && !env.getProject().getOwner().getId().equals(principal.getUserId())) {
            throw new AccessDeniedException("You do not have access to this deployment environment.");
        }
        return env;
    }

    public ProjectResponse toProjectResponse(Project p) {
        return new ProjectResponse(
                p.getId(), p.getName(), p.getSlug(), p.getDescription(),
                p.getOwner().getId(), p.getOwner().getUsername(),
                p.getRuntimeType(), p.getStatus(), p.getCreatedAt(), p.getUpdatedAt()
        );
    }

    public EnvironmentResponse toEnvResponse(DeploymentEnvironment e) {
        return new EnvironmentResponse(
                e.getId(), e.getProject().getId(), e.getName(), e.getTargetType(),
                e.getNamespaceOrCluster(), e.getDesiredReplicas(), e.getCpuMillicores(),
                e.getMemoryMb(), e.getContainerPort(), e.getEnvConfigNonSecret(),
                e.isAutoDeployOnPush(), e.getCreatedAt(), e.getUpdatedAt()
        );
    }

    private String slugify(String input) {
        String normalized = Normalizer.normalize(input, Normalizer.Form.NFD)
                .replaceAll("[^\\p{ASCII}]", "")
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("(^-|-$)", "");
        return normalized.isEmpty() ? "project" : normalized;
    }
}
