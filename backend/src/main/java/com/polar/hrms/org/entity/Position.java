package com.polar.hrms.org.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * A budgeted position. Unlike the other organization masters this entity cannot
 * extend {@code BaseTenantEntity}: its business {@code status} is
 * OPEN/FILLED/ON_HOLD, while the common column set uses a numeric status.
 */
@Entity
@Table(name = "org_positions", schema = "polar_org")
public class Position {

    public static final String STATUS_OPEN = "OPEN";
    public static final String STATUS_FILLED = "FILLED";
    public static final String STATUS_ON_HOLD = "ON_HOLD";

    @Id
    @Column(name = "position_id", nullable = false, updatable = false)
    private UUID positionId;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "position_code", nullable = false, length = 40)
    private String positionCode;

    @Column(name = "position_title", nullable = false, length = 150)
    private String positionTitle;

    @Column(name = "job_grade_id")
    private UUID jobGradeId;

    @Column(name = "department_id")
    private UUID departmentId;

    @Column(name = "work_location_id")
    private UUID workLocationId;

    @Column(name = "designation_id")
    private UUID designationId;

    @Column(name = "fte_budget", nullable = false, precision = 4, scale = 2)
    private BigDecimal fteBudget;

    @Column(name = "status", nullable = false, length = 20)
    private String status;

    @Column(name = "incumbent_employee_id")
    private UUID incumbentEmployeeId;

    @Column(name = "description")
    private String description;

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

    protected Position() {
    }

    public Position(UUID tenantId, String positionCode, String positionTitle, UUID jobGradeId,
                    UUID departmentId, UUID workLocationId, UUID designationId,
                    BigDecimal fteBudget, String status, String description, UUID actorId) {
        this.positionId = UUID.randomUUID();
        this.tenantId = tenantId;
        this.positionCode = positionCode;
        this.positionTitle = positionTitle;
        this.jobGradeId = jobGradeId;
        this.departmentId = departmentId;
        this.workLocationId = workLocationId;
        this.designationId = designationId;
        this.fteBudget = fteBudget;
        this.status = status;
        this.description = description;
        this.isActive = true;
        this.isDeleted = false;
        this.createdBy = actorId;
        this.createdAt = Instant.now();
        this.updatedBy = actorId;
        this.updatedAt = this.createdAt;
        this.rowVersion = 1;
    }

    public void update(String positionCode, String positionTitle, UUID jobGradeId,
                       UUID departmentId, UUID workLocationId, UUID designationId,
                       BigDecimal fteBudget, String status, String description, UUID actorId) {
        this.positionCode = positionCode;
        this.positionTitle = positionTitle;
        this.jobGradeId = jobGradeId;
        this.departmentId = departmentId;
        this.workLocationId = workLocationId;
        this.designationId = designationId;
        this.fteBudget = fteBudget;
        this.status = status;
        if (!STATUS_FILLED.equals(status)) {
            this.incumbentEmployeeId = null;
        }
        this.description = description;
        touch(actorId);
    }

    public void fill(UUID employeeId, UUID actorId) {
        this.incumbentEmployeeId = employeeId;
        this.status = STATUS_FILLED;
        this.isActive = true;
        touch(actorId);
    }

    public void vacate(UUID actorId) {
        this.incumbentEmployeeId = null;
        this.status = STATUS_OPEN;
        touch(actorId);
    }

    public void softDelete(UUID actorId) {
        this.isDeleted = true;
        this.isActive = false;
        this.deletedBy = actorId;
        this.deletedAt = Instant.now();
        touch(actorId);
    }

    private void touch(UUID actorId) {
        this.updatedBy = actorId;
        this.updatedAt = Instant.now();
        this.rowVersion = this.rowVersion + 1;
    }

    public UUID getPositionId() {
        return positionId;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public String getPositionCode() {
        return positionCode;
    }

    public String getPositionTitle() {
        return positionTitle;
    }

    public UUID getJobGradeId() {
        return jobGradeId;
    }

    public UUID getDepartmentId() {
        return departmentId;
    }

    public UUID getWorkLocationId() {
        return workLocationId;
    }

    public UUID getDesignationId() {
        return designationId;
    }

    public BigDecimal getFteBudget() {
        return fteBudget;
    }

    public String getStatus() {
        return status;
    }

    public UUID getIncumbentEmployeeId() {
        return incumbentEmployeeId;
    }

    public String getDescription() {
        return description;
    }

    public boolean isActive() {
        return isActive;
    }

    public boolean isDeleted() {
        return isDeleted;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
