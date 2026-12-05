package com.cloudops.platform.build.controller;

import com.cloudops.platform.auth.security.UserPrincipal;
import com.cloudops.platform.build.dto.BuildDtos.*;
import com.cloudops.platform.build.service.BuildService;
import com.cloudops.platform.common.api.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
public class BuildController {

    private final BuildService buildService;

    public BuildController(BuildService buildService) {
        this.buildService = buildService;
    }

    @GetMapping("/builds")
    public ApiResponse<List<BuildJobResponse>> listRecent(@AuthenticationPrincipal UserPrincipal principal) {
        return ApiResponse.ok(buildService.listRecentBuilds(principal));
    }

    @PostMapping("/projects/{projectId}/builds")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public ApiResponse<BuildJobResponse> triggerBuild(@AuthenticationPrincipal UserPrincipal principal,
                                                      @PathVariable UUID projectId,
                                                      @Valid @RequestBody(required = false) TriggerBuildRequest request,
                                                      HttpServletRequest httpRequest) {
        TriggerBuildRequest effective = request != null ? request : new TriggerBuildRequest(null, null, null);
        return ApiResponse.ok(buildService.triggerManualBuild(projectId, effective, principal, httpRequest.getRemoteAddr()));
    }

    @GetMapping("/projects/{projectId}/builds")
    public ApiResponse<List<BuildJobResponse>> listProjectBuilds(@AuthenticationPrincipal UserPrincipal principal,
                                                                 @PathVariable UUID projectId) {
        return ApiResponse.ok(buildService.listProjectBuilds(projectId, principal));
    }

    @GetMapping("/builds/{buildId}")
    public ApiResponse<BuildJobResponse> getBuild(@AuthenticationPrincipal UserPrincipal principal,
                                                  @PathVariable UUID buildId) {
        return ApiResponse.ok(buildService.getBuild(buildId, principal));
    }

    @GetMapping("/builds/{buildId}/logs")
    public ApiResponse<List<BuildLogEntryDto>> getBuildLogs(@AuthenticationPrincipal UserPrincipal principal,
                                                            @PathVariable UUID buildId) {
        return ApiResponse.ok(buildService.getBuildLogs(buildId, principal));
    }

    @GetMapping("/projects/{projectId}/images")
    public ApiResponse<List<ContainerImageResponse>> listImages(@AuthenticationPrincipal UserPrincipal principal,
                                                                @PathVariable UUID projectId) {
        return ApiResponse.ok(buildService.listProjectImages(projectId, principal));
    }

    @DeleteMapping("/images/{imageId}")
    public ApiResponse<Void> deleteImage(@AuthenticationPrincipal UserPrincipal principal,
                                         @PathVariable UUID imageId,
                                         HttpServletRequest httpRequest) {
        buildService.deleteImage(imageId, principal, httpRequest.getRemoteAddr());
        return ApiResponse.ok(null);
    }
}
