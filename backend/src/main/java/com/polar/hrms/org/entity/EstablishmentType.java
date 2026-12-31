package com.polar.hrms.org.entity;

import com.polar.hrms.common.persistence.BaseTenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.util.UUID;

@Entity
@Table(name = "org_establishment_types", schema = "polar_org")
public class EstablishmentType extends BaseTenantEntity {

    @Id
    @Column(name = "establishment_type_id", nullable = false, updatable = false)
    private UUID establishmentTypeId;

    @Column(name = "type_code", nullable = false, length = 40)
    private String typeCode;

    @Column(name = "type_name", nullable = false, length = 150)
    private String typeName;

    @Column
    private String description;

    protected EstablishmentType() {
    }

    public EstablishmentType(
            UUID tenantId, String typeCode, String typeName,
            String description, UUID actorId) {
        this.establishmentTypeId = UUID.randomUUID();
        initializeCommon(tenantId, actorId);
        this.typeCode = typeCode;
        this.typeName = typeName;
        this.description = description;
    }

    public void update(String typeCode, String typeName, String description,
            boolean active, UUID actorId) {
        this.typeCode = typeCode;
        this.typeName = typeName;
        this.description = description;
        changeActive(active, actorId);
    }

    public UUID getEstablishmentTypeId() {
        return establishmentTypeId;
    }

    public String getTypeCode() {
        return typeCode;
    }

    public String getTypeName() {
        return typeName;
    }

    public String getDescription() {
        return description;
    }
}
