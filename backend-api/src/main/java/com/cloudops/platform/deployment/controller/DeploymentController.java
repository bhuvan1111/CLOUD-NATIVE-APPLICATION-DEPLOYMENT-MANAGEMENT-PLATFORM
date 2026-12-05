package com.cloudops.platform.deployment.controller;

import com.cloudops.platform.auth.security.UserPrincipal;
import com.cloudops.platform.common.api.ApiResponse;
import com.cloudops.platform.deployment.dto.DeploymentDtos.*;
import com.cloudops.platform.deployment.service.DeploymentService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
public class DeploymentController {

    private final DeploymentService deploymentService;

    public DeploymentController(DeploymentService deploymentService) {
        this.deploymentService = deploymentService;
    }

    @GetMapping("/deployments")
    public ApiResponse<List<DeploymentResponse>> listRecent(@AuthenticationPrincipal UserPrincipal principal) {
        return ApiResponse.ok(deploymentService.listRecent(principal));
    }

    @PostMapping("/environments/{envId}/deployments")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public ApiResponse<DeploymentResponse> deploy(@AuthenticationPrincipal UserPrincipal principal,
                                                  @PathVariable UUID envId,
                                                  @Valid @RequestBody TriggerDeploymentRequest request,
                                                  HttpServletRequest httpRequest) {
        return ApiResponse.ok(deploymentService.triggerDeployment(envId, request, principal, httpRequest.getRemoteAddr()));
    }

    @GetMapping("/environments/{envId}/deployments")
    public ApiResponse<List<DeploymentResponse>> listByEnvironment(@AuthenticationPrincipal UserPrincipal principal,
                                                                   @PathVariable UUID envId) {
        return ApiResponse.ok(deploymentService.listByEnvironment(envId, principal));
    }

    @GetMapping("/deployments/{deploymentId}")
    public ApiResponse<DeploymentResponse> get(@AuthenticationPrincipal UserPrincipal principal,
                                               @PathVariable UUID deploymentId) {
        return ApiResponse.ok(deploymentService.getDeployment(deploymentId, principal));
    }

    @PostMapping("/deployments/{deploymentId}/rollback")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public ApiResponse<DeploymentResponse> rollback(@AuthenticationPrincipal UserPrincipal principal,
                                                    @PathVariable UUID deploymentId,
                                                    HttpServletRequest httpRequest) {
        return ApiResponse.ok(deploymentService.rollbackDeployment(deploymentId, principal, httpRequest.getRemoteAddr()));
    }

    @PatchMapping("/environments/{envId}/scale")
    public ApiResponse<Map<String, Object>> scale(@AuthenticationPrincipal UserPrincipal principal,
                                                  @PathVariable UUID envId,
                                                  @Valid @RequestBody ScaleEnvironmentRequest request,
                                                  HttpServletRequest httpRequest) {
        return ApiResponse.ok(deploymentService.scaleEnvironment(envId, request, principal, httpRequest.getRemoteAddr()));
    }
}
