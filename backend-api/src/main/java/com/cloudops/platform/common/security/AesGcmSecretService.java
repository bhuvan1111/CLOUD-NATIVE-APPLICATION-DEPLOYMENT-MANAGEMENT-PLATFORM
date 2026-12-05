package com.cloudops.platform.common.security;

import com.cloudops.platform.common.exception.CloudOpsException;
import com.cloudops.platform.config.CloudOpsProperties;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Base64;

@Service
public class AesGcmSecretService {

    private static final String ALGORITHM = "AES/GCM/NoPadding";
    private static final int IV_LENGTH_BYTES = 12;
    private static final int TAG_LENGTH_BITS = 128;

    private final SecretKey secretKey;
    private final SecureRandom secureRandom = new SecureRandom();

    public AesGcmSecretService(CloudOpsProperties properties) {
        String keyB64 = properties.security().encryptionKeyBase64();
        if (keyB64 == null || keyB64.isBlank()) {
            throw new IllegalStateException("CLOUDOPS_ENCRYPTION_KEY must be configured (base64-encoded 32-byte key).");
        }
        byte[] decoded = Base64.getDecoder().decode(keyB64.trim());
        if (decoded.length != 32) {
            throw new IllegalStateException("CLOUDOPS_ENCRYPTION_KEY must decode to exactly 32 bytes (256-bit AES key).");
        }
        this.secretKey = new SecretKeySpec(decoded, "AES");
    }

    public EncryptedSecret encrypt(String plaintext) {
        if (plaintext == null || plaintext.isEmpty()) {
            return new EncryptedSecret(null, null);
        }
        try {
            byte[] iv = new byte[IV_LENGTH_BYTES];
            secureRandom.nextBytes(iv);

            Cipher cipher = Cipher.getInstance(ALGORITHM);
            cipher.init(Cipher.ENCRYPT_MODE, secretKey, new GCMParameterSpec(TAG_LENGTH_BITS, iv));
            byte[] cipherBytes = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));

            return new EncryptedSecret(
                    Base64.getEncoder().encodeToString(cipherBytes),
                    Base64.getEncoder().encodeToString(iv)
            );
        } catch (Exception ex) {
            throw new CloudOpsException(HttpStatus.INTERNAL_SERVER_ERROR, "ENCRYPTION_ERROR", "Failed to encrypt secret.", ex);
        }
    }

    public String decrypt(String ciphertextBase64, String ivBase64) {
        if (ciphertextBase64 == null || ivBase64 == null) {
            return null;
        }
        try {
            byte[] iv = Base64.getDecoder().decode(ivBase64);
            byte[] cipherBytes = Base64.getDecoder().decode(ciphertextBase64);

            Cipher cipher = Cipher.getInstance(ALGORITHM);
            cipher.init(Cipher.DECRYPT_MODE, secretKey, new GCMParameterSpec(TAG_LENGTH_BITS, iv));
            byte[] plainBytes = cipher.doFinal(cipherBytes);
            return new String(plainBytes, StandardCharsets.UTF_8);
        } catch (Exception ex) {
            throw new CloudOpsException(HttpStatus.INTERNAL_SERVER_ERROR, "DECRYPTION_ERROR", "Failed to decrypt secret.", ex);
        }
    }

    public record EncryptedSecret(String ciphertextBase64, String ivBase64) {}
}
