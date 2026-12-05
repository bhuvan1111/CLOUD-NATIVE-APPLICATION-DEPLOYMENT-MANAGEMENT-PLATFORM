package com.cloudops.platform.project.controller;

import com.cloudops.platform.auth.security.UserPrincipal;
import com.cloudops.platform.common.api.ApiResponse;
import com.cloudops.platform.project.dto.ProjectDtos.EnvironmentResponse;
import com.cloudops.platform.project.dto.ProjectDtos.UpdateEnvironmentRequest;
import com.cloudops.platform.project.service.ProjectService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/environments")
public class EnvironmentController {

    private final ProjectService projectService;

    public EnvironmentController(ProjectService projectService) {
        this.projectService = projectService;
    }

    @PutMapping("/{envId}")
    public ApiResponse<EnvironmentResponse> update(@AuthenticationPrincipal UserPrincipal principal,
                                                   @PathVariable UUID envId,
                                                   @Valid @RequestBody UpdateEnvironmentRequest request,
                                                   HttpServletRequest httpRequest) {
        return ApiResponse.ok(projectService.updateEnvironment(envId, request, principal, httpRequest.getRemoteAddr()));
    }

    @DeleteMapping("/{envId}")
    public ApiResponse<Void> delete(@AuthenticationPrincipal UserPrincipal principal,
                                    @PathVariable UUID envId,
                                    HttpServletRequest httpRequest) {
        projectService.deleteEnvironment(envId, principal, httpRequest.getRemoteAddr());
        return ApiResponse.ok(null);
    }
}
