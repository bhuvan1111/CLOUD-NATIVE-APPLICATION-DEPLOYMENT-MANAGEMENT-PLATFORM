package com.cloudops.platform.common.security;

import com.cloudops.platform.config.CloudOpsProperties;
import org.junit.jupiter.api.Test;

import java.util.Base64;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AesGcmSecretServiceTest {

    private AesGcmSecretService createService() {
        byte[] key = new byte[32];
        for (int i = 0; i < 32; i++) {
            key[i] = (byte) (i + 1);
        }
        String b64 = Base64.getEncoder().encodeToString(key);
        CloudOpsProperties props = new CloudOpsProperties(
                new CloudOpsProperties.Security("s".repeat(64), 900000, 604800000, b64, "h".repeat(32), "http://localhost:5173", 30, 60),
                new CloudOpsProperties.Worker("http://localhost:5001", 3000, 10000),
                new CloudOpsProperties.Storage("LOCAL_FS", "./artifacts", ""),
                new CloudOpsProperties.Aws("ap-south-1", "", "cloudops-dev"),
                new CloudOpsProperties.Kubernetes("cloudops-apps"),
                new CloudOpsProperties.Monitoring("http://localhost:9090"),
                new CloudOpsProperties.Github("https://api.github.com")
        );
        return new AesGcmSecretService(props);
    }

    @Test
    void encryptsWithUniqueIvAndDecryptsCorrectly() {
        AesGcmSecretService service = createService();
        String secret = "ghp_superSecretTokenValue1234567890";

        var enc1 = service.encrypt(secret);
        var enc2 = service.encrypt(secret);

        assertThat(enc1.ciphertextBase64()).isNotEqualTo(secret);
        assertThat(enc1.ivBase64()).isNotEqualTo(enc2.ivBase64());
        assertThat(enc1.ciphertextBase64()).isNotEqualTo(enc2.ciphertextBase64());

        assertThat(service.decrypt(enc1.ciphertextBase64(), enc1.ivBase64())).isEqualTo(secret);
        assertThat(service.decrypt(enc2.ciphertextBase64(), enc2.ivBase64())).isEqualTo(secret);
    }

    @Test
    void rejectsTamperedCiphertext() {
        AesGcmSecretService service = createService();
        var enc = service.encrypt("webhook-secret-xyz");
        String tampered = "AAAA" + enc.ciphertextBase64().substring(4);

        assertThatThrownBy(() -> service.decrypt(tampered, enc.ivBase64()))
                .isInstanceOf(RuntimeException.class);
    }
}
