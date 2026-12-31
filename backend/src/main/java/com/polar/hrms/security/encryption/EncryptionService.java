package com.polar.hrms.security.encryption;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Field-level encryption for PAN, Aadhaar, bank accounts and other sensitive
 * identifiers.
 *
 * <p>Envelope encryption: a random 256-bit data encryption key (DEK) exists per
 * tenant and is stored encrypted under the application master key. A database
 * dump therefore contains only ciphertext. Only a caller holding the relevant
 * permission reaches this service; the authorization decision is made by the
 * subresource services, which also write the audit event.</p>
 *
 * <p>Plaintext is never logged. The DEK cache is process-local and is rebuilt
 * from the wrapped row after a restart.</p>
 */
@Service
public class EncryptionService {

    private final SecretKey masterKey;
    private final TenantDataKeyRepository keyRepository;
    private final ConcurrentHashMap<UUID, SecretKey> tenantKeys = new ConcurrentHashMap<>();

    public EncryptionService(
            @Value("${app.encryption.master-key:}") String masterKeyBase64,
            TenantDataKeyRepository keyRepository) {
        this.masterKey = AesGcmCipher.keyFrom(decodeMasterKey(masterKeyBase64));
        this.keyRepository = keyRepository;
    }

    public byte[] encrypt(UUID tenantId, String plaintext) {
        if (plaintext == null) {
            return null;
        }
        return AesGcmCipher.encrypt(tenantKey(tenantId),
                plaintext.getBytes(StandardCharsets.UTF_8));
    }

    public String decrypt(UUID tenantId, byte[] ciphertext) {
        if (ciphertext == null) {
            return null;
        }
        return new String(AesGcmCipher.decrypt(tenantKey(tenantId), ciphertext),
                StandardCharsets.UTF_8);
    }

    /**
     * Platform-scoped secrets (for example platform administrator MFA) have no
     * tenant DEK; they are encrypted directly under the master key.
     */
    public byte[] encryptPlatform(String plaintext) {
        if (plaintext == null) {
            return null;
        }
        return AesGcmCipher.encrypt(masterKey, plaintext.getBytes(StandardCharsets.UTF_8));
    }

    public String decryptPlatform(byte[] ciphertext) {
        if (ciphertext == null) {
            return null;
        }
        return new String(AesGcmCipher.decrypt(masterKey, ciphertext),
                StandardCharsets.UTF_8);
    }

    /**
     * Masked display value: {@code ABCD****1234} for identifiers long enough to
     * hide meaningfully, two characters either side for short ones (for example
     * an eight-character passport number).
     */
    public static String mask(String value) {
        if (value == null) {
            return null;
        }
        String normalized = value.trim().toUpperCase().replaceAll("[^A-Z0-9]", "");
        if (normalized.isEmpty()) {
            return null;
        }
        if (normalized.length() <= 4) {
            return "*".repeat(normalized.length());
        }
        int visible = normalized.length() > 8 ? 4 : 2;
        return normalized.substring(0, visible)
                + "****"
                + normalized.substring(normalized.length() - visible);
    }

    private SecretKey tenantKey(UUID tenantId) {
        if (tenantId == null) {
            throw new IllegalArgumentException("A tenant is required for field encryption");
        }
        return tenantKeys.computeIfAbsent(tenantId, this::loadOrCreateTenantKey);
    }

    private SecretKey loadOrCreateTenantKey(UUID tenantId) {
        byte[] wrapped = keyRepository.findWrappedKey(tenantId).orElse(null);
        if (wrapped == null) {
            byte[] dek = AesGcmCipher.generateKey();
            wrapped = keyRepository.insertIfAbsent(tenantId, AesGcmCipher.encrypt(masterKey, dek));
            // Unwrap the authoritative row: a concurrent request may have won the
            // insert, in which case its key is the one that can read existing data.
            return AesGcmCipher.keyFrom(AesGcmCipher.decrypt(masterKey, wrapped));
        }
        return AesGcmCipher.keyFrom(AesGcmCipher.decrypt(masterKey, wrapped));
    }

    private static byte[] decodeMasterKey(String base64) {
        if (base64 == null || base64.isBlank()) {
            throw new IllegalStateException(
                    "APP_ENCRYPTION_MASTER_KEY is required; set it to a base64-encoded 32-byte value");
        }
        byte[] decoded;
        try {
            decoded = Base64.getDecoder().decode(base64.trim());
        } catch (IllegalArgumentException exception) {
            throw new IllegalStateException(
                    "APP_ENCRYPTION_MASTER_KEY is not valid base64", exception);
        }
        if (decoded.length != 32) {
            throw new IllegalStateException(
                    "APP_ENCRYPTION_MASTER_KEY must decode to exactly 32 bytes");
        }
        return decoded;
    }
}
