package com.polar.hrms.security;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * Deterministic SHA-256 hashing for high-entropy random tokens.
 *
 * <p>Refresh, email-verification, and password-reset tokens are generated from
 * {@link java.security.SecureRandom} with at least 256 bits of entropy. A fast
 * deterministic hash is appropriate because the input is not guessable and the
 * hash must be used as a direct lookup key. Passwords continue to use BCrypt.</p>
 */
public final class TokenHasher {

    private TokenHasher() {
    }

    public static String sha256Hex(String rawToken) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(rawToken.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is not available", ex);
        }
    }
}
