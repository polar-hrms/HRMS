package com.polar.hrms.security.encryption;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;

/**
 * AES-GCM envelope primitive.
 *
 * <p>Payload layout: {@code [version=1][12-byte IV][ciphertext + 128-bit tag]}.
 * The version byte allows a future key rotation without guessing at row format.
 * A fresh random IV is generated for every encryption; GCM authentication fails
 * loudly on a tampered payload.</p>
 */
public final class AesGcmCipher {

    public static final byte VERSION = 1;
    private static final int IV_LENGTH = 12;
    private static final int TAG_BITS = 128;
    private static final String TRANSFORMATION = "AES/GCM/NoPadding";
    private static final SecureRandom RANDOM = new SecureRandom();

    private AesGcmCipher() {
    }

    public static SecretKey keyFrom(byte[] keyBytes) {
        if (keyBytes == null || keyBytes.length != 32) {
            throw new IllegalArgumentException("AES-256 requires exactly 32 key bytes");
        }
        return new SecretKeySpec(keyBytes, "AES");
    }

    public static byte[] generateKey() {
        byte[] key = new byte[32];
        RANDOM.nextBytes(key);
        return key;
    }

    public static byte[] encrypt(SecretKey key, byte[] plaintext) {
        byte[] iv = new byte[IV_LENGTH];
        RANDOM.nextBytes(iv);
        try {
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
            byte[] ciphertext = cipher.doFinal(plaintext);
            ByteBuffer buffer = ByteBuffer.allocate(1 + IV_LENGTH + ciphertext.length);
            buffer.put(VERSION);
            buffer.put(iv);
            buffer.put(ciphertext);
            return buffer.array();
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException("Unable to encrypt value", exception);
        }
    }

    public static byte[] decrypt(SecretKey key, byte[] payload) {
        if (payload == null || payload.length <= 1 + IV_LENGTH) {
            throw new IllegalArgumentException("Ciphertext payload is malformed");
        }
        ByteBuffer buffer = ByteBuffer.wrap(payload);
        byte version = buffer.get();
        if (version != VERSION) {
            throw new IllegalArgumentException("Unsupported ciphertext version " + version);
        }
        byte[] iv = new byte[IV_LENGTH];
        buffer.get(iv);
        byte[] ciphertext = new byte[buffer.remaining()];
        buffer.get(ciphertext);
        try {
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
            return cipher.doFinal(ciphertext);
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException("Unable to decrypt value; payload or key is invalid",
                    exception);
        }
    }
}
