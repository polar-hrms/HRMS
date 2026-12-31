package com.polar.hrms.auth.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "auth_mfa_credentials", schema = "polar_auth")
public class MfaCredential {

    public static final String OWNER_TENANT_USER = "TENANT_USER";
    public static final String OWNER_PLATFORM_USER = "PLATFORM_USER";

    @Id
    @Column(name = "mfa_credential_id", nullable = false, updatable = false)
    private UUID mfaCredentialId;

    @Column(name = "tenant_id")
    private UUID tenantId;

    @Column(name = "owner_type", nullable = false, length = 20)
    private String ownerType;

    @Column(name = "owner_id", nullable = false)
    private UUID ownerId;

    @Column(name = "secret_encrypted", nullable = false)
    private String secretEncrypted;

    @Column(name = "confirmed_at")
    private Instant confirmedAt;

    @Column(name = "last_used_step")
    private Long lastUsedStep;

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

    protected MfaCredential() {
    }

    public MfaCredential(
            UUID tenantId,
            String ownerType,
            UUID ownerId,
            String secretEncrypted,
            UUID actorId) {
        this.mfaCredentialId = UUID.randomUUID();
        this.tenantId = tenantId;
        this.ownerType = ownerType;
        this.ownerId = ownerId;
        this.secretEncrypted = secretEncrypted;
        this.status = 1;
        this.isActive = true;
        this.isDeleted = false;
        this.createdBy = actorId;
        this.createdAt = Instant.now();
        this.updatedBy = actorId;
        this.updatedAt = this.createdAt;
        this.rowVersion = 1;
    }

    public UUID getMfaCredentialId() {
        return mfaCredentialId;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public UUID getOwnerId() {
        return ownerId;
    }

    public String getOwnerType() {
        return ownerType;
    }

    public String getSecretEncrypted() {
        return secretEncrypted;
    }

    public Instant getConfirmedAt() {
        return confirmedAt;
    }

    public Long getLastUsedStep() {
        return lastUsedStep;
    }

    public boolean isConfirmed() {
        return confirmedAt != null;
    }

    public boolean isDeleted() {
        return isDeleted;
    }

    public void confirm(UUID actorId) {
        this.confirmedAt = Instant.now();
        this.updatedBy = actorId;
        this.updatedAt = Instant.now();
        this.rowVersion++;
    }

    public void markUsed(long step, UUID actorId) {
        this.lastUsedStep = step;
        this.updatedBy = actorId;
        this.updatedAt = Instant.now();
        this.rowVersion++;
    }

    public void revoke(UUID actorId) {
        Instant now = Instant.now();
        this.isDeleted = true;
        this.isActive = false;
        this.status = 0;
        this.deletedBy = actorId;
        this.deletedAt = now;
        this.updatedBy = actorId;
        this.updatedAt = now;
        this.rowVersion++;
    }
}
