package com.polar.hrms.emp.entity;

import com.polar.hrms.common.persistence.BaseTenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.util.UUID;

@Entity
@Table(name = "emp_employee_addresses", schema = "polar_emp")
public class EmployeeAddress extends BaseTenantEntity {

    public static final String TYPE_CURRENT = "CURRENT";
    public static final String TYPE_PERMANENT = "PERMANENT";

    @Id
    @Column(name = "employee_address_id", nullable = false, updatable = false)
    private UUID employeeAddressId;

    @Column(name = "employee_id", nullable = false, updatable = false)
    private UUID employeeId;

    @Column(name = "address_type", nullable = false, length = 20)
    private String addressType;

    @Column(name = "address_line1", nullable = false, length = 200)
    private String addressLine1;

    @Column(name = "address_line2", length = 200)
    private String addressLine2;

    @Column(name = "city", nullable = false, length = 100)
    private String city;

    @Column(name = "state", nullable = false, length = 100)
    private String state;

    @Column(name = "pin_code", length = 10)
    private String pinCode;

    @Column(name = "country", nullable = false, length = 2)
    private String country;

    protected EmployeeAddress() {
    }

    public EmployeeAddress(
            UUID tenantId,
            UUID employeeId,
            String addressType,
            String addressLine1,
            String addressLine2,
            String city,
            String state,
            String pinCode,
            String country,
            UUID actorId) {
        this.employeeAddressId = UUID.randomUUID();
        initializeCommon(tenantId, actorId);
        this.employeeId = employeeId;
        this.addressType = addressType;
        this.addressLine1 = addressLine1;
        this.addressLine2 = addressLine2;
        this.city = city;
        this.state = state;
        this.pinCode = pinCode;
        this.country = country;
    }

    public void update(
            String addressType,
            String addressLine1,
            String addressLine2,
            String city,
            String state,
            String pinCode,
            String country,
            UUID actorId) {
        this.addressType = addressType;
        this.addressLine1 = addressLine1;
        this.addressLine2 = addressLine2;
        this.city = city;
        this.state = state;
        this.pinCode = pinCode;
        this.country = country;
        touch(actorId);
    }

    public UUID getEmployeeAddressId() {
        return employeeAddressId;
    }

    public UUID getEmployeeId() {
        return employeeId;
    }

    public String getAddressType() {
        return addressType;
    }

    public String getAddressLine1() {
        return addressLine1;
    }

    public String getAddressLine2() {
        return addressLine2;
    }

    public String getCity() {
        return city;
    }

    public String getState() {
        return state;
    }

    public String getPinCode() {
        return pinCode;
    }

    public String getCountry() {
        return country;
    }
}
