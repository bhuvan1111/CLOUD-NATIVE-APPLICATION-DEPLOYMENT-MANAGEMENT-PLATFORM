package com.cloudops.platform.storage;

import com.cloudops.platform.common.exception.CloudOpsException;
import com.cloudops.platform.config.CloudOpsProperties;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;

@Component("localFsStorageProvider")
public class LocalFilesystemStorageProvider implements StorageProvider {

    private final Path baseDir;

    public LocalFilesystemStorageProvider(CloudOpsProperties properties) {
        this.baseDir = Path.of(properties.storage().localDir()).toAbsolutePath().normalize();
    }

    @Override
    public String providerName() {
        return "LOCAL_FS";
    }

    @Override
    public ArtifactLocation storeTextArtifact(String objectKey, String content, String contentType) {
        Path target = resolveSafe(objectKey);
        try {
            Files.createDirectories(target.getParent());
            byte[] bytes = content.getBytes(StandardCharsets.UTF_8);
            Files.write(target, bytes);
            return new ArtifactLocation(providerName(), "local://" + objectKey, bytes.length);
        } catch (IOException ex) {
            throw new CloudOpsException(HttpStatus.INTERNAL_SERVER_ERROR, "LOCAL_STORAGE_WRITE_FAILED",
                    "Failed to write local artifact " + objectKey, ex);
        }
    }

    @Override
    public PresignedDownload generateDownloadUrl(String objectKey, int expirySeconds) {
        Path target = resolveSafe(objectKey);
        if (!Files.exists(target)) {
            throw new CloudOpsException(HttpStatus.NOT_FOUND, "ARTIFACT_NOT_FOUND",
                    "Local artifact does not exist: " + objectKey);
        }
        return new PresignedDownload(
                providerName(),
                "/api/v1/artifacts/local?key=" + objectKey,
                Instant.now().plusSeconds(expirySeconds),
                "Served from local filesystem storage (LOCAL_FS profile)."
        );
    }

    public byte[] readLocalArtifact(String objectKey) {
        Path target = resolveSafe(objectKey);
        if (!Files.exists(target)) {
            throw new CloudOpsException(HttpStatus.NOT_FOUND, "ARTIFACT_NOT_FOUND",
                    "Local artifact not found: " + objectKey);
        }
        try {
            return Files.readAllBytes(target);
        } catch (IOException ex) {
            throw new CloudOpsException(HttpStatus.INTERNAL_SERVER_ERROR, "LOCAL_STORAGE_READ_FAILED",
                    "Failed to read local artifact", ex);
        }
    }

    private Path resolveSafe(String objectKey) {
        String clean = objectKey.replace('\\', '/').replaceAll("^/+", "");
        Path resolved = baseDir.resolve(clean).normalize();
        if (!resolved.startsWith(baseDir)) {
            throw new CloudOpsException(HttpStatus.BAD_REQUEST, "INVALID_ARTIFACT_KEY",
                    "Artifact key escapes configured storage directory.");
        }
        return resolved;
    }
}
