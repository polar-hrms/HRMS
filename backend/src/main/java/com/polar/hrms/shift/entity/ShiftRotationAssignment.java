package com.polar.hrms.shift.entity;

import com.polar.hrms.common.persistence.BaseTenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDate;
import java.util.UUID;

/** Effective-dated assignment of one employee to a rotation pattern. */
@Entity
@Table(name = "shift_rotation_assignments", schema = "polar_shift")
public class ShiftRotationAssignment extends BaseTenantEntity {

    @Id
    @Column(name = "rotation_assignment_id", nullable = false, updatable = false)
    private UUID rotationAssignmentId;

    @Column(name = "employee_id", nullable = false, updatable = false)
    private UUID employeeId;

    @Column(name = "rotation_pattern_id", nullable = false, updatable = false)
    private UUID rotationPatternId;

    @Column(name = "pattern_offset", nullable = false)
    private int patternOffset;

    @Column(name = "effective_from", nullable = false)
    private LocalDate effectiveFrom;

    @Column(name = "effective_to")
    private LocalDate effectiveTo;

    @Column(name = "assigned_by", nullable = false, updatable = false)
    private UUID assignedBy;

    @Column(name = "change_reason", length = 500)
    private String changeReason;

    protected ShiftRotationAssignment() {
    }

    public ShiftRotationAssignment(
            UUID tenantId,
            UUID employeeId,
            UUID rotationPatternId,
            int patternOffset,
            LocalDate effectiveFrom,
            LocalDate effectiveTo,
            UUID assignedBy,
            String changeReason) {
        this.rotationAssignmentId = UUID.randomUUID();
        initializeCommon(tenantId, assignedBy);
        this.employeeId = employeeId;
        this.rotationPatternId = rotationPatternId;
        this.patternOffset = patternOffset;
        this.effectiveFrom = effectiveFrom;
        this.effectiveTo = effectiveTo;
        this.assignedBy = assignedBy;
        this.changeReason = changeReason;
    }

    public void endOn(LocalDate effectiveTo, UUID actorId) {
        this.effectiveTo = effectiveTo;
        touch(actorId);
    }

    /** GAP-M7-03: automatic end on employee status change, keeping the reason. */
    public void autoEndOn(LocalDate effectiveTo, String reason, UUID actorId) {
        this.effectiveTo = effectiveTo;
        this.changeReason = reason;
        touch(actorId);
    }

    public UUID getRotationAssignmentId() {
        return rotationAssignmentId;
    }

    public UUID getEmployeeId() {
        return employeeId;
    }

    public UUID getRotationPatternId() {
        return rotationPatternId;
    }

    public int getPatternOffset() {
        return patternOffset;
    }

    public LocalDate getEffectiveFrom() {
        return effectiveFrom;
    }

    public LocalDate getEffectiveTo() {
        return effectiveTo;
    }

    public UUID getAssignedBy() {
        return assignedBy;
    }

    public String getChangeReason() {
        return changeReason;
    }
}
