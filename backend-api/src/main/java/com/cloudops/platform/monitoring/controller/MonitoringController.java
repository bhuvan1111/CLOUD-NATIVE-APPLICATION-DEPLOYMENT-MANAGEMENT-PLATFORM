package com.cloudops.platform.monitoring.controller;

import com.cloudops.platform.auth.security.UserPrincipal;
import com.cloudops.platform.common.api.ApiResponse;
import com.cloudops.platform.monitoring.service.MonitoringService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/monitoring")
public class MonitoringController {

    private final MonitoringService monitoringService;

    public MonitoringController(MonitoringService monitoringService) {
        this.monitoringService = monitoringService;
    }

    @GetMapping("/summary")
    public ApiResponse<Map<String, Object>> summary(@AuthenticationPrincipal UserPrincipal principal) {
        return ApiResponse.ok(monitoringService.getPlatformSummary(principal));
    }

    @GetMapping("/environments/{envId}/metrics")
    public ApiResponse<Map<String, Object>> metrics(@AuthenticationPrincipal UserPrincipal principal,
                                                    @PathVariable UUID envId) {
        return ApiResponse.ok(monitoringService.getEnvironmentMetrics(envId, principal));
    }

    @GetMapping("/environments/{envId}/logs")
    public ApiResponse<Map<String, Object>> logs(@AuthenticationPrincipal UserPrincipal principal,
                                                 @PathVariable UUID envId,
                                                 @RequestParam(defaultValue = "100") int limit) {
        return ApiResponse.ok(monitoringService.getEnvironmentLogs(envId, limit, principal));
    }
}
