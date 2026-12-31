package com.polar.hrms.tenant.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/**
 * Append-only tenant status audit trail.
 *
 * <p>Exception to the ordinary common-column standard: history rows have no
 * {@code updated_by}, {@code updated_at}, {@code deleted_by}, {@code deleted_at},
 * {@code is_deleted}, or {@code is_active} columns. A database trigger rejects
 * UPDATE and DELETE.</p>
 */
@Entity
@Table(name = "tenant_status_history", schema = "polar_tenant")
public class TenantStatusHistory {

    @Id
    @Column(name = "status_change_id", nullable = false, updatable = false)
    private UUID statusChangeId;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "from_status")
    private Short fromStatus;

    @Column(name = "to_status", nullable = false)
    private short toStatus;

    @Column(name = "changed_reason")
    private String changedReason;

    @Column(name = "changed_by")
    private UUID changedBy;

    @Column(name = "created_by", nullable = false, updatable = false)
    private UUID createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "row_version", nullable = false)
    private long rowVersion;

    @Column(name = "remarks")
    private String remarks;

    protected TenantStatusHistory() {
    }

    public TenantStatusHistory(
            UUID tenantId,
            Short fromStatus,
            short toStatus,
            String changedReason,
            UUID changedBy) {
        this.statusChangeId = UUID.randomUUID();
        this.tenantId = tenantId;
        this.fromStatus = fromStatus;
        this.toStatus = toStatus;
        this.changedReason = changedReason;
        this.changedBy = changedBy;
        this.createdBy = changedBy;
        this.createdAt = Instant.now();
        this.rowVersion = 1;
    }

    public UUID getStatusChangeId() {
        return statusChangeId;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public Short getFromStatus() {
        return fromStatus;
    }

    public short getToStatus() {
        return toStatus;
    }

    public String getChangedReason() {
        return changedReason;
    }

    public UUID getChangedBy() {
        return changedBy;
    }

    public UUID getCreatedBy() {
        return createdBy;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public long getRowVersion() {
        return rowVersion;
    }

    public String getRemarks() {
        return remarks;
    }
}
