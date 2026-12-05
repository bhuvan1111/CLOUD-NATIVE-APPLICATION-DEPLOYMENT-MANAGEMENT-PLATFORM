package com.cloudops.platform.common.security;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

class HmacSignatureServiceTest {

    private final HmacSignatureService service = new HmacSignatureService();

    @Test
    void verifiesGitHubWebhookSignatureAndRejectsTampering() {
        String secret = "my-github-webhook-secret";
        byte[] body = "{\"ref\":\"refs/heads/main\"}".getBytes(StandardCharsets.UTF_8);
        String validSig = "sha256=" + service.computeHexSignature(secret, new String(body, StandardCharsets.UTF_8));

        assertThat(service.verifyGitHubSignature(secret, body, validSig)).isTrue();
        assertThat(service.verifyGitHubSignature(secret, body, "sha256=deadbeef")).isFalse();
        assertThat(service.verifyGitHubSignature(secret, body, null)).isFalse();
    }

    @Test
    void verifiesInternalRequestWithinClockWindowAndRejectsReplay() {
        String secret = "internal-hmac-secret-32-chars-minimum";
        String body = "{\"status\":\"BUILDING\"}";
        long now = Instant.now().getEpochSecond();
        String sig = service.signInternalPayload(secret, now, body);

        assertThat(service.verifyInternalRequest(secret, String.valueOf(now), sig, body)).isTrue();

        long stale = now - 120;
        String staleSig = service.signInternalPayload(secret, stale, body);
        assertThat(service.verifyInternalRequest(secret, String.valueOf(stale), staleSig, body)).isFalse();
    }

    @Test
    void scrubsSecretsFromLogs() {
        String raw = "Cloning https://x-access-token:ghp_1234567890abcdefghij123456@github.com/org/repo.git with AKIAIOSFODNN7EXAMPLE and Bearer eyJhbGciOi";
        String scrubbed = LogSanitizer.scrub(raw);
        assertThat(scrubbed).doesNotContain("ghp_1234567890");
        assertThat(scrubbed).doesNotContain("AKIAIOSFODNN7EXAMPLE");
        assertThat(scrubbed).doesNotContain("eyJhbGciOi");
        assertThat(scrubbed).contains("[REDACTED]");
    }
}
