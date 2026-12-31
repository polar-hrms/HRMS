package com.polar.hrms.platform.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/**
 * PADM-002: rotating refresh token for platform operators. Rows are append-only
 * like tenant refresh tokens; revocation is recorded in revokedAt and rotation
 * links the old row to its replacement through replacedBy.
 */
@Entity
@Table(name = "sys_platform_refresh_tokens", schema = "polar_sys")
public class PlatformRefreshToken {

    @Id
    @Column(name = "platform_refresh_token_id", nullable = false, updatable = false)
    private UUID platformRefreshTokenId;

    @Column(name = "platform_user_id", nullable = false, updatable = false)
    private UUID platformUserId;

    @Column(name = "token_hash", nullable = false, updatable = false, length = 200)
    private String tokenHash;

    @Column(name = "issued_at", nullable = false, updatable = false)
    private Instant issuedAt;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "revoked_at")
    private Instant revokedAt;

    @Column(name = "replaced_by")
    private UUID replacedBy;

    @Column(name = "user_agent", length = 500)
    private String userAgent;

    @Column(name = "ip_address", length = 45)
    private String ipAddress;

    @Column(name = "status", nullable = false)
    private short status;

    @Column(name = "is_active", nullable = false)
    private boolean isActive;

    @Column(name = "is_deleted", nullable = false)
    private boolean isDeleted;

    @Column(name = "created_by", nullable = false, updatable = false)
    private UUID createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_by", nullable = false)
    private UUID updatedBy;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "deleted_by")
    private UUID deletedBy;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    @Column(name = "row_version", nullable = false)
    private long rowVersion;

    @Column(name = "remarks")
    private String remarks;

    protected PlatformRefreshToken() {
    }

    public PlatformRefreshToken(
            UUID platformUserId,
            String tokenHash,
            Instant issuedAt,
            Instant expiresAt,
            String userAgent,
            String ipAddress) {
        this.platformRefreshTokenId = UUID.randomUUID();
        this.platformUserId = platformUserId;
        this.tokenHash = tokenHash;
        this.issuedAt = issuedAt;
        this.expiresAt = expiresAt;
        this.userAgent = userAgent;
        this.ipAddress = ipAddress;
        this.status = 1;
        this.isActive = true;
        this.isDeleted = false;
        this.createdBy = platformUserId;
        this.createdAt = issuedAt;
        this.updatedBy = platformUserId;
        this.updatedAt = issuedAt;
        this.rowVersion = 1;
    }

    public void revoke(UUID replacementId) {
        this.revokedAt = Instant.now();
        this.replacedBy = replacementId;
        this.updatedAt = this.revokedAt;
        this.rowVersion = this.rowVersion + 1;
    }

    public void revoke() {
        revoke(null);
    }

    public UUID getPlatformRefreshTokenId() {
        return platformRefreshTokenId;
    }

    public UUID getPlatformUserId() {
        return platformUserId;
    }

    public String getTokenHash() {
        return tokenHash;
    }

    public Instant getIssuedAt() {
        return issuedAt;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public Instant getRevokedAt() {
        return revokedAt;
    }

    public UUID getReplacedBy() {
        return replacedBy;
    }

    public String getUserAgent() {
        return userAgent;
    }

    public String getIpAddress() {
        return ipAddress;
    }
}
