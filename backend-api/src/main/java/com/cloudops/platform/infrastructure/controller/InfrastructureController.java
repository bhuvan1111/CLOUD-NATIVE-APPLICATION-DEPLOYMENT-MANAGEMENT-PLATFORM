package com.cloudops.platform.infrastructure.controller;

import com.cloudops.platform.auth.security.UserPrincipal;
import com.cloudops.platform.common.api.ApiResponse;
import com.cloudops.platform.infrastructure.service.InfrastructureService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/infrastructure")
public class InfrastructureController {

    private final InfrastructureService infrastructureService;

    public InfrastructureController(InfrastructureService infrastructureService) {
        this.infrastructureService = infrastructureService;
    }

    @GetMapping("/k8s/resources")
    public ApiResponse<Map<String, Object>> k8sResources(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(required = false) String namespace) {
        return ApiResponse.ok(infrastructureService.getKubernetesResources(namespace, principal));
    }

    @GetMapping("/k8s/pods/{podName}/logs")
    public ApiResponse<Map<String, Object>> k8sPodLogs(
            @PathVariable String podName,
            @RequestParam(required = false) String namespace,
            @RequestParam(defaultValue = "200") int tail) {
        return ApiResponse.ok(infrastructureService.getKubernetesPodLogs(namespace, podName, Math.min(tail, 1000)));
    }

    @GetMapping("/aws/overview")
    public ApiResponse<Map<String, Object>> awsOverview() {
        return ApiResponse.ok(infrastructureService.getAwsOverview());
    }
}
