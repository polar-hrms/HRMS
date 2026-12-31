package com.polar.hrms.auth.repository;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Pre-authentication lookups through the narrow SECURITY DEFINER functions
 * created in V7. These are the only paths that read tenant-owned auth data
 * without a tenant context; the runtime role itself remains NOBYPASSRLS.
 */
@Repository
public class AuthLookupRepository {

    private final JdbcTemplate jdbcTemplate;

    public AuthLookupRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public Optional<LoginUserRow> findLoginUser(String email) {
        return jdbcTemplate.query(
                        "SELECT * FROM polar_auth.fn_lookup_login_user(?)",
                        (rs, rowNum) -> new LoginUserRow(
                                rs.getObject("tenant_id", UUID.class),
                                rs.getObject("tenant_user_id", UUID.class),
                                rs.getString("email"),
                                rs.getString("password_hash"),
                                rs.getString("display_name"),
                                rs.getBoolean("email_verified"),
                                rs.getShort("user_status"),
                                rs.getBoolean("user_is_active"),
                                rs.getBoolean("user_is_deleted"),
                                rs.getShort("tenant_status"),
                                rs.getBoolean("tenant_is_active"),
                                rs.getBoolean("tenant_is_deleted")),
                        email)
                .stream()
                .findFirst();
    }

    public Optional<RefreshTokenLookupRow> findRefreshToken(String tokenHash) {
        return jdbcTemplate.query(
                        "SELECT * FROM polar_auth.fn_lookup_refresh_token(?)",
                        (rs, rowNum) -> new RefreshTokenLookupRow(
                                rs.getObject("refresh_token_id", UUID.class),
                                rs.getObject("tenant_id", UUID.class),
                                rs.getObject("tenant_user_id", UUID.class),
                                toInstant(rs.getTimestamp("expires_at")),
                                toInstant(rs.getTimestamp("revoked_at")),
                                rs.getObject("replaced_by", UUID.class)),
                        tokenHash)
                .stream()
                .findFirst();
    }

    public Optional<EmailVerificationLookupRow> findEmailVerification(String tokenHash) {
        return jdbcTemplate.query(
                        "SELECT * FROM polar_auth.fn_lookup_email_verification(?)",
                        (rs, rowNum) -> new EmailVerificationLookupRow(
                                rs.getObject("verification_id", UUID.class),
                                rs.getObject("tenant_id", UUID.class),
                                rs.getObject("tenant_user_id", UUID.class),
                                toInstant(rs.getTimestamp("expires_at")),
                                toInstant(rs.getTimestamp("verified_at"))),
                        tokenHash)
                .stream()
                .findFirst();
    }

    public Optional<PasswordResetLookupRow> findPasswordReset(String tokenHash) {
        return jdbcTemplate.query(
                        "SELECT * FROM polar_auth.fn_lookup_password_reset(?)",
                        (rs, rowNum) -> new PasswordResetLookupRow(
                                rs.getObject("password_reset_id", UUID.class),
                                rs.getObject("tenant_id", UUID.class),
                                rs.getObject("tenant_user_id", UUID.class),
                                toInstant(rs.getTimestamp("expires_at")),
                                toInstant(rs.getTimestamp("used_at"))),
                        tokenHash)
                .stream()
                .findFirst();
    }

    private Instant toInstant(Timestamp timestamp) {
        return timestamp == null ? null : timestamp.toInstant();
    }

    public record LoginUserRow(
            UUID tenantId,
            UUID tenantUserId,
            String email,
            String passwordHash,
            String displayName,
            boolean emailVerified,
            short userStatus,
            boolean userActive,
            boolean userDeleted,
            short tenantStatus,
            boolean tenantActive,
            boolean tenantDeleted
    ) {
    }

    public record RefreshTokenLookupRow(
            UUID refreshTokenId,
            UUID tenantId,
            UUID tenantUserId,
            Instant expiresAt,
            Instant revokedAt,
            UUID replacedBy
    ) {
    }

    public record EmailVerificationLookupRow(
            UUID verificationId,
            UUID tenantId,
            UUID tenantUserId,
            Instant expiresAt,
            Instant verifiedAt
    ) {
    }

    public record PasswordResetLookupRow(
            UUID passwordResetId,
            UUID tenantId,
            UUID tenantUserId,
            Instant expiresAt,
            Instant usedAt
    ) {
    }
}
