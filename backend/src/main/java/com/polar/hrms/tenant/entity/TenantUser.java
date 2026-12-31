package com.polar.hrms.tenant.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "tenant_users", schema = "polar_tenant")
public class TenantUser {

    @Id
    @Column(name = "tenant_user_id", nullable = false, updatable = false)
    private UUID tenantUserId;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "email", nullable = false)
    private String email;

    @Column(name = "password_hash", nullable = false, length = 100)
    private String passwordHash;

    @Column(name = "display_name", nullable = false, length = 150)
    private String displayName;

    @Column(name = "is_tenant_admin", nullable = false)
    private boolean isTenantAdmin;

    @Column(name = "email_verified", nullable = false)
    private boolean emailVerified;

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

    protected TenantUser() {
    }

    public TenantUser(
            UUID tenantUserId,
            UUID tenantId,
            String email,
            String passwordHash,
            String displayName,
            boolean isTenantAdmin,
            UUID actorId) {
        this.tenantUserId = tenantUserId;
        this.tenantId = tenantId;
        this.email = email;
        this.passwordHash = passwordHash;
        this.displayName = displayName;
        this.isTenantAdmin = isTenantAdmin;
        this.emailVerified = false;
        this.status = Tenant.STATUS_ACTIVE;
        this.isActive = true;
        this.isDeleted = false;
        this.createdBy = actorId;
        this.createdAt = Instant.now();
        this.updatedBy = actorId;
        this.updatedAt = this.createdAt;
        this.rowVersion = 1;
    }

    public UUID getTenantUserId() {
        return tenantUserId;
    }

    public void markEmailVerified() {
        this.emailVerified = true;
        this.updatedAt = Instant.now();
        this.rowVersion = this.rowVersion + 1;
    }

    public void changePassword(String passwordHash) {
        this.passwordHash = passwordHash;
        this.updatedAt = Instant.now();
        this.rowVersion = this.rowVersion + 1;
    }

    /**
     * Retires a provisioned employee account. The email partial unique index
     * excludes soft-deleted rows, but the repository-level email check remains
     * authoritative for re-provisioning behaviour.
     */
    public void softDelete(UUID actorId) {
        Instant now = Instant.now();
        this.isDeleted = true;
        this.isActive = false;
        this.status = 0;
        this.deletedBy = actorId;
        this.deletedAt = now;
        this.updatedBy = actorId;
        this.updatedAt = now;
        this.rowVersion = this.rowVersion + 1;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public String getEmail() {
        return email;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public String getDisplayName() {
        return displayName;
    }

    public boolean isTenantAdmin() {
        return isTenantAdmin;
    }

    public boolean isEmailVerified() {
        return emailVerified;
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

    public UUID getCreatedBy() {
        return createdBy;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public UUID getUpdatedBy() {
        return updatedBy;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public UUID getDeletedBy() {
        return deletedBy;
    }

    public Instant getDeletedAt() {
        return deletedAt;
    }

    public long getRowVersion() {
        return rowVersion;
    }

    public String getRemarks() {
        return remarks;
    }
}
