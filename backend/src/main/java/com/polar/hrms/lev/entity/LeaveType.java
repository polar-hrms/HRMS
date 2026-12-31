package com.polar.hrms.lev.entity;

import com.polar.hrms.common.persistence.BaseTenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.util.UUID;

/**
 * Tenant-configurable leave category. The code is unique per tenant while the
 * row is not soft-deleted.
 */
@Entity
@Table(name = "lev_leave_types", schema = "polar_lev")
public class LeaveType extends BaseTenantEntity {

    @Id
    @Column(name = "leave_type_id", nullable = false, updatable = false)
    private UUID leaveTypeId;

    @Column(name = "leave_type_code", nullable = false, length = 40)
    private String leaveTypeCode;

    @Column(name = "leave_type_name", nullable = false, length = 100)
    private String leaveTypeName;

    @Column(name = "is_paid", nullable = false)
    private boolean paid;

    @Column(name = "description")
    private String description;

    protected LeaveType() {
    }

    public LeaveType(
            UUID tenantId,
            String leaveTypeCode,
            String leaveTypeName,
            boolean paid,
            String description,
            UUID actorId) {
        this.leaveTypeId = UUID.randomUUID();
        initializeCommon(tenantId, actorId);
        this.leaveTypeCode = leaveTypeCode;
        this.leaveTypeName = leaveTypeName;
        this.paid = paid;
        this.description = description;
    }

    public void update(
            String leaveTypeCode,
            String leaveTypeName,
            boolean paid,
            String description,
            boolean active,
            UUID actorId) {
        this.leaveTypeCode = leaveTypeCode;
        this.leaveTypeName = leaveTypeName;
        this.paid = paid;
        this.description = description;
        changeActive(active, actorId);
    }

    public UUID getLeaveTypeId() {
        return leaveTypeId;
    }

    public String getLeaveTypeCode() {
        return leaveTypeCode;
    }

    public String getLeaveTypeName() {
        return leaveTypeName;
    }

    public boolean isPaid() {
        return paid;
    }

    public String getDescription() {
        return description;
    }
}
