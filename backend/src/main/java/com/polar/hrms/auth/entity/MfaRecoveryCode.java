package com.polar.hrms.auth.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "auth_mfa_recovery_codes", schema = "polar_auth")
public class MfaRecoveryCode {

    @Id
    @Column(name = "recovery_code_id", nullable = false, updatable = false)
    private UUID recoveryCodeId;

    @Column(name = "mfa_credential_id", nullable = false, updatable = false)
    private UUID mfaCredentialId;

    @Column(name = "tenant_id")
    private UUID tenantId;

    @Column(name = "code_hash", nullable = false, length = 200)
    private String codeHash;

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

    protected MfaRecoveryCode() {
    }

    public MfaRecoveryCode(UUID tenantId, UUID mfaCredentialId, String codeHash, UUID actorId) {
        this.recoveryCodeId = UUID.randomUUID();
        this.tenantId = tenantId;
        this.mfaCredentialId = mfaCredentialId;
        this.codeHash = codeHash;
        this.status = 1;
        this.isActive = true;
        this.isDeleted = false;
        this.createdBy = actorId;
        this.createdAt = Instant.now();
        this.updatedBy = actorId;
        this.updatedAt = this.createdAt;
        this.rowVersion = 1;
    }

    public UUID getRecoveryCodeId() {
        return recoveryCodeId;
    }

    public boolean isUsed() {
        return usedAt != null;
    }

    public void markUsed(UUID actorId) {
        Instant now = Instant.now();
        this.usedAt = now;
        this.updatedBy = actorId;
        this.updatedAt = now;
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
