package com.polar.hrms.att.entity;

import com.polar.hrms.common.persistence.BaseTenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** One calculated overtime entry for an employee and attendance date. */
@Entity
@Table(name = "att_overtime_entries", schema = "polar_att")
public class OvertimeEntry extends BaseTenantEntity {

    public static final String STATUS_PENDING = "PENDING";
    public static final String STATUS_APPROVED = "APPROVED";
    public static final String STATUS_REJECTED = "REJECTED";

    public static final String TYPE_WEEKDAY = "WEEKDAY";
    public static final String TYPE_WEEKEND = "WEEKEND";
    public static final String TYPE_HOLIDAY = "HOLIDAY";

    @Id
    @Column(name = "overtime_entry_id", nullable = false, updatable = false)
    private UUID overtimeEntryId;

    @Column(name = "employee_id", nullable = false, updatable = false)
    private UUID employeeId;

    @Column(name = "attendance_id", updatable = false)
    private UUID attendanceId;

    @Column(name = "attendance_date", nullable = false, updatable = false)
    private LocalDate attendanceDate;

    @Column(name = "overtime_policy_id", updatable = false)
    private UUID overtimePolicyId;

    @Column(name = "ot_minutes", nullable = false)
    private int otMinutes;

    @Column(name = "ot_type", nullable = false, length = 20)
    private String otType;

    @Column(name = "multiplier", nullable = false, precision = 4, scale = 2)
    private BigDecimal multiplier;

    @Column(name = "approval_status", nullable = false, length = 20)
    private String approvalStatus;

    @Column(name = "approved_by")
    private UUID approvedBy;

    @Column(name = "approved_at")
    private Instant approvedAt;

    @Column(name = "rejection_reason")
    private String rejectionReason;

    @Column(name = "calculated_at", nullable = false)
    private Instant calculatedAt;

    protected OvertimeEntry() {
    }

    public OvertimeEntry(
            UUID tenantId,
            UUID employeeId,
            UUID attendanceId,
            LocalDate attendanceDate,
            UUID overtimePolicyId,
            int otMinutes,
            String otType,
            BigDecimal multiplier,
            boolean approvalRequired,
            UUID actorId) {
        this.overtimeEntryId = UUID.randomUUID();
        initializeCommon(tenantId, actorId);
        this.employeeId = employeeId;
        this.attendanceId = attendanceId;
        this.attendanceDate = attendanceDate;
        this.overtimePolicyId = overtimePolicyId;
        this.otMinutes = otMinutes;
        this.otType = otType;
        this.multiplier = multiplier;
        this.approvalStatus = approvalRequired ? STATUS_PENDING : STATUS_APPROVED;
        if (!approvalRequired) {
            this.approvedBy = actorId;
            this.approvedAt = Instant.now();
        }
        this.calculatedAt = Instant.now();
    }

    public void approve(UUID reviewerId, UUID actorId) {
        this.approvalStatus = STATUS_APPROVED;
        this.approvedBy = reviewerId;
        this.approvedAt = Instant.now();
        this.rejectionReason = null;
        touch(actorId);
    }

    public void reject(UUID reviewerId, String reason, UUID actorId) {
        this.approvalStatus = STATUS_REJECTED;
        this.approvedBy = reviewerId;
        this.approvedAt = Instant.now();
        this.rejectionReason = reason;
        touch(actorId);
    }

    public UUID getOvertimeEntryId() {
        return overtimeEntryId;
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

    public UUID getOvertimePolicyId() {
        return overtimePolicyId;
    }

    public int getOtMinutes() {
        return otMinutes;
    }

    public String getOtType() {
        return otType;
    }

    public BigDecimal getMultiplier() {
        return multiplier;
    }

    public String getApprovalStatus() {
        return approvalStatus;
    }

    public UUID getApprovedBy() {
        return approvedBy;
    }

    public Instant getApprovedAt() {
        return approvedAt;
    }

    public String getRejectionReason() {
        return rejectionReason;
    }

    public Instant getCalculatedAt() {
        return calculatedAt;
    }
}
