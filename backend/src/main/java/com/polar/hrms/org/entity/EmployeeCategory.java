package com.polar.hrms.org.entity;

import com.polar.hrms.common.persistence.BaseTenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.util.UUID;

@Entity
@Table(name = "org_employee_categories", schema = "polar_org")
public class EmployeeCategory extends BaseTenantEntity {

    @Id
    @Column(name = "employee_category_id", nullable = false, updatable = false)
    private UUID employeeCategoryId;

    @Column(name = "category_code", nullable = false, length = 40)
    private String categoryCode;

    @Column(name = "category_name", nullable = false, length = 150)
    private String categoryName;

    @Column
    private String description;

    @Column(name = "is_default", nullable = false)
    private boolean isDefault;

    protected EmployeeCategory() {
    }

    public EmployeeCategory(
            UUID tenantId, String categoryCode, String categoryName,
            String description, boolean isDefault, UUID actorId) {
        this.employeeCategoryId = UUID.randomUUID();
        initializeCommon(tenantId, actorId);
        this.categoryCode = categoryCode;
        this.categoryName = categoryName;
        this.description = description;
        this.isDefault = isDefault;
    }

    public void update(String categoryCode, String categoryName, String description,
            boolean isDefault, boolean active, UUID actorId) {
        this.categoryCode = categoryCode;
        this.categoryName = categoryName;
        this.description = description;
        this.isDefault = isDefault;
        changeActive(active, actorId);
    }

    public UUID getEmployeeCategoryId() {
        return employeeCategoryId;
    }

    public String getCategoryCode() {
        return categoryCode;
    }

    public String getCategoryName() {
        return categoryName;
    }

    public String getDescription() {
        return description;
    }

    public boolean isDefault() {
        return isDefault;
    }
}
