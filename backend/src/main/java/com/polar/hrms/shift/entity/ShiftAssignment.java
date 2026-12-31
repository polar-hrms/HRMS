package com.polar.hrms.shift.entity;

import com.polar.hrms.common.persistence.BaseTenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDate;
import java.util.UUID;

/**
 * Effective-dated assignment of one shift to one employee. Overlap prevention
 * is enforced by the database exclusion constraint; the service translates the
 * resulting SQLState 23P01 into {@code SHIFT_ASSIGNMENT_OVERLAP}.
 */
@Entity
@Table(name = "shift_assignments", schema = "polar_shift")
public class ShiftAssignment extends BaseTenantEntity {

    @Id
    @Column(name = "shift_assignment_id", nullable = false, updatable = false)
    private UUID shiftAssignmentId;

    @Column(name = "employee_id", nullable = false, updatable = false)
    private UUID employeeId;

    @Column(name = "shift_id", nullable = false, updatable = false)
    private UUID shiftId;

    @Column(name = "effective_from", nullable = false)
    private LocalDate effectiveFrom;

    @Column(name = "effective_to")
    private LocalDate effectiveTo;

    @Column(name = "assigned_by", nullable = false, updatable = false)
    private UUID assignedBy;

    @Column(name = "change_reason", length = 500)
    private String changeReason;

    protected ShiftAssignment() {
    }

    public ShiftAssignment(
            UUID tenantId,
            UUID employeeId,
            UUID shiftId,
            LocalDate effectiveFrom,
            LocalDate effectiveTo,
            UUID assignedBy,
            String changeReason) {
        this.shiftAssignmentId = UUID.randomUUID();
        initializeCommon(tenantId, assignedBy);
        this.employeeId = employeeId;
        this.shiftId = shiftId;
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

    public UUID getShiftAssignmentId() {
        return shiftAssignmentId;
    }

    public UUID getEmployeeId() {
        return employeeId;
    }

    public UUID getShiftId() {
        return shiftId;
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
