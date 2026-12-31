package com.polar.hrms.auth.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "auth_email_verifications", schema = "polar_auth")
public class EmailVerification {

    @Id
    @Column(name = "verification_id", nullable = false, updatable = false)
    private UUID verificationId;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "tenant_user_id", nullable = false, updatable = false)
    private UUID tenantUserId;

    @Column(name = "token_hash", nullable = false, updatable = false, length = 200)
    private String tokenHash;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "verified_at")
    private Instant verifiedAt;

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

    protected EmailVerification() {
    }

    public EmailVerification(
            UUID tenantId,
            UUID tenantUserId,
            String tokenHash,
            Instant expiresAt) {
        this.verificationId = UUID.randomUUID();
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

    public void markVerified() {
        this.verifiedAt = Instant.now();
        this.updatedAt = this.verifiedAt;
        this.rowVersion = this.rowVersion + 1;
    }

    public UUID getVerificationId() {
        return verificationId;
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

    public Instant getVerifiedAt() {
        return verifiedAt;
    }

    public long getRowVersion() {
        return rowVersion;
    }
}
