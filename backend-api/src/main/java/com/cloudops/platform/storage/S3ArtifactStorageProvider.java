package com.cloudops.platform.storage;

import com.cloudops.platform.common.exception.CloudIntegrationException;
import com.cloudops.platform.config.CloudOpsProperties;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.model.ServerSideEncryption;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;
import software.amazon.awssdk.services.s3.presigner.model.PresignedGetObjectRequest;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;

@Component("awsS3StorageProvider")
public class S3ArtifactStorageProvider implements StorageProvider {

    private final CloudOpsProperties properties;

    public S3ArtifactStorageProvider(CloudOpsProperties properties) {
        this.properties = properties;
    }

    @Override
    public String providerName() {
        return "AWS_S3";
    }

    @Override
    public ArtifactLocation storeTextArtifact(String objectKey, String content, String contentType) {
        String bucket = requireBucket();
        byte[] bytes = content.getBytes(StandardCharsets.UTF_8);
        try (S3Client s3 = buildClient()) {
            s3.putObject(
                    PutObjectRequest.builder()
                            .bucket(bucket)
                            .key(objectKey)
                            .contentType(contentType)
                            .serverSideEncryption(ServerSideEncryption.AES256)
                            .build(),
                    RequestBody.fromBytes(bytes)
            );
            return new ArtifactLocation(providerName(), "s3://" + bucket + "/" + objectKey, bytes.length);
        } catch (S3Exception ex) {
            if (ex.statusCode() == 403) {
                throw new CloudIntegrationException(HttpStatus.FORBIDDEN, "S3_ACCESS_DENIED",
                        "AWS S3 denied PutObject on bucket " + bucket + ". Verify IAM s3:PutObject permissions.", ex);
            }
            throw new CloudIntegrationException(HttpStatus.BAD_GATEWAY, "S3_OPERATION_FAILED",
                    "AWS S3 error (" + ex.statusCode() + "): " + ex.awsErrorDetails().errorMessage(), ex);
        } catch (SdkClientException ex) {
            throw new CloudIntegrationException(HttpStatus.SERVICE_UNAVAILABLE, "AWS_CREDENTIALS_MISSING",
                    "AWS credentials or region could not be resolved for S3 operation: " + ex.getMessage(), ex);
        }
    }

    @Override
    public PresignedDownload generateDownloadUrl(String objectKey, int expirySeconds) {
        String bucket = requireBucket();
        try (S3Presigner presigner = buildPresigner()) {
            GetObjectPresignRequest presignRequest = GetObjectPresignRequest.builder()
                    .signatureDuration(Duration.ofSeconds(expirySeconds))
                    .getObjectRequest(GetObjectRequest.builder().bucket(bucket).key(objectKey).build())
                    .build();
            PresignedGetObjectRequest presigned = presigner.presignGetObject(presignRequest);
            return new PresignedDownload(
                    providerName(),
                    presigned.url().toString(),
                    Instant.now().plusSeconds(expirySeconds),
                    "Time-limited AWS S3 presigned URL (SSE-S3 encrypted)."
            );
        } catch (S3Exception ex) {
            if (ex.statusCode() == 403) {
                throw new CloudIntegrationException(HttpStatus.FORBIDDEN, "S3_ACCESS_DENIED",
                        "AWS S3 denied GetObject presign for bucket " + bucket + ".", ex);
            }
            throw new CloudIntegrationException(HttpStatus.BAD_GATEWAY, "S3_PRESIGN_FAILED",
                    "AWS S3 presign failed: " + ex.getMessage(), ex);
        } catch (SdkClientException ex) {
            throw new CloudIntegrationException(HttpStatus.SERVICE_UNAVAILABLE, "AWS_CREDENTIALS_MISSING",
                    "AWS credentials unavailable for S3 presigning: " + ex.getMessage(), ex);
        }
    }

    protected S3Client buildClient() {
        String customEndpoint = System.getenv("AWS_ENDPOINT_URL");
        return S3Client.builder()
                .region(Region.of(properties.aws().region()))
                .forcePathStyle(customEndpoint != null && !customEndpoint.isBlank())
                .build();
    }

    protected S3Presigner buildPresigner() {
        String customEndpoint = System.getenv("AWS_ENDPOINT_URL");
        return S3Presigner.builder()
                .region(Region.of(properties.aws().region()))
                .serviceConfiguration(software.amazon.awssdk.services.s3.S3Configuration.builder()
                        .pathStyleAccessEnabled(customEndpoint != null && !customEndpoint.isBlank())
                        .build())
                .build();
    }

    private String requireBucket() {
        String bucket = properties.storage().s3Bucket();
        if (bucket == null || bucket.isBlank()) {
            throw new CloudIntegrationException(HttpStatus.SERVICE_UNAVAILABLE, "S3_BUCKET_NOT_CONFIGURED",
                    "STORAGE_PROVIDER is set to AWS_S3, but S3_BUCKET_NAME is empty.");
        }
        return bucket.trim();
    }
}
