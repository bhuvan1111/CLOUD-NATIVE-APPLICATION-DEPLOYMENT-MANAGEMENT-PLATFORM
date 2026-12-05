package com.cloudops.platform.project.service;

import com.cloudops.platform.auth.security.UserPrincipal;
import com.cloudops.platform.common.exception.ResourceNotFoundException;
import com.cloudops.platform.project.entity.Project;
import com.cloudops.platform.project.repository.ProjectRepository;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
public class ProjectAuthorizationService {

    private final ProjectRepository projectRepository;

    public ProjectAuthorizationService(ProjectRepository projectRepository) {
        this.projectRepository = projectRepository;
    }

    @Transactional(readOnly = true)
    public Project requireAccessibleProject(UUID projectId, UserPrincipal principal) {
        Project project = projectRepository.findById(projectId)
                .orElseThrow(() -> new ResourceNotFoundException("Project", projectId));
        if (!principal.isAdmin() && !project.getOwner().getId().equals(principal.getUserId())) {
            throw new AccessDeniedException("You do not own project " + project.getSlug());
        }
        return project;
    }
}
