package com.polar.hrms.org.entity;

import com.polar.hrms.common.persistence.BaseTenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.util.UUID;

@Entity
@Table(name = "org_cost_centers", schema = "polar_org")
public class CostCenter extends BaseTenantEntity {

    @Id
    @Column(name = "cost_center_id", nullable = false, updatable = false)
    private UUID costCenterId;

    @Column(name = "cost_center_code", nullable = false, length = 40)
    private String costCenterCode;

    @Column(name = "cost_center_name", nullable = false, length = 150)
    private String costCenterName;

    @Column(name = "parent_cost_center_id")
    private UUID parentCostCenterId;

    @Column(name = "manager_employee_id")
    private UUID managerEmployeeId;

    @Column(name = "description")
    private String description;

    protected CostCenter() {
    }

    public CostCenter(UUID tenantId, String costCenterCode, String costCenterName,
                      UUID parentCostCenterId, UUID managerEmployeeId, String description,
                      UUID actorId) {
        this.costCenterId = UUID.randomUUID();
        initializeCommon(tenantId, actorId);
        this.costCenterCode = costCenterCode;
        this.costCenterName = costCenterName;
        this.parentCostCenterId = parentCostCenterId;
        this.managerEmployeeId = managerEmployeeId;
        this.description = description;
    }

    public void update(String costCenterCode, String costCenterName, UUID parentCostCenterId,
                       UUID managerEmployeeId, String description, UUID actorId) {
        this.costCenterCode = costCenterCode;
        this.costCenterName = costCenterName;
        this.parentCostCenterId = parentCostCenterId;
        this.managerEmployeeId = managerEmployeeId;
        this.description = description;
        touch(actorId);
    }

    public UUID getCostCenterId() {
        return costCenterId;
    }

    public String getCostCenterCode() {
        return costCenterCode;
    }

    public String getCostCenterName() {
        return costCenterName;
    }

    public UUID getParentCostCenterId() {
        return parentCostCenterId;
    }

    public UUID getManagerEmployeeId() {
        return managerEmployeeId;
    }

    public String getDescription() {
        return description;
    }
}
