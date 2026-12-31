package com.polar.hrms.security.jwt;

import com.polar.hrms.config.JwtProperties;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.Date;
import java.util.List;
import java.util.UUID;

@Service
public class JwtService {

    private static final int MIN_SECRET_BYTES = 32;
    private static final int REFRESH_TOKEN_BYTES = 48;

    private final SecretKey signingKey;
    private final long accessTtlMinutes;
    private final long refreshTtlDays;
    private final String issuer;
    private final SecureRandom secureRandom = new SecureRandom();

    public JwtService(JwtProperties properties) {
        byte[] secret = properties.getSecret() == null
                ? new byte[0]
                : properties.getSecret().getBytes(StandardCharsets.UTF_8);
        if (secret.length < MIN_SECRET_BYTES) {
            throw new IllegalStateException(
                    "JWT_SECRET must be at least " + MIN_SECRET_BYTES + " bytes long");
        }
        this.signingKey = Keys.hmacShaKeyFor(secret);
        this.accessTtlMinutes = properties.getAccessTtlMinutes();
        this.refreshTtlDays = properties.getRefreshTtlDays();
        this.issuer = properties.getIssuer();
    }

    public String issueAccessToken(
            UUID userId,
            UUID tenantId,
            String email,
            List<String> roles,
            List<String> permissions,
            long sessionEpoch) {
        Instant now = Instant.now();
        var builder = Jwts.builder()
                .issuer(issuer)
                .subject(userId.toString())
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plus(accessTtlMinutes, ChronoUnit.MINUTES)))
                .claim("email", email)
                .claim("roles", roles)
                .claim("permissions", permissions);
        if (tenantId != null) {
            builder.claim("tenant_id", tenantId.toString());
            builder.claim("session_epoch", sessionEpoch);
        }
        return builder.signWith(signingKey).compact();
    }

    /**
     * Returns a fresh high-entropy opaque refresh token. The caller is
     * responsible for hashing and persisting it.
     */
    public String issueRefreshTokenRaw() {
        byte[] bytes = new byte[REFRESH_TOKEN_BYTES];
        secureRandom.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    public String issueMfaChallengeToken(
            UUID userId,
            UUID tenantId,
            String email,
            String ownerType) {
        Instant now = Instant.now();
        var builder = Jwts.builder()
                .issuer(issuer)
                .subject(userId.toString())
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plus(5, ChronoUnit.MINUTES)))
                .claim("purpose", "mfa_challenge")
                .claim("owner_type", ownerType)
                .claim("email", email);
        if (tenantId != null) {
            builder.claim("tenant_id", tenantId.toString());
        }
        return builder.signWith(signingKey).compact();
    }

    public MfaChallengeClaims parseMfaChallenge(String token) {
        Claims claims = parseAndValidate(token);
        if (!"mfa_challenge".equals(claims.get("purpose", String.class))) {
            throw new JwtValidationException("Token is not an MFA challenge", null);
        }
        UUID tenantId = claims.get("tenant_id") == null
                ? null
                : UUID.fromString(claims.get("tenant_id", String.class));
        String ownerType = claims.get("owner_type", String.class);
        String email = claims.get("email", String.class);
        if (ownerType == null || email == null
                || (("TENANT_USER".equals(ownerType)) != (tenantId != null))) {
            throw new JwtValidationException("Invalid MFA challenge claims", null);
        }
        return new MfaChallengeClaims(
                UUID.fromString(claims.getSubject()), tenantId, email, ownerType);
    }

    public record MfaChallengeClaims(
            UUID userId,
            UUID tenantId,
            String email,
            String ownerType) {
    }

    public String issueStepUpToken(UUID userId) {
        Instant now = Instant.now();
        return Jwts.builder()
                .issuer(issuer)
                .subject(userId.toString())
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plus(5, ChronoUnit.MINUTES)))
                .claim("purpose", "step_up")
                .signWith(signingKey)
                .compact();
    }

    public UUID parseStepUpToken(String token) {
        Claims claims = parseAndValidate(token);
        if (!"step_up".equals(claims.get("purpose", String.class))) {
            throw new JwtValidationException("Token is not a step-up token", null);
        }
        return UUID.fromString(claims.getSubject());
    }

    public Claims parseAndValidate(String token) {
        try {
            return Jwts.parser()
                    .verifyWith(signingKey)
                    .requireIssuer(issuer)
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();
        } catch (JwtException | IllegalArgumentException ex) {
            throw new JwtValidationException("Invalid or expired access token", ex);
        }
    }

    public long getAccessTtlSeconds() {
        return accessTtlMinutes * 60;
    }

    public long getRefreshTtlDays() {
        return refreshTtlDays;
    }

    public String getIssuer() {
        return issuer;
    }
}
