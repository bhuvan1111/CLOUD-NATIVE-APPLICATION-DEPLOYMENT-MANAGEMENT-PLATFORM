package com.cloudops.platform.resilience;

import com.cloudops.platform.auth.security.JwtService;
import com.cloudops.platform.common.exception.CloudIntegrationException;
import com.cloudops.platform.common.exception.GlobalExceptionHandler;
import com.cloudops.platform.common.security.AesGcmSecretService;
import com.cloudops.platform.config.CloudOpsProperties;
import com.cloudops.platform.storage.S3ArtifactStorageProvider;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.HttpStatus;
import software.amazon.awssdk.awscore.exception.AwsErrorDetails;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;

import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class FailureRecoveryIntegrationTest {

    private CloudOpsProperties props(String jwtSecret, String aesKeyB64, String bucket) {
        return new CloudOpsProperties(
                new CloudOpsProperties.Security(jwtSecret, 900000, 604800000, aesKeyB64, "h".repeat(32), "http://localhost:5173", 30, 60),
                new CloudOpsProperties.Worker("http://localhost:5001", 3000, 10000),
                new CloudOpsProperties.Storage("AWS_S3", "./artifacts", bucket),
                new CloudOpsProperties.Aws("ap-south-1", "", "cloudops-dev"),
                new CloudOpsProperties.Kubernetes("cloudops-apps"),
                new CloudOpsProperties.Monitoring("http://localhost:9090"),
                new CloudOpsProperties.Github("https://api.github.com")
        );
    }

    @Test
    void scenario3_databaseFailureMapsTo503WithoutLeakingSecrets() {
        GlobalExceptionHandler handler = new GlobalExceptionHandler();
        var ex = new DataAccessResourceFailureException("FATAL: password authentication failed for user cloudops");
        var response = handler.handleDatabase(ex);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().error().code()).isEqualTo("DATABASE_UNAVAILABLE");
        assertThat(response.getBody().error().message()).doesNotContain("password");
    }

    @Test
    void scenario9_missingOrInvalidSecurityEnvVarsFailFast() {
        String validKey = Base64.getEncoder().encodeToString(new byte[32]);
        assertThatThrownBy(() -> new JwtService(props("short", validKey, "b")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("JWT_SECRET");

        String badLengthKey = Base64.getEncoder().encodeToString(new byte[16]);
        assertThatThrownBy(() -> new AesGcmSecretService(props("s".repeat(64), badLengthKey, "b")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("CLOUDOPS_ENCRYPTION_KEY");
    }

    @Test
    void scenario10_s3PermissionDenialAndMissingCredentialsThrowExplicitDiagnostic() {
        String validKey = Base64.getEncoder().encodeToString(new byte[32]);
        S3Client mockS3 = mock(S3Client.class);

        when(mockS3.putObject(any(PutObjectRequest.class), any(software.amazon.awssdk.core.sync.RequestBody.class)))
                .thenThrow(S3Exception.builder()
                        .statusCode(403)
                        .awsErrorDetails(AwsErrorDetails.builder().errorCode("AccessDenied").errorMessage("Access Denied").build())
                        .build());

        S3ArtifactStorageProvider provider = new S3ArtifactStorageProvider(props("s".repeat(64), validKey, "cloudops-bucket")) {
            @Override
            protected S3Client buildClient() {
                return mockS3;
            }
        };

        assertThatThrownBy(() -> provider.storeTextArtifact("builds/1.log", "log", "text/plain"))
                .isInstanceOf(CloudIntegrationException.class)
                .satisfies(e -> assertThat(((CloudIntegrationException) e).getCode()).isEqualTo("S3_ACCESS_DENIED"));

        S3Client missingCredsS3 = mock(S3Client.class);
        when(missingCredsS3.putObject(any(PutObjectRequest.class), any(software.amazon.awssdk.core.sync.RequestBody.class)))
                .thenThrow(SdkClientException.create("Unable to load credentials from any of the providers"));

        S3ArtifactStorageProvider missingProvider = new S3ArtifactStorageProvider(props("s".repeat(64), validKey, "cloudops-bucket")) {
            @Override
            protected S3Client buildClient() {
                return missingCredsS3;
            }
        };

        assertThatThrownBy(() -> missingProvider.storeTextArtifact("builds/1.log", "log", "text/plain"))
                .isInstanceOf(CloudIntegrationException.class)
                .satisfies(e -> assertThat(((CloudIntegrationException) e).getCode()).isEqualTo("AWS_CREDENTIALS_MISSING"));
    }
}
