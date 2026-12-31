package com.polar.hrms.lev.entity;

import com.polar.hrms.common.persistence.BaseTenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.util.UUID;

/** Binds one leave policy to an ordered multi-stage approval workflow. */
@Entity
@Table(name = "lev_leave_approval_workflows", schema = "polar_lev")
public class LeaveApprovalWorkflow extends BaseTenantEntity {

    @Id
    @Column(name = "workflow_id", nullable = false, updatable = false)
    private UUID workflowId;

    @Column(name = "leave_policy_id", nullable = false, updatable = false)
    private UUID leavePolicyId;

    @Column(name = "workflow_template_id", nullable = false)
    private UUID workflowTemplateId;

    @Column(name = "version", nullable = false)
    private int version;

    protected LeaveApprovalWorkflow() {
    }

    public LeaveApprovalWorkflow(
            UUID tenantId,
            UUID leavePolicyId,
            UUID workflowTemplateId,
            UUID actorId) {
        this(tenantId, leavePolicyId, workflowTemplateId, 1, actorId);
    }

    public LeaveApprovalWorkflow(
            UUID tenantId,
            UUID leavePolicyId,
            UUID workflowTemplateId,
            int version,
            UUID actorId) {
        this.workflowId = UUID.randomUUID();
        initializeCommon(tenantId, actorId);
        this.leavePolicyId = leavePolicyId;
        this.workflowTemplateId = workflowTemplateId;
        this.version = Math.max(1, version);
    }

    public UUID getWorkflowId() {
        return workflowId;
    }

    public UUID getLeavePolicyId() {
        return leavePolicyId;
    }

    public UUID getWorkflowTemplateId() {
        return workflowTemplateId;
    }

    public int getVersion() {
        return version;
    }
}
