package com.polar.hrms.common.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.MappedSuperclass;

import java.time.Instant;
import java.util.UUID;

/**
 * Mandatory common columns shared by every tenant-owned business table.
 *
 * <p>The owning entity declares its own primary key. This class only maps the
 * common audit, lifecycle, and tenancy columns described in
 * DATABASE_DESIGN.md section 5. Field access is used consistently across the
 * hierarchy because the {@code @Id} is declared on a field in each subclass.</p>
 */
@MappedSuperclass
public abstract class BaseTenantEntity {

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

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

    protected BaseTenantEntity() {
    }

    protected void initializeCommon(UUID tenantId, UUID actorId) {
        Instant now = Instant.now();
        this.tenantId = tenantId;
        this.status = 1;
        this.isActive = true;
        this.isDeleted = false;
        this.createdBy = actorId;
        this.createdAt = now;
        this.updatedBy = actorId;
        this.updatedAt = now;
        this.rowVersion = 1;
    }

    protected void touch(UUID actorId) {
        this.updatedBy = actorId;
        this.updatedAt = Instant.now();
        this.rowVersion = this.rowVersion + 1;
    }

    /**
     * Activates or deactivates a master-data row. Deactivation is not a soft
     * delete: the row remains visible for history and reference.
     */
    public void changeActive(boolean active, UUID actorId) {
        this.isActive = active;
        this.status = (short) (active ? 1 : 0);
        touch(actorId);
    }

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

    public void setRemarks(String remarks) {
        this.remarks = remarks;
    }
}
