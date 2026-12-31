package com.polar.hrms.auth.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "auth_password_resets", schema = "polar_auth")
public class PasswordReset {

    @Id
    @Column(name = "password_reset_id", nullable = false, updatable = false)
    private UUID passwordResetId;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "tenant_user_id", nullable = false, updatable = false)
    private UUID tenantUserId;

    @Column(name = "token_hash", nullable = false, updatable = false, length = 200)
    private String tokenHash;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "used_at")
    private Instant usedAt;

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

    protected PasswordReset() {
    }

    public PasswordReset(
            UUID tenantId,
            UUID tenantUserId,
            String tokenHash,
            Instant expiresAt) {
        this.passwordResetId = UUID.randomUUID();
        this.tenantId = tenantId;
        this.tenantUserId = tenantUserId;
        this.tokenHash = tokenHash;
        this.expiresAt = expiresAt;
        this.status = 1;
        this.isActive = true;
        this.isDeleted = false;
        this.createdBy = tenantUserId;
        this.createdAt = Instant.now();
        this.updatedBy = tenantUserId;
        this.updatedAt = this.createdAt;
        this.rowVersion = 1;
    }

    public void markUsed() {
        this.usedAt = Instant.now();
        this.updatedAt = this.usedAt;
        this.rowVersion = this.rowVersion + 1;
    }

    public UUID getPasswordResetId() {
        return passwordResetId;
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

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public Instant getUsedAt() {
        return usedAt;
    }

    public long getRowVersion() {
        return rowVersion;
    }
}
