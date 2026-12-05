package com.cloudops.platform.deployment.controller;

import com.cloudops.platform.common.api.ApiResponse;
import com.cloudops.platform.common.exception.CloudOpsException;
import com.cloudops.platform.common.security.HmacSignatureService;
import com.cloudops.platform.config.CloudOpsProperties;
import com.cloudops.platform.deployment.dto.DeploymentDtos.DeploymentResponse;
import com.cloudops.platform.deployment.dto.DeploymentDtos.InternalDeploymentStatusUpdate;
import com.cloudops.platform.deployment.service.DeploymentService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/internal/v1/deployments")
public class InternalDeploymentCallbackController {

    private final DeploymentService deploymentService;
    private final HmacSignatureService hmacSignatureService;
    private final CloudOpsProperties properties;
    private final ObjectMapper objectMapper;

    public InternalDeploymentCallbackController(DeploymentService deploymentService,
                                                HmacSignatureService hmacSignatureService,
                                                CloudOpsProperties properties,
                                                ObjectMapper objectMapper) {
        this.deploymentService = deploymentService;
        this.hmacSignatureService = hmacSignatureService;
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    @PatchMapping("/{deploymentId}/status")
    public ApiResponse<DeploymentResponse> updateStatus(
            @PathVariable UUID deploymentId,
            @RequestHeader(value = "X-CloudOps-Timestamp", required = false) String timestamp,
            @RequestHeader(value = "X-CloudOps-Signature", required = false) String signature,
            @RequestBody String rawBody) throws Exception {
        if (!hmacSignatureService.verifyInternalRequest(
                properties.security().workerHmacSecret(), timestamp, signature, rawBody)) {
            throw new CloudOpsException(HttpStatus.UNAUTHORIZED, "INTERNAL_SIGNATURE_INVALID",
                    "Internal worker HMAC signature verification failed.");
        }
        InternalDeploymentStatusUpdate update = objectMapper.readValue(rawBody, InternalDeploymentStatusUpdate.class);
        return ApiResponse.ok(deploymentService.handleWorkerStatusUpdate(deploymentId, update));
    }
}
