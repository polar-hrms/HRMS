package com.polar.hrms.att.entity;

import com.polar.hrms.common.persistence.BaseTenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Employee attendance regularization request. Approval applies the requested
 * times to the attendance record and writes an append-only history row.
 */
@Entity
@Table(name = "att_regularization_requests", schema = "polar_att")
public class AttendanceRegularizationRequest extends BaseTenantEntity {

    public static final String STATUS_PENDING = "PENDING";
    public static final String STATUS_APPROVED = "APPROVED";
    public static final String STATUS_REJECTED = "REJECTED";
    public static final String STATUS_CANCELLED = "CANCELLED";

    @Id
    @Column(name = "regularization_request_id", nullable = false, updatable = false)
    private UUID regularizationRequestId;

    @Column(name = "employee_id", nullable = false, updatable = false)
    private UUID employeeId;

    @Column(name = "attendance_date", nullable = false, updatable = false)
    private LocalDate attendanceDate;

    @Column(name = "requested_check_in_at")
    private Instant requestedCheckInAt;

    @Column(name = "requested_check_out_at")
    private Instant requestedCheckOutAt;

    @Column(name = "request_status", nullable = false, length = 20)
    private String requestStatus;

    @Column(name = "reason", nullable = false)
    private String reason;

    @Column(name = "reviewed_by")
    private UUID reviewedBy;

    @Column(name = "reviewed_at")
    private Instant reviewedAt;

    @Column(name = "review_remarks")
    private String reviewRemarks;

    @Column(name = "attendance_id")
    private UUID attendanceId;

    protected AttendanceRegularizationRequest() {
    }

    public AttendanceRegularizationRequest(
            UUID tenantId,
            UUID employeeId,
            LocalDate attendanceDate,
            Instant requestedCheckInAt,
            Instant requestedCheckOutAt,
            String reason,
            UUID actorId) {
        this.regularizationRequestId = UUID.randomUUID();
        initializeCommon(tenantId, actorId);
        this.employeeId = employeeId;
        this.attendanceDate = attendanceDate;
        this.requestedCheckInAt = requestedCheckInAt;
        this.requestedCheckOutAt = requestedCheckOutAt;
        this.requestStatus = STATUS_PENDING;
        this.reason = reason;
    }

    public void approve(
            UUID attendanceId, UUID reviewerId, String reviewRemarks, UUID actorId) {
        this.requestStatus = STATUS_APPROVED;
        this.attendanceId = attendanceId;
        this.reviewedBy = reviewerId;
        this.reviewedAt = Instant.now();
        this.reviewRemarks = reviewRemarks;
        touch(actorId);
    }

    public void reject(UUID reviewerId, String reviewRemarks, UUID actorId) {
        this.requestStatus = STATUS_REJECTED;
        this.reviewedBy = reviewerId;
        this.reviewedAt = Instant.now();
        this.reviewRemarks = reviewRemarks;
        touch(actorId);
    }

    /**
     * Employee withdrawal while the request is still pending. The request row
     * is its own audit trail, so cancellation does not write attendance
     * history and does not touch the attendance record.
     */
    public void cancel(UUID actorId) {
        this.requestStatus = STATUS_CANCELLED;
        touch(actorId);
    }

    public UUID getRegularizationRequestId() {
        return regularizationRequestId;
    }

    public UUID getEmployeeId() {
        return employeeId;
    }

    public LocalDate getAttendanceDate() {
        return attendanceDate;
    }

    public Instant getRequestedCheckInAt() {
        return requestedCheckInAt;
    }

    public Instant getRequestedCheckOutAt() {
        return requestedCheckOutAt;
    }

    public String getRequestStatus() {
        return requestStatus;
    }

    public String getReason() {
        return reason;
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

    public UUID getAttendanceId() {
        return attendanceId;
    }
}
