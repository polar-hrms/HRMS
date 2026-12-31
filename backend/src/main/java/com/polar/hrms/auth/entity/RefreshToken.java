package com.polar.hrms.auth.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/**
 * Rotating refresh token. Rows are append-only: revocation is recorded in
 * {@code revokedAt} and rotation links the old row to its replacement through
 * {@code replacedBy}. {@code isDeleted} remains FALSE.
 */
@Entity
@Table(name = "auth_refresh_tokens", schema = "polar_auth")
public class RefreshToken {

    @Id
    @Column(name = "refresh_token_id", nullable = false, updatable = false)
    private UUID refreshTokenId;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "tenant_user_id", nullable = false, updatable = false)
    private UUID tenantUserId;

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

    protected RefreshToken() {
    }

    public RefreshToken(
            UUID tenantId,
            UUID tenantUserId,
            String tokenHash,
            Instant issuedAt,
            Instant expiresAt,
            String userAgent,
            String ipAddress) {
        this.refreshTokenId = UUID.randomUUID();
        this.tenantId = tenantId;
        this.tenantUserId = tenantUserId;
        this.tokenHash = tokenHash;
        this.issuedAt = issuedAt;
        this.expiresAt = expiresAt;
        this.userAgent = userAgent;
        this.ipAddress = ipAddress;
        this.status = 1;
        this.isActive = true;
        this.isDeleted = false;
        this.createdBy = tenantUserId;
        this.createdAt = issuedAt;
        this.updatedBy = tenantUserId;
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

    public UUID getRefreshTokenId() {
        return refreshTokenId;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public UUID getTenantUserId() {
        return tenantUserId;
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

    public short getStatus() {
        return status;
    }

    public boolean isActive() {
        return isActive;
    }

    public boolean isDeleted() {
        return isDeleted;
    }

    public long getRowVersion() {
        return rowVersion;
    }
}
