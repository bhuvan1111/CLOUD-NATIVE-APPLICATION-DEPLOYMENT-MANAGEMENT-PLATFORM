package com.cloudops.platform.auth.controller;

import com.cloudops.platform.audit.entity.AuditEvent;
import com.cloudops.platform.audit.service.AuditService;
import com.cloudops.platform.auth.dto.AuthDtos.*;
import com.cloudops.platform.auth.repository.RefreshTokenRepository;
import com.cloudops.platform.auth.security.UserPrincipal;
import com.cloudops.platform.auth.service.AuthService;
import com.cloudops.platform.common.api.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/admin")
@PreAuthorize("hasRole('ADMIN')")
public class AdminController {

    private final AuthService authService;
    private final AuditService auditService;
    private final RefreshTokenRepository refreshTokenRepository;

    public AdminController(AuthService authService,
                           AuditService auditService,
                           RefreshTokenRepository refreshTokenRepository) {
        this.authService = authService;
        this.auditService = auditService;
        this.refreshTokenRepository = refreshTokenRepository;
    }

    @GetMapping("/users")
    public ApiResponse<List<UserProfileResponse>> listUsers() {
        return ApiResponse.ok(authService.listAllUsers());
    }

    @PatchMapping("/users/{userId}/roles")
    public ApiResponse<UserProfileResponse> updateRoles(@AuthenticationPrincipal UserPrincipal principal,
                                                        @PathVariable UUID userId,
                                                        @Valid @RequestBody UpdateUserRolesRequest request,
                                                        HttpServletRequest httpRequest) {
        return ApiResponse.ok(authService.updateUserRoles(
                principal.getUserId(), principal.getUsername(), userId, request.roles(), httpRequest.getRemoteAddr()
        ));
    }

    @PatchMapping("/users/{userId}/status")
    public ApiResponse<UserProfileResponse> updateStatus(@AuthenticationPrincipal UserPrincipal principal,
                                                         @PathVariable UUID userId,
                                                         @RequestBody UpdateUserStatusRequest request,
                                                         HttpServletRequest httpRequest) {
        return ApiResponse.ok(authService.updateUserStatus(
                principal.getUserId(), principal.getUsername(), userId, request.active(), httpRequest.getRemoteAddr()
        ));
    }

    @GetMapping("/audit-events")
    public ApiResponse<Page<AuditEvent>> listAuditEvents(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        return ApiResponse.ok(auditService.listRecent(PageRequest.of(page, Math.min(size, 100))));
    }

    @PostMapping("/maintenance/cleanup")
    @Transactional
    public ApiResponse<Map<String, Object>> runMaintenanceCleanup(@AuthenticationPrincipal UserPrincipal principal,
                                                                  HttpServletRequest httpRequest) {
        int removedTokens = refreshTokenRepository.deleteExpiredOrRevoked(Instant.now());
        auditService.record(principal.getUserId(), principal.getUsername(), "ADMIN_MAINTENANCE_CLEANUP",
                "SYSTEM", "refresh_tokens", "SUCCESS", httpRequest.getRemoteAddr(),
                Map.of("removedTokens", removedTokens));
        return ApiResponse.ok(Map.of(
                "removedExpiredOrRevokedTokens", removedTokens,
                "executedAt", Instant.now().toString()
        ));
    }
}
