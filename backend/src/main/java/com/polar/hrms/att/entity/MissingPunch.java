package com.polar.hrms.att.entity;

import com.polar.hrms.common.persistence.BaseTenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** One scheduler-detected missing check-in or check-out. */
@Entity
@Table(name = "att_missing_punches", schema = "polar_att")
public class MissingPunch extends BaseTenantEntity {

    public static final String STATUS_AUTO_DETECTED = "AUTO_DETECTED";
    public static final String STATUS_REGULARIZED = "REGULARIZED";
    public static final String STATUS_IGNORED = "IGNORED";

    @Id
    @Column(name = "missing_punch_id", nullable = false, updatable = false)
    private UUID missingPunchId;

    @Column(name = "employee_id", nullable = false, updatable = false)
    private UUID employeeId;

    @Column(name = "attendance_id", updatable = false)
    private UUID attendanceId;

    @Column(name = "attendance_date", nullable = false, updatable = false)
    private LocalDate attendanceDate;

    @Column(name = "expected_check_in_at")
    private Instant expectedCheckInAt;

    @Column(name = "expected_check_out_at")
    private Instant expectedCheckOutAt;

    @Column(name = "actual_check_in_at")
    private Instant actualCheckInAt;

    @Column(name = "actual_check_out_at")
    private Instant actualCheckOutAt;

    @Column(name = "gap_in_minutes")
    private Integer gapInMinutes;

    @Column(name = "gap_out_minutes")
    private Integer gapOutMinutes;

    @Column(name = "punch_status", nullable = false, length = 20)
    private String punchStatus;

    @Column(name = "detected_at", nullable = false)
    private Instant detectedAt;

    @Column(name = "regularization_request_id")
    private UUID regularizationRequestId;

    @Column(name = "resolved_by")
    private UUID resolvedBy;

    @Column(name = "resolved_at")
    private Instant resolvedAt;

    protected MissingPunch() {
    }

    public MissingPunch(
            UUID tenantId,
            UUID employeeId,
            UUID attendanceId,
            LocalDate attendanceDate,
            Instant expectedCheckInAt,
            Instant expectedCheckOutAt,
            Instant actualCheckInAt,
            Instant actualCheckOutAt,
            UUID actorId) {
        this.missingPunchId = UUID.randomUUID();
        initializeCommon(tenantId, actorId);
        this.employeeId = employeeId;
        this.attendanceId = attendanceId;
        this.attendanceDate = attendanceDate;
        this.expectedCheckInAt = expectedCheckInAt;
        this.expectedCheckOutAt = expectedCheckOutAt;
        this.actualCheckInAt = actualCheckInAt;
        this.actualCheckOutAt = actualCheckOutAt;
        this.gapInMinutes = actualCheckInAt == null && expectedCheckInAt != null
                ? 1 : null;
        this.gapOutMinutes = actualCheckOutAt == null && expectedCheckOutAt != null
                ? 1 : null;
        this.punchStatus = STATUS_AUTO_DETECTED;
        this.detectedAt = Instant.now();
    }

    public void regularize(UUID regularizationRequestId, UUID actorId) {
        this.punchStatus = STATUS_REGULARIZED;
        this.regularizationRequestId = regularizationRequestId;
        this.resolvedBy = actorId;
        this.resolvedAt = Instant.now();
        touch(actorId);
    }

    public void ignore(UUID actorId, String reason) {
        this.punchStatus = STATUS_IGNORED;
        this.resolvedBy = actorId;
        this.resolvedAt = Instant.now();
        setRemarks(reason);
        touch(actorId);
    }

    public UUID getMissingPunchId() {
        return missingPunchId;
    }

    public UUID getEmployeeId() {
        return employeeId;
    }

    public UUID getAttendanceId() {
        return attendanceId;
    }

    public LocalDate getAttendanceDate() {
        return attendanceDate;
    }

    public Instant getExpectedCheckInAt() {
        return expectedCheckInAt;
    }

    public Instant getExpectedCheckOutAt() {
        return expectedCheckOutAt;
    }

    public Instant getActualCheckInAt() {
        return actualCheckInAt;
    }

    public Instant getActualCheckOutAt() {
        return actualCheckOutAt;
    }

    public Integer getGapInMinutes() {
        return gapInMinutes;
    }

    public Integer getGapOutMinutes() {
        return gapOutMinutes;
    }

    public String getPunchStatus() {
        return punchStatus;
    }

    public Instant getDetectedAt() {
        return detectedAt;
    }

    public UUID getRegularizationRequestId() {
        return regularizationRequestId;
    }

    public UUID getResolvedBy() {
        return resolvedBy;
    }

    public Instant getResolvedAt() {
        return resolvedAt;
    }
}
