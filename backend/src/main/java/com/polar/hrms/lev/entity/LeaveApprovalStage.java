package com.polar.hrms.lev.entity;

import tools.jackson.databind.JsonNode;
import com.polar.hrms.common.persistence.BaseTenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.util.UUID;

/**
 * One approval stage. Stages with the same stageOrder are evaluated as a
 * parallel group; a higher stageOrder is reached only after the group is done.
 */
@Entity
@Table(name = "lev_leave_approval_stages", schema = "polar_lev")
public class LeaveApprovalStage extends BaseTenantEntity {

    public static final String APPROVER_MANAGER = "MANAGER";
    public static final String APPROVER_SKIP_LEVEL = "SKIP_LEVEL";
    public static final String APPROVER_HR = "HR";
    public static final String APPROVER_DESIGNATION = "DESIGNATION";
    public static final String APPROVER_USER_GROUP = "USER_GROUP";
    public static final String APPROVER_TEAM_LEAD = "TEAM_LEAD";

    @Id
    @Column(name = "stage_id", nullable = false, updatable = false)
    private UUID stageId;

    @Column(name = "workflow_id", nullable = false, updatable = false)
    private UUID workflowId;

    @Column(name = "stage_order", nullable = false)
    private int stageOrder;

    @Column(name = "stage_name", nullable = false, length = 120)
    private String stageName;

    @Column(name = "approver_type", nullable = false, length = 20)
    private String approverType;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "approver_config", nullable = false, columnDefinition = "jsonb")
    private JsonNode approverConfig;

    @Column(name = "is_mandatory", nullable = false)
    private boolean mandatory;

    @Column(name = "escalation_hours")
    private Integer escalationHours;

    @Column(name = "auto_approve_on_escalation", nullable = false)
    private boolean autoApproveOnEscalation;

    protected LeaveApprovalStage() {
    }

    public LeaveApprovalStage(
            UUID tenantId,
            UUID workflowId,
            int stageOrder,
            String stageName,
            String approverType,
            JsonNode approverConfig,
            boolean mandatory,
            Integer escalationHours,
            boolean autoApproveOnEscalation,
            UUID actorId) {
        this.stageId = UUID.randomUUID();
        initializeCommon(tenantId, actorId);
        this.workflowId = workflowId;
        this.stageOrder = stageOrder;
        this.stageName = stageName;
        this.approverType = approverType;
        this.approverConfig = approverConfig;
        this.mandatory = mandatory;
        this.escalationHours = escalationHours;
        this.autoApproveOnEscalation = autoApproveOnEscalation;
    }

    public UUID getStageId() {
        return stageId;
    }

    public UUID getWorkflowId() {
        return workflowId;
    }

    public int getStageOrder() {
        return stageOrder;
    }

    public String getStageName() {
        return stageName;
    }

    public String getApproverType() {
        return approverType;
    }

    public JsonNode getApproverConfig() {
        return approverConfig;
    }

    public boolean isMandatory() {
        return mandatory;
    }

    public Integer getEscalationHours() {
        return escalationHours;
    }

    public boolean isAutoApproveOnEscalation() {
        return autoApproveOnEscalation;
    }
}
