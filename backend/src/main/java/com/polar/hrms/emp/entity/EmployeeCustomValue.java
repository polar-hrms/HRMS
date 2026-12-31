package com.polar.hrms.emp.entity;

import com.polar.hrms.common.persistence.BaseTenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.util.UUID;

/**
 * GAP-M3-03: one validated custom field value stored against an employee.
 */
@Entity
@Table(name = "emp_employee_custom_values", schema = "polar_emp")
public class EmployeeCustomValue extends BaseTenantEntity {

    @Id
    @Column(name = "custom_value_id", nullable = false, updatable = false)
    private UUID customValueId;

    @Column(name = "employee_id", nullable = false, updatable = false)
    private UUID employeeId;

    @Column(name = "custom_field_id", nullable = false, updatable = false)
    private UUID customFieldId;

    @Column(name = "value")
    private String value;

    protected EmployeeCustomValue() {
    }

    public EmployeeCustomValue(
            UUID tenantId, UUID employeeId, UUID customFieldId, String value, UUID actorId) {
        this.customValueId = UUID.randomUUID();
        initializeCommon(tenantId, actorId);
        this.employeeId = employeeId;
        this.customFieldId = customFieldId;
        this.value = value;
    }

    public void updateValue(String value, UUID actorId) {
        this.value = value;
        touch(actorId);
    }

    public UUID getCustomValueId() {
        return customValueId;
    }

    public UUID getEmployeeId() {
        return employeeId;
    }

    public UUID getCustomFieldId() {
        return customFieldId;
    }

    public String getValue() {
        return value;
    }
}
