package com.polar.hrms.lev.entity;

import com.polar.hrms.common.persistence.BaseTenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Employee leave application. Phase 7 ships one approval stage (D-40).
 */
@Entity
@Table(name = "lev_leave_requests", schema = "polar_lev")
public class LeaveRequest extends BaseTenantEntity {

    public static final String STATUS_PENDING = "PENDING";
    public static final String STATUS_APPROVED = "APPROVED";
    public static final String STATUS_REJECTED = "REJECTED";
    public static final String STATUS_CANCELLED = "CANCELLED";

    public static final String HALF_DAY_MORNING = "MORNING";
    public static final String HALF_DAY_AFTERNOON = "AFTERNOON";

    @Id
    @Column(name = "leave_request_id", nullable = false, updatable = false)
    private UUID leaveRequestId;

    @Column(name = "employee_id", nullable = false, updatable = false)
    private UUID employeeId;

    @Column(name = "leave_type_id", nullable = false, updatable = false)
    private UUID leaveTypeId;

    @Column(name = "start_date", nullable = false)
    private LocalDate startDate;

    @Column(name = "end_date", nullable = false)
    private LocalDate endDate;

    @Column(name = "half_day", nullable = false)
    private boolean halfDay;

    @Column(name = "half_day_side", length = 10)
    private String halfDaySide;

    @Column(name = "total_days", nullable = false, precision = 5, scale = 2)
    private BigDecimal totalDays;

    @Column(name = "reason", nullable = false)
    private String reason;

    @Column(name = "request_status", nullable = false, length = 20)
    private String requestStatus;

    @Column(name = "applied_at", nullable = false)
    private Instant appliedAt;

    @Column(name = "reviewed_by")
    private UUID reviewedBy;

    @Column(name = "reviewed_at")
    private Instant reviewedAt;

    @Column(name = "review_remarks")
    private String reviewRemarks;

    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    @Column(name = "cancelled_by")
    private UUID cancelledBy;

    @Column(name = "cancellation_reason")
    private String cancellationReason;

    @Column(name = "workflow_id")
    private UUID workflowId;

    @Column(name = "current_stage_order")
    private Integer currentStageOrder;

    protected LeaveRequest() {
    }

    public LeaveRequest(
            UUID tenantId,
            UUID employeeId,
            UUID leaveTypeId,
            LocalDate startDate,
            LocalDate endDate,
            boolean halfDay,
            String halfDaySide,
            BigDecimal totalDays,
            String reason,
            UUID actorId) {
        this.leaveRequestId = UUID.randomUUID();
        initializeCommon(tenantId, actorId);
        this.employeeId = employeeId;
        this.leaveTypeId = leaveTypeId;
        this.startDate = startDate;
        this.endDate = endDate;
        this.halfDay = halfDay;
        this.halfDaySide = halfDaySide;
        this.totalDays = totalDays;
        this.reason = reason;
        this.requestStatus = STATUS_PENDING;
        this.appliedAt = Instant.now();
    }

    /**
     * Approval resolves the working dates again, so the stored total can drift
     * when a shift or holiday changes between apply and approve. The approval
     * value is authoritative and overwrites the apply-time snapshot.
     */
    public void assignWorkflow(UUID workflowId, int firstStageOrder, UUID actorId) {
        this.workflowId = workflowId;
        this.currentStageOrder = firstStageOrder;
        touch(actorId);
    }

    public void advanceStage(int stageOrder, UUID actorId) {
        this.currentStageOrder = stageOrder;
        touch(actorId);
    }

    public void clearStage(UUID actorId) {
        this.currentStageOrder = null;
        touch(actorId);
    }

    public void updateTotalDays(BigDecimal totalDays, UUID actorId) {
        this.totalDays = totalDays;
        touch(actorId);
    }

    public void approve(UUID reviewerId, Instant reviewedAt, String reviewRemarks, UUID actorId) {
        this.requestStatus = STATUS_APPROVED;
        this.reviewedBy = reviewerId;
        this.reviewedAt = reviewedAt;
        this.reviewRemarks = reviewRemarks;
        touch(actorId);
    }

    public void reject(UUID reviewerId, Instant reviewedAt, String reviewRemarks, UUID actorId) {
        this.requestStatus = STATUS_REJECTED;
        this.reviewedBy = reviewerId;
        this.reviewedAt = reviewedAt;
        this.reviewRemarks = reviewRemarks;
        touch(actorId);
    }

    public void cancel(UUID cancelledBy, Instant cancelledAt, String reason, UUID actorId) {
        this.requestStatus = STATUS_CANCELLED;
        this.cancelledBy = cancelledBy;
        this.cancelledAt = cancelledAt;
        this.cancellationReason = reason;
        touch(actorId);
    }

    public UUID getLeaveRequestId() {
        return leaveRequestId;
    }

    public UUID getEmployeeId() {
        return employeeId;
    }

    public UUID getLeaveTypeId() {
        return leaveTypeId;
    }

    public LocalDate getStartDate() {
        return startDate;
    }

    public LocalDate getEndDate() {
        return endDate;
    }

    public boolean isHalfDay() {
        return halfDay;
    }

    public String getHalfDaySide() {
        return halfDaySide;
    }

    public BigDecimal getTotalDays() {
        return totalDays;
    }

    public String getReason() {
        return reason;
    }

    public String getRequestStatus() {
        return requestStatus;
    }

    public Instant getAppliedAt() {
        return appliedAt;
    }

    public UUID getReviewedBy() {
        return reviewedBy;
    }

    public Instant getReviewedAt() {
        return reviewedAt;
    }

    public String getReviewRemarks() {
        return reviewRemarks;
    }

    public Instant getCancelledAt() {
        return cancelledAt;
    }

    public UUID getCancelledBy() {
        return cancelledBy;
    }

    public String getCancellationReason() {
        return cancellationReason;
    }

    public UUID getWorkflowId() {
        return workflowId;
    }

    public Integer getCurrentStageOrder() {
        return currentStageOrder;
    }
}
