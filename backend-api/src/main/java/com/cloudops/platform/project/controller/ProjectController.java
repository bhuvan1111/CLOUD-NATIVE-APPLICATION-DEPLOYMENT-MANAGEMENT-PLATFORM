package com.cloudops.platform.project.controller;

import com.cloudops.platform.audit.entity.AuditEvent;
import com.cloudops.platform.auth.security.UserPrincipal;
import com.cloudops.platform.common.api.ApiResponse;
import com.cloudops.platform.project.dto.ProjectDtos.*;
import com.cloudops.platform.project.service.ProjectService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/projects")
public class ProjectController {

    private final ProjectService projectService;

    public ProjectController(ProjectService projectService) {
        this.projectService = projectService;
    }

    @GetMapping
    public ApiResponse<List<ProjectResponse>> list(@AuthenticationPrincipal UserPrincipal principal) {
        return ApiResponse.ok(projectService.listProjects(principal));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<ProjectResponse> create(@AuthenticationPrincipal UserPrincipal principal,
                                                 @Valid @RequestBody CreateProjectRequest request,
                                                 HttpServletRequest httpRequest) {
        return ApiResponse.ok(projectService.createProject(request, principal, httpRequest.getRemoteAddr()));
    }

    @GetMapping("/{projectId}")
    public ApiResponse<ProjectResponse> get(@AuthenticationPrincipal UserPrincipal principal,
                                            @PathVariable UUID projectId) {
        return ApiResponse.ok(projectService.getProject(projectId, principal));
    }

    @PutMapping("/{projectId}")
    public ApiResponse<ProjectResponse> update(@AuthenticationPrincipal UserPrincipal principal,
                                               @PathVariable UUID projectId,
                                               @Valid @RequestBody UpdateProjectRequest request,
                                               HttpServletRequest httpRequest) {
        return ApiResponse.ok(projectService.updateProject(projectId, request, principal, httpRequest.getRemoteAddr()));
    }

    @DeleteMapping("/{projectId}")
    public ApiResponse<Void> delete(@AuthenticationPrincipal UserPrincipal principal,
                                    @PathVariable UUID projectId,
                                    HttpServletRequest httpRequest) {
        projectService.deleteProject(projectId, principal, httpRequest.getRemoteAddr());
        return ApiResponse.ok(null);
    }

    @GetMapping("/{projectId}/history")
    public ApiResponse<List<AuditEvent>> history(@AuthenticationPrincipal UserPrincipal principal,
                                                 @PathVariable UUID projectId) {
        return ApiResponse.ok(projectService.getProjectHistory(projectId, principal));
    }

    @GetMapping("/{projectId}/environments")
    public ApiResponse<List<EnvironmentResponse>> listEnvironments(@AuthenticationPrincipal UserPrincipal principal,
                                                                   @PathVariable UUID projectId) {
        return ApiResponse.ok(projectService.listEnvironments(projectId, principal));
    }

    @PostMapping("/{projectId}/environments")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<EnvironmentResponse> createEnvironment(@AuthenticationPrincipal UserPrincipal principal,
                                                              @PathVariable UUID projectId,
                                                              @Valid @RequestBody CreateEnvironmentRequest request,
                                                              HttpServletRequest httpRequest) {
        return ApiResponse.ok(projectService.createEnvironment(projectId, request, principal, httpRequest.getRemoteAddr()));
    }
}
