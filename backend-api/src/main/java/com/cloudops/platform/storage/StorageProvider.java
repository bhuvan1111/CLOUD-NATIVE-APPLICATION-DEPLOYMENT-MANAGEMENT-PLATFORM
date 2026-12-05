package com.cloudops.platform.storage;

import java.time.Instant;

public interface StorageProvider {

    String providerName();

    ArtifactLocation storeTextArtifact(String objectKey, String content, String contentType);

    PresignedDownload generateDownloadUrl(String objectKey, int expirySeconds);

    record ArtifactLocation(String provider, String uri, long sizeBytes) {}

    record PresignedDownload(String provider, String url, Instant expiresAt, String note) {}
}
