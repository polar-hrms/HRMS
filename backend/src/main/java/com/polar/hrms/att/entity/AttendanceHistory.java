package com.polar.hrms.att.entity;

import tools.jackson.databind.JsonNode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.UUID;

/**
 * Append-only attendance change history (D-37).
 *
 * <p>One row is written for every attendance mutation inside the same
 * transaction as the record change. History rows have no updated/deleted
 * columns; a database trigger rejects UPDATE and DELETE.</p>
 */
@Entity
@Table(name = "att_attendance_history", schema = "polar_att")
public class AttendanceHistory {

    public static final String CHANGE_CHECK_IN = "CHECK_IN";
    public static final String CHANGE_CHECK_OUT = "CHECK_OUT";
    public static final String CHANGE_HR_ENTRY = "HR_ENTRY";
    public static final String CHANGE_HR_CORRECTION = "HR_CORRECTION";
    public static final String CHANGE_REGULARIZATION_APPROVED = "REGULARIZATION_APPROVED";
    public static final String CHANGE_LEAVE_APPROVED = "LEAVE_APPROVED";
    public static final String CHANGE_LEAVE_CANCELLED = "LEAVE_CANCELLED";

    @Id
    @Column(name = "attendance_history_id", nullable = false, updatable = false)
    private UUID attendanceHistoryId;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "attendance_id", nullable = false, updatable = false)
    private UUID attendanceId;

    @Column(name = "change_type", nullable = false, length = 40, updatable = false)
    private String changeType;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "old_value", columnDefinition = "jsonb", updatable = false)
    private JsonNode oldValue;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "new_value", columnDefinition = "jsonb", updatable = false)
    private JsonNode newValue;

    @Column(name = "effective_from", nullable = false, updatable = false)
    private Instant effectiveFrom;

    @Column(name = "changed_by", nullable = false, updatable = false)
    private UUID changedBy;

    @Column(name = "change_reason", updatable = false)
    private String changeReason;

    @Column(name = "created_by", nullable = false, updatable = false)
    private UUID createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "row_version", nullable = false, updatable = false)
    private long rowVersion;

    @Column(name = "remarks", updatable = false)
    private String remarks;

    protected AttendanceHistory() {
    }

    public AttendanceHistory(
            UUID tenantId,
            UUID attendanceId,
            String changeType,
            JsonNode oldValue,
            JsonNode newValue,
            Instant effectiveFrom,
            UUID changedBy,
            String changeReason) {
        this.attendanceHistoryId = UUID.randomUUID();
        this.tenantId = tenantId;
        this.attendanceId = attendanceId;
        this.changeType = changeType;
        this.oldValue = oldValue;
        this.newValue = newValue;
        this.effectiveFrom = effectiveFrom == null ? Instant.now() : effectiveFrom;
        this.changedBy = changedBy;
        this.changeReason = changeReason;
        this.createdBy = changedBy;
        this.createdAt = Instant.now();
        this.rowVersion = 1;
    }

    public UUID getAttendanceHistoryId() {
        return attendanceHistoryId;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public UUID getAttendanceId() {
        return attendanceId;
    }

    public String getChangeType() {
        return changeType;
    }

    public JsonNode getOldValue() {
        return oldValue;
    }

    public JsonNode getNewValue() {
        return newValue;
    }

    public Instant getEffectiveFrom() {
        return effectiveFrom;
    }

    public UUID getChangedBy() {
        return changedBy;
    }

    public String getChangeReason() {
        return changeReason;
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
