package com.polar.hrms.platform.entity;

import com.polar.hrms.common.persistence.CodedMasterEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.util.UUID;

@Entity
@Table(name = "sys_employment_types", schema = "polar_sys")
public class SysEmploymentType extends CodedMasterEntity {

    @Id
    @Column(name = "employment_type_id", nullable = false, updatable = false)
    private UUID employmentTypeId;

    @Column(name = "description", length = 255)
    private String description;

    protected SysEmploymentType() {
    }

    public SysEmploymentType(String code, String name, String description, int sortOrder, UUID actorId) {
        this.employmentTypeId = UUID.randomUUID();
        initializeCoded(code, name, sortOrder, actorId);
        this.description = description;
    }

    public void update(String code, String name, String description, int sortOrder, boolean active, UUID actorId) {
        updateCoded(code, name, sortOrder, active, actorId);
        this.description = description;
    }

    public UUID getEmploymentTypeId() {
        return employmentTypeId;
    }

    public String getDescription() {
        return description;
    }
}
