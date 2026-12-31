package com.polar.hrms.privacy.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "priv_erasure_requests", schema = "polar_priv")
public class ErasureRequest {

    @Id
    @Column(name = "erasure_request_id", nullable = false, updatable = false)
    private UUID erasureRequestId;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "employee_id", nullable = false, updatable = false)
    private UUID employeeId;

    @Column(name = "requested_by", nullable = false, updatable = false)
    private UUID requestedBy;

    @Column(name = "requested_for_self", nullable = false, updatable = false)
    private boolean requestedForSelf;

    @Column(name = "reason", nullable = false, length = 2000)
    private String reason;

    @Column(name = "status", nullable = false, length = 20)
    private String status;

    @Column(name = "legal_hold", nullable = false)
    private boolean legalHold;

    @Column(name = "legal_hold_reason", length = 500)
    private String legalHoldReason;

    @Column(name = "reviewed_by")
    private UUID reviewedBy;

    @Column(name = "reviewed_at")
    private Instant reviewedAt;

    @Column(name = "decision_remarks", length = 2000)
    private String decisionRemarks;

    @Column(name = "executed_by")
    private UUID executedBy;

    @Column(name = "executed_at")
    private Instant executedAt;

    @Column(name = "completion_report")
    private String completionReport;

    @Column(name = "status_small", nullable = false)
    private short statusSmall;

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

    protected ErasureRequest() {
    }

    public ErasureRequest(
            UUID tenantId,
            UUID employeeId,
            UUID requestedBy,
            boolean requestedForSelf,
            String reason) {
        Instant now = Instant.now();
        this.erasureRequestId = UUID.randomUUID();
        this.tenantId = tenantId;
        this.employeeId = employeeId;
        this.requestedBy = requestedBy;
        this.requestedForSelf = requestedForSelf;
        this.reason = reason;
        this.status = "REQUESTED";
        this.legalHold = false;
        this.statusSmall = 1;
        this.isActive = true;
        this.isDeleted = false;
        this.createdBy = requestedBy;
        this.createdAt = now;
        this.updatedBy = requestedBy;
        this.updatedAt = now;
        this.rowVersion = 1;
    }

    public void approve(
            UUID actorId, String remarks, boolean hold, String holdReason, Instant now) {
        this.status = "APPROVED";
        this.reviewedBy = actorId;
        this.reviewedAt = now;
        this.decisionRemarks = remarks;
        this.legalHold = hold;
        this.legalHoldReason = holdReason;
        this.updatedBy = actorId;
        this.updatedAt = now;
        this.rowVersion = this.rowVersion + 1;
    }

    public void reject(UUID actorId, String remarks, Instant now) {
        this.status = "REJECTED";
        this.reviewedBy = actorId;
        this.reviewedAt = now;
        this.decisionRemarks = remarks;
        this.updatedBy = actorId;
        this.updatedAt = now;
        this.rowVersion = this.rowVersion + 1;
    }

    public void complete(UUID actorId, String report, Instant now) {
        this.status = "COMPLETED";
        this.executedBy = actorId;
        this.executedAt = now;
        this.completionReport = report;
        this.updatedBy = actorId;
        this.updatedAt = now;
        this.rowVersion = this.rowVersion + 1;
    }

    public UUID getErasureRequestId() {
        return erasureRequestId;
    }

    public UUID getEmployeeId() {
        return employeeId;
    }

    public UUID getRequestedBy() {
        return requestedBy;
    }

    public boolean isRequestedForSelf() {
        return requestedForSelf;
    }

    public String getReason() {
        return reason;
    }

    public String getStatus() {
        return status;
    }

    public boolean isLegalHold() {
        return legalHold;
    }

    public String getLegalHoldReason() {
        return legalHoldReason;
    }

    public UUID getReviewedBy() {
        return reviewedBy;
    }

    public Instant getReviewedAt() {
        return reviewedAt;
    }

    public String getDecisionRemarks() {
        return decisionRemarks;
    }

    public UUID getExecutedBy() {
        return executedBy;
    }

    public Instant getExecutedAt() {
        return executedAt;
    }

    public String getCompletionReport() {
        return completionReport;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
