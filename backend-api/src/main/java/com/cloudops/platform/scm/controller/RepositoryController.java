package com.cloudops.platform.scm.controller;

import com.cloudops.platform.auth.security.UserPrincipal;
import com.cloudops.platform.common.api.ApiResponse;
import com.cloudops.platform.scm.dto.ScmDtos.*;
import com.cloudops.platform.scm.service.GitHubIntegrationService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/projects/{projectId}/repository")
public class RepositoryController {

    private final GitHubIntegrationService gitHubService;

    public RepositoryController(GitHubIntegrationService gitHubService) {
        this.gitHubService = gitHubService;
    }

    @GetMapping
    public ApiResponse<RepositoryResponse> get(@AuthenticationPrincipal UserPrincipal principal,
                                               @PathVariable UUID projectId) {
        return ApiResponse.ok(gitHubService.getRepository(projectId, principal));
    }

    @PutMapping
    public ApiResponse<RepositoryResponse> connectOrUpdate(@AuthenticationPrincipal UserPrincipal principal,
                                                           @PathVariable UUID projectId,
                                                           @Valid @RequestBody ConnectRepositoryRequest request,
                                                           HttpServletRequest httpRequest) {
        return ApiResponse.ok(gitHubService.connectOrUpdateRepository(
                projectId, request, principal, httpRequest.getRemoteAddr()
        ));
    }

    @PostMapping("/sync")
    public ApiResponse<GitHubSyncResponse> sync(@AuthenticationPrincipal UserPrincipal principal,
                                                @PathVariable UUID projectId,
                                                HttpServletRequest httpRequest) {
        return ApiResponse.ok(gitHubService.syncFromGitHub(projectId, principal, httpRequest.getRemoteAddr()));
    }
}
