package com.cloudops.platform.build.controller;

import com.cloudops.platform.build.dto.BuildDtos.*;
import com.cloudops.platform.build.service.BuildService;
import com.cloudops.platform.common.api.ApiResponse;
import com.cloudops.platform.common.exception.CloudOpsException;
import com.cloudops.platform.common.security.HmacSignatureService;
import com.cloudops.platform.config.CloudOpsProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/internal/v1/builds")
public class InternalBuildCallbackController {

    private final BuildService buildService;
    private final HmacSignatureService hmacSignatureService;
    private final CloudOpsProperties properties;
    private final ObjectMapper objectMapper;

    public InternalBuildCallbackController(BuildService buildService,
                                           HmacSignatureService hmacSignatureService,
                                           CloudOpsProperties properties,
                                           ObjectMapper objectMapper) {
        this.buildService = buildService;
        this.hmacSignatureService = hmacSignatureService;
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    @PatchMapping("/{buildId}/status")
    public ApiResponse<BuildJobResponse> updateStatus(
            @PathVariable UUID buildId,
            @RequestHeader(value = "X-CloudOps-Timestamp", required = false) String timestamp,
            @RequestHeader(value = "X-CloudOps-Signature", required = false) String signature,
            @RequestBody String rawBody) throws Exception {
        verifySignature(timestamp, signature, rawBody);
        InternalBuildStatusUpdate update = objectMapper.readValue(rawBody, InternalBuildStatusUpdate.class);
        return ApiResponse.ok(buildService.handleWorkerStatusUpdate(buildId, update));
    }

    @PostMapping("/{buildId}/logs")
    public ApiResponse<Void> appendLogs(
            @PathVariable UUID buildId,
            @RequestHeader(value = "X-CloudOps-Timestamp", required = false) String timestamp,
            @RequestHeader(value = "X-CloudOps-Signature", required = false) String signature,
            @RequestBody String rawBody) throws Exception {
        verifySignature(timestamp, signature, rawBody);
        InternalLogBatchRequest batch = objectMapper.readValue(rawBody, InternalLogBatchRequest.class);
        buildService.handleWorkerLogBatch(buildId, batch);
        return ApiResponse.ok(null);
    }

    private void verifySignature(String timestamp, String signature, String rawBody) {
        if (!hmacSignatureService.verifyInternalRequest(
                properties.security().workerHmacSecret(), timestamp, signature, rawBody)) {
            throw new CloudOpsException(HttpStatus.UNAUTHORIZED, "INTERNAL_SIGNATURE_INVALID",
                    "Internal worker HMAC signature verification failed.");
        }
    }
}
