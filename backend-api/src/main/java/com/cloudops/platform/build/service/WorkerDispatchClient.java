package com.cloudops.platform.build.service;

import com.cloudops.platform.common.exception.CloudIntegrationException;
import com.cloudops.platform.common.security.HmacSignatureService;
import com.cloudops.platform.config.CloudOpsProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.time.Instant;
import java.util.Map;

@Component
public class WorkerDispatchClient {

    private final RestClient workerRestClient;
    private final HmacSignatureService hmacSignatureService;
    private final CloudOpsProperties properties;
    private final ObjectMapper objectMapper;

    public WorkerDispatchClient(@Qualifier("workerRestClient") RestClient workerRestClient,
                                HmacSignatureService hmacSignatureService,
                                CloudOpsProperties properties,
                                ObjectMapper objectMapper) {
        this.workerRestClient = workerRestClient;
        this.hmacSignatureService = hmacSignatureService;
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    public Map<String, Object> postSigned(String path, Object payload) {
        try {
            String json = objectMapper.writeValueAsString(payload);
            long timestamp = Instant.now().getEpochSecond();
            String signature = hmacSignatureService.signInternalPayload(
                    properties.security().workerHmacSecret(), timestamp, json);

            @SuppressWarnings("unchecked")
            Map<String, Object> response = workerRestClient.post()
                    .uri(path)
                    .contentType(MediaType.APPLICATION_JSON)
                    .header("X-CloudOps-Timestamp", String.valueOf(timestamp))
                    .header("X-CloudOps-Signature", signature)
                    .body(json)
                    .retrieve()
                    .body(Map.class);
            return response == null ? Map.of() : response;
        } catch (Exception ex) {
            throw new CloudIntegrationException(HttpStatus.BAD_GATEWAY, "WORKER_UNAVAILABLE",
                    "Automation worker request failed (" + path + "): " + ex.getMessage(), ex);
        }
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> getSigned(String path) {
        try {
            long timestamp = Instant.now().getEpochSecond();
            String signature = hmacSignatureService.signInternalPayload(
                    properties.security().workerHmacSecret(), timestamp, "");
            Map<String, Object> response = workerRestClient.get()
                    .uri(path)
                    .header("X-CloudOps-Timestamp", String.valueOf(timestamp))
                    .header("X-CloudOps-Signature", signature)
                    .retrieve()
                    .body(Map.class);
            return response == null ? Map.of() : response;
        } catch (Exception ex) {
            throw new CloudIntegrationException(HttpStatus.BAD_GATEWAY, "WORKER_UNAVAILABLE",
                    "Automation worker query failed (" + path + "): " + ex.getMessage(), ex);
        }
    }
}
