package com.polar.hrms.emp.entity;

import com.polar.hrms.common.persistence.BaseTenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.util.UUID;

@Entity
@Table(name = "emp_employee_contacts", schema = "polar_emp")
public class EmployeeContact extends BaseTenantEntity {

    public static final String TYPE_PERSONAL_EMAIL = "PERSONAL_EMAIL";
    public static final String TYPE_PERSONAL_PHONE = "PERSONAL_PHONE";
    public static final String TYPE_EMERGENCY = "EMERGENCY";

    @Id
    @Column(name = "employee_contact_id", nullable = false, updatable = false)
    private UUID employeeContactId;

    @Column(name = "employee_id", nullable = false, updatable = false)
    private UUID employeeId;

    @Column(name = "contact_type", nullable = false, length = 20)
    private String contactType;

    @Column(name = "contact_value", nullable = false, length = 255)
    private String contactValue;

    @Column(name = "contact_name", length = 150)
    private String contactName;

    @Column(name = "relationship", length = 50)
    private String relationship;

    protected EmployeeContact() {
    }

    public EmployeeContact(
            UUID tenantId,
            UUID employeeId,
            String contactType,
            String contactValue,
            String contactName,
            String relationship,
            UUID actorId) {
        this.employeeContactId = UUID.randomUUID();
        initializeCommon(tenantId, actorId);
        this.employeeId = employeeId;
        this.contactType = contactType;
        this.contactValue = contactValue;
        this.contactName = contactName;
        this.relationship = relationship;
    }

    public void update(
            String contactType,
            String contactValue,
            String contactName,
            String relationship,
            UUID actorId) {
        this.contactType = contactType;
        this.contactValue = contactValue;
        this.contactName = contactName;
        this.relationship = relationship;
        touch(actorId);
    }

    public UUID getEmployeeContactId() {
        return employeeContactId;
    }

    public UUID getEmployeeId() {
        return employeeId;
    }

    public String getContactType() {
        return contactType;
    }

    public String getContactValue() {
        return contactValue;
    }

    public String getContactName() {
        return contactName;
    }

    public String getRelationship() {
        return relationship;
    }
}
