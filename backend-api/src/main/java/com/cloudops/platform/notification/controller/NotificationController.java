package com.cloudops.platform.notification.controller;

import com.cloudops.platform.auth.security.UserPrincipal;
import com.cloudops.platform.common.api.ApiResponse;
import com.cloudops.platform.notification.service.NotificationService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/notifications")
public class NotificationController {

    private final NotificationService notificationService;

    public NotificationController(NotificationService notificationService) {
        this.notificationService = notificationService;
    }

    @GetMapping
    public ApiResponse<NotificationService.NotificationListResponse> list(@AuthenticationPrincipal UserPrincipal principal) {
        return ApiResponse.ok(notificationService.listForUser(principal.getUserId()));
    }

    @PatchMapping("/{id}/read")
    public ApiResponse<NotificationService.NotificationDto> markRead(@AuthenticationPrincipal UserPrincipal principal,
                                                                     @PathVariable UUID id) {
        return ApiResponse.ok(notificationService.markAsRead(principal.getUserId(), id));
    }

    @PostMapping("/read-all")
    public ApiResponse<Void> markAllRead(@AuthenticationPrincipal UserPrincipal principal) {
        notificationService.markAllAsRead(principal.getUserId());
        return ApiResponse.ok(null);
    }
}
