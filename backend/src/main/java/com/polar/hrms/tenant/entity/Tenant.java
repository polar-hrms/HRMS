package com.polar.hrms.tenant.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "tenant_tenants", schema = "polar_tenant")
public class Tenant {

    public static final short STATUS_INACTIVE = 0;
    public static final short STATUS_ACTIVE = 1;
    public static final short STATUS_SUSPENDED = 2;

    @Id
    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "slug", nullable = false, length = 60)
    private String slug;

    @Column(name = "legal_name", nullable = false)
    private String legalName;

    @Column(name = "display_name", nullable = false, length = 200)
    private String displayName;

    @Column(name = "business_email", nullable = false)
    private String businessEmail;

    @Column(name = "contact_person", nullable = false, length = 150)
    private String contactPerson;

    @Column(name = "contact_number", nullable = false, length = 30)
    private String contactNumber;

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

    @Column(name = "session_epoch", nullable = false)
    private long sessionEpoch;

    protected Tenant() {
    }

    public Tenant(
            UUID tenantId,
            String slug,
            String legalName,
            String displayName,
            String businessEmail,
            String contactPerson,
            String contactNumber,
            UUID actorId) {
        this.tenantId = tenantId;
        this.slug = slug;
        this.legalName = legalName;
        this.displayName = displayName;
        this.businessEmail = businessEmail;
        this.contactPerson = contactPerson;
        this.contactNumber = contactNumber;
        this.status = STATUS_ACTIVE;
        this.isActive = true;
        this.isDeleted = false;
        this.createdBy = actorId;
        this.createdAt = Instant.now();
        this.updatedBy = actorId;
        this.updatedAt = this.createdAt;
        this.rowVersion = 1;
    }

    public void changeStatus(short newStatus, UUID actorId) {
        if (this.status != newStatus) {
            this.sessionEpoch = this.sessionEpoch + 1;
        }
        this.status = newStatus;
        this.isActive = newStatus == STATUS_ACTIVE && !isDeleted;
        this.updatedBy = actorId;
        this.updatedAt = Instant.now();
        this.rowVersion = this.rowVersion + 1;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public String getSlug() {
        return slug;
    }

    public String getLegalName() {
        return legalName;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getBusinessEmail() {
        return businessEmail;
    }

    public String getContactPerson() {
        return contactPerson;
    }

    public String getContactNumber() {
        return contactNumber;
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

    public long getSessionEpoch() {
        return sessionEpoch;
    }
}
