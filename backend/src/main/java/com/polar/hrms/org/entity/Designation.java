package com.polar.hrms.org.entity;

import com.polar.hrms.common.persistence.BaseTenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.util.UUID;

@Entity
@Table(name = "org_designations", schema = "polar_org")
public class Designation extends BaseTenantEntity {

    @Id
    @Column(name = "designation_id", nullable = false, updatable = false)
    private UUID designationId;

    @Column(name = "designation_code", nullable = false, length = 40)
    private String designationCode;

    @Column(name = "designation_name", nullable = false, length = 150)
    private String designationName;

    @Column(name = "description")
    private String description;

    protected Designation() {
    }

    public Designation(
            UUID tenantId,
            String designationCode,
            String designationName,
            String description,
            UUID actorId) {
        this.designationId = UUID.randomUUID();
        initializeCommon(tenantId, actorId);
        this.designationCode = designationCode;
        this.designationName = designationName;
        this.description = description;
    }

    public void update(
            String designationCode,
            String designationName,
            String description,
            UUID actorId) {
        this.designationCode = designationCode;
        this.designationName = designationName;
        this.description = description;
        touch(actorId);
    }

    public UUID getDesignationId() {
        return designationId;
    }

    public String getDesignationCode() {
        return designationCode;
    }

    public String getDesignationName() {
        return designationName;
    }

    public String getDescription() {
        return description;
    }
}
