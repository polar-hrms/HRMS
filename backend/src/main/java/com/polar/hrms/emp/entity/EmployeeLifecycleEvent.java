package com.polar.hrms.emp.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

/**
 * Append-only lifecycle event. The database trigger rejects UPDATE and DELETE, so
 * this entity exposes no mutators and the reduced common-column set of the other
 * append-only tables.
 */
@Entity
@Table(name = "emp_employee_lifecycle_events", schema = "polar_emp")
public class EmployeeLifecycleEvent {

    public static final String PROBATION_START = "PROBATION_START";
    public static final String PROBATION_END = "PROBATION_END";
    public static final String CONFIRMATION = "CONFIRMATION";

    @Id
    @Column(name = "lifecycle_event_id", nullable = false, updatable = false)
    private UUID lifecycleEventId;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "employee_id", nullable = false, updatable = false)
    private UUID employeeId;

    @Column(name = "event_type", nullable = false, length = 30, updatable = false)
    private String eventType;

    @Column(name = "effective_date", nullable = false, updatable = false)
    private LocalDate effectiveDate;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "old_values", columnDefinition = "jsonb", updatable = false)
    private Map<String, Object> oldValues;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "new_values", columnDefinition = "jsonb", updatable = false)
    private Map<String, Object> newValues;

    @Column(name = "initiated_by", nullable = false, updatable = false)
    private UUID initiatedBy;

    @Column(name = "approved_by", updatable = false)
    private UUID approvedBy;

    @Column(name = "approved_at", updatable = false)
    private Instant approvedAt;

    @Column(name = "workflow_instance_id", updatable = false)
    private UUID workflowInstanceId;

    @Column(name = "remarks")
    private String remarks;

    @Column(name = "created_by", nullable = false, updatable = false)
    private UUID createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "row_version", nullable = false)
    private long rowVersion;

    protected EmployeeLifecycleEvent() {
    }

    public EmployeeLifecycleEvent(UUID tenantId, UUID employeeId, String eventType,
                                  LocalDate effectiveDate, Map<String, Object> oldValues,
                                  Map<String, Object> newValues, UUID initiatedBy,
                                  UUID approvedBy, UUID workflowInstanceId, String remarks) {
        Instant now = Instant.now();
        this.lifecycleEventId = UUID.randomUUID();
        this.tenantId = tenantId;
        this.employeeId = employeeId;
        this.eventType = eventType;
        this.effectiveDate = effectiveDate;
        this.oldValues = oldValues;
        this.newValues = newValues;
        this.initiatedBy = initiatedBy;
        this.approvedBy = approvedBy;
        this.approvedAt = approvedBy == null ? null : now;
        this.workflowInstanceId = workflowInstanceId;
        this.remarks = remarks;
        this.createdBy = initiatedBy;
        this.createdAt = now;
        this.rowVersion = 1;
    }

    public UUID getLifecycleEventId() {
        return lifecycleEventId;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public UUID getEmployeeId() {
        return employeeId;
    }

    public String getEventType() {
        return eventType;
    }

    public LocalDate getEffectiveDate() {
        return effectiveDate;
    }

    public Map<String, Object> getOldValues() {
        return oldValues;
    }

    public Map<String, Object> getNewValues() {
        return newValues;
    }

    public UUID getInitiatedBy() {
        return initiatedBy;
    }

    public UUID getApprovedBy() {
        return approvedBy;
    }

    public Instant getApprovedAt() {
        return approvedAt;
    }

    public UUID getWorkflowInstanceId() {
        return workflowInstanceId;
    }

    public String getRemarks() {
        return remarks;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
