package com.polar.hrms.org.entity;

import com.polar.hrms.common.persistence.BaseTenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.util.UUID;

@Entity
@Table(name = "org_departments", schema = "polar_org")
public class Department extends BaseTenantEntity {

    @Id
    @Column(name = "department_id", nullable = false, updatable = false)
    private UUID departmentId;

    @Column(name = "department_code", nullable = false, length = 40)
    private String departmentCode;

    @Column(name = "department_name", nullable = false, length = 150)
    private String departmentName;

    @Column(name = "parent_department_id")
    private UUID parentDepartmentId;

    @Column(name = "description")
    private String description;

    protected Department() {
    }

    public Department(
            UUID tenantId,
            String departmentCode,
            String departmentName,
            UUID parentDepartmentId,
            String description,
            UUID actorId) {
        this.departmentId = UUID.randomUUID();
        initializeCommon(tenantId, actorId);
        this.departmentCode = departmentCode;
        this.departmentName = departmentName;
        this.parentDepartmentId = parentDepartmentId;
        this.description = description;
    }

    public void update(
            String departmentCode,
            String departmentName,
            UUID parentDepartmentId,
            String description,
            UUID actorId) {
        this.departmentCode = departmentCode;
        this.departmentName = departmentName;
        this.parentDepartmentId = parentDepartmentId;
        this.description = description;
        touch(actorId);
    }

    public UUID getDepartmentId() {
        return departmentId;
    }

    public String getDepartmentCode() {
        return departmentCode;
    }

    public String getDepartmentName() {
        return departmentName;
    }

    public UUID getParentDepartmentId() {
        return parentDepartmentId;
    }

    public String getDescription() {
        return description;
    }
}
