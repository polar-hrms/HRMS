package com.polar.hrms.org.entity;

import com.polar.hrms.common.persistence.BaseTenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.util.UUID;

@Entity
@Table(name = "org_divisions", schema = "polar_org")
public class Division extends BaseTenantEntity {

    @Id
    @Column(name = "division_id", nullable = false, updatable = false)
    private UUID divisionId;

    @Column(name = "division_code", nullable = false, length = 40)
    private String divisionCode;

    @Column(name = "division_name", nullable = false, length = 150)
    private String divisionName;

    @Column(name = "head_employee_id")
    private UUID headEmployeeId;

    @Column(name = "description")
    private String description;

    protected Division() {
    }

    public Division(UUID tenantId, String divisionCode, String divisionName,
                    UUID headEmployeeId, String description, UUID actorId) {
        this.divisionId = UUID.randomUUID();
        initializeCommon(tenantId, actorId);
        this.divisionCode = divisionCode;
        this.divisionName = divisionName;
        this.headEmployeeId = headEmployeeId;
        this.description = description;
    }

    public void update(String divisionCode, String divisionName, UUID headEmployeeId,
                       String description, UUID actorId) {
        this.divisionCode = divisionCode;
        this.divisionName = divisionName;
        this.headEmployeeId = headEmployeeId;
        this.description = description;
        touch(actorId);
    }

    public UUID getDivisionId() {
        return divisionId;
    }

    public String getDivisionCode() {
        return divisionCode;
    }

    public String getDivisionName() {
        return divisionName;
    }

    public UUID getHeadEmployeeId() {
        return headEmployeeId;
    }

    public String getDescription() {
        return description;
    }
}
