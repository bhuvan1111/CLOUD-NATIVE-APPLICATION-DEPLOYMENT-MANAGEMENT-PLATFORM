package com.cloudops.platform.common.security;

import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;

@Service
public class HmacSignatureService {

    private static final String HMAC_SHA256 = "HmacSHA256";
    private static final long MAX_CLOCK_SKEW_SECONDS = 60L;

    public String computeHexSignature(String secret, String payload) {
        try {
            Mac mac = Mac.getInstance(HMAC_SHA256);
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), HMAC_SHA256));
            byte[] digest = mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to compute HMAC-SHA256 signature", ex);
        }
    }

    public boolean verifyGitHubSignature(String webhookSecret, byte[] rawBody, String headerSignature) {
        if (webhookSecret == null || webhookSecret.isBlank() || headerSignature == null || !headerSignature.startsWith("sha256=")) {
            return false;
        }
        String expected = "sha256=" + computeHexSignature(webhookSecret, new String(rawBody, StandardCharsets.UTF_8));
        return MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                headerSignature.trim().getBytes(StandardCharsets.UTF_8)
        );
    }

    public String signInternalPayload(String secret, long timestampEpochSec, String rawJsonBody) {
        String canonical = timestampEpochSec + "." + rawJsonBody;
        return "v1=" + computeHexSignature(secret, canonical);
    }

    public boolean verifyInternalRequest(String secret, String timestampHeader, String signatureHeader, String rawJsonBody) {
        if (secret == null || secret.isBlank() || timestampHeader == null || signatureHeader == null) {
            return false;
        }
        long timestamp;
        try {
            timestamp = Long.parseLong(timestampHeader.trim());
        } catch (NumberFormatException ex) {
            return false;
        }
        long now = Instant.now().getEpochSecond();
        if (Math.abs(now - timestamp) > MAX_CLOCK_SKEW_SECONDS) {
            return false;
        }
        String expected = signInternalPayload(secret, timestamp, rawJsonBody);
        return MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                signatureHeader.trim().getBytes(StandardCharsets.UTF_8)
        );
    }
}
