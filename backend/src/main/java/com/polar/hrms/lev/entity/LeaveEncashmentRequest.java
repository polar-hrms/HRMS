package com.polar.hrms.lev.entity;

import com.polar.hrms.common.persistence.BaseTenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** One employee's request to encash leave days. */
@Entity
@Table(name = "lev_leave_encashment_requests", schema = "polar_lev")
public class LeaveEncashmentRequest extends BaseTenantEntity {

    public static final String STATUS_PENDING = "PENDING";
    public static final String STATUS_APPROVED = "APPROVED";
    public static final String STATUS_REJECTED = "REJECTED";
    public static final String STATUS_PROCESSED = "PROCESSED";

    @Id
    @Column(name = "encashment_request_id", nullable = false, updatable = false)
    private UUID encashmentRequestId;

    @Column(name = "employee_id", nullable = false, updatable = false)
    private UUID employeeId;

    @Column(name = "leave_type_id", nullable = false, updatable = false)
    private UUID leaveTypeId;

    @Column(name = "encashment_policy_id")
    private UUID encashmentPolicyId;

    @Column(name = "balance_year", nullable = false)
    private int balanceYear;

    @Column(name = "days_requested", nullable = false, precision = 5, scale = 2)
    private BigDecimal daysRequested;

    @Column(name = "encashment_value", nullable = false, precision = 12, scale = 2)
    private BigDecimal encashmentValue;

    @Column(name = "request_status", nullable = false, length = 20)
    private String requestStatus;

    @Column(name = "requested_at", nullable = false)
    private Instant requestedAt;

    @Column(name = "approved_by")
    private UUID approvedBy;

    @Column(name = "approved_at")
    private Instant approvedAt;

    @Column(name = "processed_by")
    private UUID processedBy;

    @Column(name = "processed_at")
    private Instant processedAt;

    @Column(name = "review_remarks")
    private String reviewRemarks;

    protected LeaveEncashmentRequest() {
    }

    public LeaveEncashmentRequest(
            UUID tenantId,
            UUID employeeId,
            UUID leaveTypeId,
            UUID encashmentPolicyId,
            int balanceYear,
            BigDecimal daysRequested,
            UUID actorId) {
        this.encashmentRequestId = UUID.randomUUID();
        initializeCommon(tenantId, actorId);
        this.employeeId = employeeId;
        this.leaveTypeId = leaveTypeId;
        this.encashmentPolicyId = encashmentPolicyId;
        this.balanceYear = balanceYear;
        this.daysRequested = daysRequested;
        this.encashmentValue = BigDecimal.ZERO;
        this.requestStatus = STATUS_PENDING;
        this.requestedAt = Instant.now();
    }

    public void approve(UUID reviewerId, BigDecimal value, String remarks, UUID actorId) {
        this.requestStatus = STATUS_APPROVED;
        this.approvedBy = reviewerId;
        this.approvedAt = Instant.now();
        this.encashmentValue = value;
        this.reviewRemarks = remarks;
        touch(actorId);
    }

    public void reject(UUID reviewerId, String remarks, UUID actorId) {
        this.requestStatus = STATUS_REJECTED;
        this.approvedBy = reviewerId;
        this.approvedAt = Instant.now();
        this.reviewRemarks = remarks;
        touch(actorId);
    }

    public UUID getEncashmentRequestId() {
        return encashmentRequestId;
    }

    public UUID getEmployeeId() {
        return employeeId;
    }

    public UUID getLeaveTypeId() {
        return leaveTypeId;
    }

    public UUID getEncashmentPolicyId() {
        return encashmentPolicyId;
    }

    public int getBalanceYear() {
        return balanceYear;
    }

    public BigDecimal getDaysRequested() {
        return daysRequested;
    }

    public BigDecimal getEncashmentValue() {
        return encashmentValue;
    }

    public String getRequestStatus() {
        return requestStatus;
    }

    public Instant getRequestedAt() {
        return requestedAt;
    }

    public UUID getApprovedBy() {
        return approvedBy;
    }

    public Instant getApprovedAt() {
        return approvedAt;
    }

    public UUID getProcessedBy() {
        return processedBy;
    }

    public Instant getProcessedAt() {
        return processedAt;
    }

    public String getReviewRemarks() {
        return reviewRemarks;
    }
}
