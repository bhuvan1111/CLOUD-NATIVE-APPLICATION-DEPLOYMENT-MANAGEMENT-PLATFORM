package com.cloudops.platform.deployment;

import com.cloudops.platform.build.service.WorkerDispatchClient;
import com.cloudops.platform.common.security.HmacSignatureService;
import com.cloudops.platform.config.CloudOpsProperties;
import com.cloudops.platform.scm.repository.RepositoryJpaRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ProjectBuildDeploymentIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private RepositoryJpaRepository repositoryJpaRepository;

    @Autowired
    private HmacSignatureService hmacSignatureService;

    @Autowired
    private CloudOpsProperties properties;

    @MockitoBean
    private WorkerDispatchClient workerDispatchClient;

    private String registerUserAndGetToken(String prefix) throws Exception {
        String id = UUID.randomUUID().toString().substring(0, 8);
        MvcResult res = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "email": "%s-%s@cloudops.local",
                                  "username": "%s_%s",
                                  "password": "Password123!",
                                  "fullName": "User %s"
                                }
                                """.formatted(prefix, id, prefix, id, prefix)))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).at("/data/accessToken").asText();
    }

    @Test
    void fullProjectWebhookBuildDeployRollbackAndIdorProtection() throws Exception {
        when(workerDispatchClient.postSigned(anyString(), any())).thenReturn(Map.of("accepted", true));

        String ownerToken = registerUserAndGetToken("owner");
        String otherToken = registerUserAndGetToken("other");

        // 1. Create Project
        MvcResult projRes = mockMvc.perform(post("/api/v1/projects")
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Payment Gateway %s",
                                  "description": "Core microservice",
                                  "runtimeType": "JAVA_SPRING"
                                }
                                """.formatted(UUID.randomUUID().toString().substring(0, 6))))
                .andExpect(status().isCreated())
                .andReturn();
        String projectId = objectMapper.readTree(projRes.getResponse().getContentAsString()).at("/data/id").asText();

        // IDOR protection: other user cannot view project
        mockMvc.perform(get("/api/v1/projects/" + projectId)
                        .header("Authorization", "Bearer " + otherToken))
                .andExpect(status().isForbidden());

        // 2. Create K8s Environment
        MvcResult envRes = mockMvc.perform(post("/api/v1/projects/" + projectId + "/environments")
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "DEV",
                                  "targetType": "KUBERNETES",
                                  "namespaceOrCluster": "cloudops-apps",
                                  "desiredReplicas": 2,
                                  "cpuMillicores": 250,
                                  "memoryMb": 512,
                                  "containerPort": 8080,
                                  "envConfigNonSecret": {"SPRING_PROFILES_ACTIVE": "dev"},
                                  "autoDeployOnPush": true
                                }
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        String envId = objectMapper.readTree(envRes.getResponse().getContentAsString()).at("/data/id").asText();

        // 3. Connect GitHub Repository with Encrypted Token & Webhook Secret
        String repoSuffix = UUID.randomUUID().toString().substring(0, 6);
        String webhookSecret = "whsec-test-secret-" + repoSuffix;
        mockMvc.perform(put("/api/v1/projects/" + projectId + "/repository")
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "repoOwner": "cloudops-org",
                                  "repoName": "demo-%s",
                                  "cloneUrl": "https://github.com/cloudops-org/demo-%s.git",
                                  "defaultBranch": "main",
                                  "dockerfilePath": "Dockerfile",
                                  "accessToken": "ghp_secretTokenValue1234567890",
                                  "webhookSecret": "%s"
                                }
                                """.formatted(repoSuffix, repoSuffix, webhookSecret)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.hasAccessToken").value(true))
                .andExpect(jsonPath("$.data.hasWebhookSecret").value(true));

        // Verify token is stored encrypted, never plaintext
        var repoEntity = repositoryJpaRepository.findByProjectId(UUID.fromString(projectId)).orElseThrow();
        assertThat(repoEntity.getEncryptedAccessToken()).doesNotContain("ghp_secretTokenValue");

        // 4. Scenario 4: GitHub Webhook with INVALID HMAC signature fails with 401
        String webhookPayload = """
                {
                  "ref": "refs/heads/main",
                  "after": "abcdef123456",
                  "repository": {"full_name": "cloudops-org/demo-%s"},
                  "head_commit": {"id": "abcdef123456", "message": "feat: add health endpoint"}
                }
                """.formatted(repoSuffix);

        mockMvc.perform(post("/api/v1/webhooks/github")
                        .header("X-GitHub-Event", "push")
                        .header("X-Hub-Signature-256", "sha256=badsignature")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(webhookPayload))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("GITHUB_WEBHOOK_SIGNATURE_INVALID"));

        // Valid signed webhook triggers Build #1
        String validWhSig = "sha256=" + hmacSignatureService.computeHexSignature(webhookSecret, webhookPayload);
        MvcResult whRes = mockMvc.perform(post("/api/v1/webhooks/github")
                        .header("X-GitHub-Event", "push")
                        .header("X-Hub-Signature-256", validWhSig)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(webhookPayload))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.data.buildNumber").value(1))
                .andReturn();

        String buildId = objectMapper.readTree(whRes.getResponse().getContentAsString())
                .at("/data/buildJobId").asText();

        // 5. Internal worker posts scrubbed logs & SUCCEEDED status with ContainerImage
        String logBody = """
                {"lines":[{"sequenceNo":10,"stepName":"DOCKER_BUILD","logLevel":"INFO","message":"Using token ghp_leakedToken1234567890abcdef"}]}
                """;
        long ts = Instant.now().getEpochSecond();
        String logSig = hmacSignatureService.signInternalPayload(properties.security().workerHmacSecret(), ts, logBody);

        mockMvc.perform(post("/internal/v1/builds/" + buildId + "/logs")
                        .header("X-CloudOps-Timestamp", String.valueOf(ts))
                        .header("X-CloudOps-Signature", logSig)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(logBody))
                .andExpect(status().isOk());

        // Verify token was scrubbed before persistence
        MvcResult logsGet = mockMvc.perform(get("/api/v1/builds/" + buildId + "/logs")
                        .header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(logsGet.getResponse().getContentAsString()).doesNotContain("ghp_leakedToken");

        String statusBody = """
                {
                  "status": "SUCCEEDED",
                  "commitSha": "abcdef123456",
                  "image": {
                    "registryUri": "local.registry/cloudops",
                    "imageTag": "demo-abcdef12-1",
                    "imageDigest": "sha256:1234567890abcdef",
                    "sizeBytes": 42000000,
                    "scanStatus": "PASSED",
                    "criticalVulns": 0,
                    "highVulns": 1
                  }
                }
                """;
        long ts2 = Instant.now().getEpochSecond();
        String statusSig = hmacSignatureService.signInternalPayload(properties.security().workerHmacSecret(), ts2, statusBody);

        mockMvc.perform(patch("/internal/v1/builds/" + buildId + "/status")
                        .header("X-CloudOps-Timestamp", String.valueOf(ts2))
                        .header("X-CloudOps-Signature", statusSig)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(statusBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("SUCCEEDED"));

        MvcResult imgRes = mockMvc.perform(get("/api/v1/projects/" + projectId + "/images")
                        .header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andReturn();
        String imageId = objectMapper.readTree(imgRes.getResponse().getContentAsString()).at("/data/0/id").asText();

        // 6. Trigger Deployment and update to HEALTHY
        MvcResult depRes = mockMvc.perform(post("/api/v1/environments/" + envId + "/deployments")
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"containerImageId":"%s"}
                                """.formatted(imageId)))
                .andExpect(status().isAccepted())
                .andReturn();
        String depId = objectMapper.readTree(depRes.getResponse().getContentAsString()).at("/data/id").asText();

        String depUpdate = """
                {"status":"HEALTHY","externalResourceId":"k8s/cloudops-apps/demo","serviceEndpoint":"http://demo.local:30080"}
                """;
        long ts3 = Instant.now().getEpochSecond();
        String depSig = hmacSignatureService.signInternalPayload(properties.security().workerHmacSecret(), ts3, depUpdate);

        mockMvc.perform(patch("/internal/v1/deployments/" + depId + "/status")
                        .header("X-CloudOps-Timestamp", String.valueOf(ts3))
                        .header("X-CloudOps-Signature", depSig)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(depUpdate))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("HEALTHY"));

        // 7. Trigger Rollback & verify monitoring summary reflects real data
        mockMvc.perform(post("/api/v1/deployments/" + depId + "/rollback")
                        .header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.data.revisionNumber").value(2));

        mockMvc.perform(get("/api/v1/monitoring/summary")
                        .header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.projectCount").value(1));
    }
}
