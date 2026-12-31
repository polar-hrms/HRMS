package com.polar.hrms.platform.entity;

import com.polar.hrms.common.persistence.SysReferenceEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.util.Map;
import java.util.UUID;

@Entity
@Table(name = "sys_workflow_steps", schema = "polar_sys")
public class SysWorkflowStep extends SysReferenceEntity {

    @Id
    @Column(name = "step_id", nullable = false, updatable = false)
    private UUID stepId;

    @Column(name = "template_id", nullable = false)
    private UUID templateId;

    @Column(name = "step_order", nullable = false)
    private int stepOrder;

    @Column(name = "step_name", nullable = false, length = 120)
    private String stepName;

    @Column(name = "approver_type", nullable = false, length = 40)
    private String approverType;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "approver_resolver_config", nullable = false)
    private Map<String, Object> approverResolverConfig;

    @Column(name = "is_mandatory", nullable = false)
    private boolean mandatory;

    @Column(name = "escalation_hours")
    private Integer escalationHours;

    protected SysWorkflowStep() {
    }

    public SysWorkflowStep(UUID templateId, int stepOrder, String stepName, String approverType,
                           Map<String, Object> approverResolverConfig, boolean mandatory,
                           Integer escalationHours, UUID actorId) {
        this.stepId = UUID.randomUUID();
        initializeCommon(actorId);
        this.templateId = templateId;
        this.stepOrder = stepOrder;
        this.stepName = stepName;
        this.approverType = approverType;
        this.approverResolverConfig = approverResolverConfig;
        this.mandatory = mandatory;
        this.escalationHours = escalationHours;
    }

    public void update(int stepOrder, String stepName, String approverType,
                       Map<String, Object> approverResolverConfig, boolean mandatory,
                       Integer escalationHours, boolean active, UUID actorId) {
        this.stepOrder = stepOrder;
        this.stepName = stepName;
        this.approverType = approverType;
        this.approverResolverConfig = approverResolverConfig;
        this.mandatory = mandatory;
        this.escalationHours = escalationHours;
        changeActive(active, actorId);
    }

    public UUID getStepId() {
        return stepId;
    }

    public UUID getTemplateId() {
        return templateId;
    }

    public int getStepOrder() {
        return stepOrder;
    }

    public String getStepName() {
        return stepName;
    }

    public String getApproverType() {
        return approverType;
    }

    public Map<String, Object> getApproverResolverConfig() {
        return approverResolverConfig;
    }

    public boolean isMandatory() {
        return mandatory;
    }

    public Integer getEscalationHours() {
        return escalationHours;
    }
}
