package com.cloudops.platform.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.Arrays;
import java.util.List;

@ConfigurationProperties(prefix = "cloudops")
public record CloudOpsProperties(
        Security security,
        Worker worker,
        Storage storage,
        Aws aws,
        Kubernetes kubernetes,
        Monitoring monitoring,
        Github github
) {
    public record Security(
            String jwtSecret,
            long accessTokenExpirationMs,
            long refreshTokenExpirationMs,
            String encryptionKeyBase64,
            String workerHmacSecret,
            String corsAllowedOrigins,
            int rateLimitAuthPerMinute,
            int rateLimitWebhookPerMinute
    ) {
        public List<String> corsOriginList() {
            if (corsAllowedOrigins == null || corsAllowedOrigins.isBlank()) {
                return List.of();
            }
            return Arrays.stream(corsAllowedOrigins.split(","))
                    .map(String::trim)
                    .filter(s -> !s.isEmpty())
                    .toList();
        }
    }

    public record Worker(String baseUrl, int connectTimeoutMs, int readTimeoutMs) {}

    public record Storage(String provider, String localDir, String s3Bucket) {}

    public record Aws(String region, String ecrRegistry, String ecsClusterName) {}

    public record Kubernetes(String defaultNamespace) {}

    public record Monitoring(String prometheusUrl) {}

    public record Github(String apiBaseUrl) {}
}
