package com.polar.hrms.lev.entity;

import com.polar.hrms.common.persistence.BaseTenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDate;
import java.time.Instant;
import java.util.UUID;

/**
 * GAP-M6-04: time-boxed delegation of leave approval authority from one
 * employee (the delegator, normally the reporting manager) to another active
 * employee who already holds the approval permission.
 */
@Entity
@Table(name = "lev_approval_delegations", schema = "polar_lev")
public class LeaveApprovalDelegation extends BaseTenantEntity {

    @Id
    @Column(name = "delegation_id", nullable = false, updatable = false)
    private UUID delegationId;

    @Column(name = "delegator_employee_id", nullable = false, updatable = false)
    private UUID delegatorEmployeeId;

    @Column(name = "delegate_employee_id", nullable = false, updatable = false)
    private UUID delegateEmployeeId;

    @Column(name = "permission", nullable = false, length = 60)
    private String permission;

    @Column(name = "start_date", nullable = false)
    private LocalDate startDate;

    @Column(name = "end_date", nullable = false)
    private LocalDate endDate;

    @Column(name = "reason", length = 500)
    private String reason;

    protected LeaveApprovalDelegation() {
    }

    public LeaveApprovalDelegation(
            UUID tenantId,
            UUID delegatorEmployeeId,
            UUID delegateEmployeeId,
            String permission,
            LocalDate startDate,
            LocalDate endDate,
            String reason,
            UUID actorId) {
        this.delegationId = UUID.randomUUID();
        initializeCommon(tenantId, actorId);
        this.delegatorEmployeeId = delegatorEmployeeId;
        this.delegateEmployeeId = delegateEmployeeId;
        this.permission = permission;
        this.startDate = startDate;
        this.endDate = endDate;
        this.reason = reason;
    }

    public void revoke(UUID actorId) {
        changeActive(false, actorId);
    }

    public boolean covers(LocalDate date) {
        return isActive() && !isDeleted()
                && startDate != null && endDate != null
                && !date.isBefore(startDate) && !date.isAfter(endDate);
    }

    public UUID getDelegationId() {
        return delegationId;
    }

    public UUID getDelegatorEmployeeId() {
        return delegatorEmployeeId;
    }

    public UUID getDelegateEmployeeId() {
        return delegateEmployeeId;
    }

    public String getPermission() {
        return permission;
    }

    public LocalDate getStartDate() {
        return startDate;
    }

    public LocalDate getEndDate() {
        return endDate;
    }

    public String getReason() {
        return reason;
    }

    public Instant getCreatedAtValue() {
        return getCreatedAt();
    }
}
