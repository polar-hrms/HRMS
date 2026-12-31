package com.polar.hrms.emp.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "emp_exit_clearance_items", schema = "polar_emp")
public class EmployeeExitClearanceItem {

    public static final String PENDING = "PENDING";
    public static final String CLEARED = "CLEARED";
    public static final String WAIVED = "WAIVED";

    @Id
    @Column(name = "clearance_item_id", nullable = false, updatable = false)
    private UUID clearanceItemId;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "exit_process_id", nullable = false, updatable = false)
    private UUID exitProcessId;

    @Column(name = "category", nullable = false, length = 20)
    private String category;

    @Column(name = "item_name", nullable = false, length = 200)
    private String itemName;

    @Column(name = "status", nullable = false, length = 20)
    private String status;

    @Column(name = "cleared_by")
    private UUID clearedBy;

    @Column(name = "cleared_at")
    private Instant clearedAt;

    @Column(name = "remarks")
    private String remarks;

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

    @Column(name = "is_deleted", nullable = false)
    private boolean deleted;

    @Column(name = "row_version", nullable = false)
    private long rowVersion;

    protected EmployeeExitClearanceItem() {
    }

    public EmployeeExitClearanceItem(UUID tenantId, UUID exitProcessId, String category,
                                     String itemName, UUID actorId) {
        Instant now = Instant.now();
        this.clearanceItemId = UUID.randomUUID();
        this.tenantId = tenantId;
        this.exitProcessId = exitProcessId;
        this.category = category;
        this.itemName = itemName;
        this.status = PENDING;
        this.createdBy = actorId;
        this.createdAt = now;
        this.updatedBy = actorId;
        this.updatedAt = now;
        this.deleted = false;
        this.rowVersion = 1;
    }

    public void clear(String newStatus, String remarks, UUID actorId) {
        this.status = newStatus;
        this.remarks = remarks;
        this.clearedBy = actorId;
        this.clearedAt = Instant.now();
        this.updatedBy = actorId;
        this.updatedAt = this.clearedAt;
        this.rowVersion = this.rowVersion + 1;
    }

    public void reopen(UUID actorId) {
        this.status = PENDING;
        this.clearedBy = null;
        this.clearedAt = null;
        this.updatedBy = actorId;
        this.updatedAt = Instant.now();
        this.rowVersion = this.rowVersion + 1;
    }

    public UUID getClearanceItemId() {
        return clearanceItemId;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public UUID getExitProcessId() {
        return exitProcessId;
    }

    public String getCategory() {
        return category;
    }

    public String getItemName() {
        return itemName;
    }

    public String getStatus() {
        return status;
    }

    public UUID getClearedBy() {
        return clearedBy;
    }

    public Instant getClearedAt() {
        return clearedAt;
    }

    public String getRemarks() {
        return remarks;
    }
}
