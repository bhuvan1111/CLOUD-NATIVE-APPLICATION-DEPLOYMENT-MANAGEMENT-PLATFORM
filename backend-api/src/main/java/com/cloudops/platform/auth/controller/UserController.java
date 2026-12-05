package com.cloudops.platform.auth.controller;

import com.cloudops.platform.auth.dto.AuthDtos.UpdateProfileRequest;
import com.cloudops.platform.auth.dto.AuthDtos.UserProfileResponse;
import com.cloudops.platform.auth.security.UserPrincipal;
import com.cloudops.platform.auth.service.AuthService;
import com.cloudops.platform.common.api.ApiResponse;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/users")
public class UserController {

    private final AuthService authService;

    public UserController(AuthService authService) {
        this.authService = authService;
    }

    @GetMapping("/me")
    public ApiResponse<UserProfileResponse> me(@AuthenticationPrincipal UserPrincipal principal) {
        return ApiResponse.ok(authService.getProfile(principal.getUserId()));
    }

    @PatchMapping("/me")
    public ApiResponse<UserProfileResponse> updateMe(@AuthenticationPrincipal UserPrincipal principal,
                                                     @Valid @RequestBody UpdateProfileRequest request) {
        return ApiResponse.ok(authService.updateProfile(principal.getUserId(), request));
    }
}
