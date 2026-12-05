package com.cloudops.platform.scm.controller;

import com.cloudops.platform.common.api.ApiResponse;
import com.cloudops.platform.scm.service.GitHubIntegrationService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/webhooks")
public class GitHubWebhookController {

    private final GitHubIntegrationService gitHubService;

    public GitHubWebhookController(GitHubIntegrationService gitHubService) {
        this.gitHubService = gitHubService;
    }

    @PostMapping("/github")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public ApiResponse<Map<String, Object>> receiveGitHubWebhook(
            @RequestHeader(value = "X-GitHub-Event", required = false) String eventType,
            @RequestHeader(value = "X-Hub-Signature-256", required = false) String signature,
            @RequestBody byte[] rawBody,
            HttpServletRequest request) {
        return ApiResponse.ok(gitHubService.processWebhook(eventType, signature, rawBody, request.getRemoteAddr()));
    }
}
