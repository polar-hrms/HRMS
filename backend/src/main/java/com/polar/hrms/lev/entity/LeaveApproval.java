package com.polar.hrms.lev.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/**
 * Append-only record of an approval-stage action. Pending requests have no row
 * here; the absence of an approval action is what makes a request pending.
 */
@Entity
@Table(name = "lev_leave_approvals", schema = "polar_lev")
public class LeaveApproval {

    public static final String ACTION_APPROVED = "APPROVED";
    public static final String ACTION_OVERRIDE = "OVERRIDE";
    public static final String ACTION_REJECTED = "REJECTED";
    public static final String ACTION_CANCELLED = "CANCELLED";
    public static final String ACTION_ESCALATED = "ESCALATED";

    @Id
    @Column(name = "leave_approval_id", nullable = false, updatable = false)
    private UUID leaveApprovalId;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "leave_request_id", nullable = false, updatable = false)
    private UUID leaveRequestId;

    @Column(name = "action", nullable = false, length = 20, updatable = false)
    private String action;

    @Column(name = "acted_by", nullable = false, updatable = false)
    private UUID actedBy;

    @Column(name = "acted_at", nullable = false, updatable = false)
    private Instant actedAt;

    @Column(name = "created_by", nullable = false, updatable = false)
    private UUID createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "row_version", nullable = false, updatable = false)
    private long rowVersion;

    @Column(name = "remarks", updatable = false)
    private String remarks;

    @Column(name = "stage_id", updatable = false)
    private UUID stageId;

    @Column(name = "stage_order", updatable = false)
    private Integer stageOrder;

    protected LeaveApproval() {
    }

    public LeaveApproval(
            UUID tenantId,
            UUID leaveRequestId,
            String action,
            UUID actedBy,
            Instant actedAt,
            String remarks) {
        this(tenantId, leaveRequestId, action, actedBy, actedAt, remarks, null, null);
    }

    public LeaveApproval(
            UUID tenantId,
            UUID leaveRequestId,
            String action,
            UUID actedBy,
            Instant actedAt,
            String remarks,
            UUID stageId,
            Integer stageOrder) {
        this.leaveApprovalId = UUID.randomUUID();
        this.tenantId = tenantId;
        this.leaveRequestId = leaveRequestId;
        this.action = action;
        this.actedBy = actedBy;
        this.actedAt = actedAt == null ? Instant.now() : actedAt;
        this.createdBy = actedBy;
        this.createdAt = Instant.now();
        this.rowVersion = 1;
        this.remarks = remarks;
        this.stageId = stageId;
        this.stageOrder = stageOrder;
    }

    public UUID getLeaveApprovalId() {
        return leaveApprovalId;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public UUID getLeaveRequestId() {
        return leaveRequestId;
    }

    public String getAction() {
        return action;
    }

    public UUID getActedBy() {
        return actedBy;
    }

    public Instant getActedAt() {
        return actedAt;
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

    public UUID getStageId() {
        return stageId;
    }

    public Integer getStageOrder() {
        return stageOrder;
    }
}
