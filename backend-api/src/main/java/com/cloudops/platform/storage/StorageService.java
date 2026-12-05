package com.cloudops.platform.storage;

import com.cloudops.platform.config.CloudOpsProperties;
import org.springframework.stereotype.Service;

@Service
public class StorageService {

    private final CloudOpsProperties properties;
    private final LocalFilesystemStorageProvider localProvider;
    private final S3ArtifactStorageProvider s3Provider;

    public StorageService(CloudOpsProperties properties,
                          LocalFilesystemStorageProvider localProvider,
                          S3ArtifactStorageProvider s3Provider) {
        this.properties = properties;
        this.localProvider = localProvider;
        this.s3Provider = s3Provider;
    }

    public StorageProvider activeProvider() {
        if ("AWS_S3".equalsIgnoreCase(properties.storage().provider())) {
            return s3Provider;
        }
        return localProvider;
    }

    public StorageProvider.ArtifactLocation storeText(String objectKey, String content, String contentType) {
        return activeProvider().storeTextArtifact(objectKey, content, contentType);
    }

    public StorageProvider.PresignedDownload getDownloadUrlForUri(String uri, int expirySeconds) {
        if (uri == null || uri.isBlank()) {
            throw new IllegalArgumentException("Artifact URI is empty");
        }
        if (uri.startsWith("s3://")) {
            String withoutScheme = uri.substring(5);
            int slash = withoutScheme.indexOf('/');
            String key = slash > 0 ? withoutScheme.substring(slash + 1) : withoutScheme;
            return s3Provider.generateDownloadUrl(key, expirySeconds);
        }
        if (uri.startsWith("local://")) {
            return localProvider.generateDownloadUrl(uri.substring(8), expirySeconds);
        }
        return activeProvider().generateDownloadUrl(uri, expirySeconds);
    }

    public byte[] readLocalArtifact(String key) {
        return localProvider.readLocalArtifact(key);
    }
}
