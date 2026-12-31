package com.polar.hrms.emp.entity;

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
 * Append-only employee change history.
 *
 * <p>One row is written for each changed employment field inside the same
 * transaction as the employee update. History rows have no updated/deleted
 * columns; a database trigger rejects UPDATE and DELETE.</p>
 */
@Entity
@Table(name = "emp_employee_history", schema = "polar_emp")
public class EmployeeHistory {

    public static final String CHANGE_EMPLOYMENT_STATUS = "EMPLOYMENT_STATUS";
    public static final String CHANGE_DEPARTMENT = "DEPARTMENT";
    public static final String CHANGE_DESIGNATION = "DESIGNATION";
    public static final String CHANGE_REPORTING_MANAGER = "REPORTING_MANAGER";
    public static final String CHANGE_WORK_LOCATION = "WORK_LOCATION";
    public static final String CHANGE_EMPLOYMENT_TYPE = "EMPLOYMENT_TYPE";

    @Id
    @Column(name = "employee_history_id", nullable = false, updatable = false)
    private UUID employeeHistoryId;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "employee_id", nullable = false, updatable = false)
    private UUID employeeId;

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

    protected EmployeeHistory() {
    }

    public EmployeeHistory(
            UUID tenantId,
            UUID employeeId,
            String changeType,
            JsonNode oldValue,
            JsonNode newValue,
            Instant effectiveFrom,
            UUID changedBy,
            String changeReason) {
        this.employeeHistoryId = UUID.randomUUID();
        this.tenantId = tenantId;
        this.employeeId = employeeId;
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

    public UUID getEmployeeHistoryId() {
        return employeeHistoryId;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public UUID getEmployeeId() {
        return employeeId;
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
