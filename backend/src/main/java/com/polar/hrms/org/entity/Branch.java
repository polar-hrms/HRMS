package com.polar.hrms.org.entity;

import com.polar.hrms.common.persistence.BaseTenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.util.UUID;

@Entity
@Table(name = "org_branches", schema = "polar_org")
public class Branch extends BaseTenantEntity {

    @Id
    @Column(name = "branch_id", nullable = false, updatable = false)
    private UUID branchId;

    @Column(name = "branch_code", nullable = false, length = 40)
    private String branchCode;

    @Column(name = "branch_name", nullable = false, length = 150)
    private String branchName;

    @Column(name = "address_line1", length = 200)
    private String addressLine1;

    @Column(name = "address_line2", length = 200)
    private String addressLine2;

    @Column(name = "city", length = 100)
    private String city;

    @Column(name = "state", length = 100)
    private String state;

    @Column(name = "pin_code", length = 10)
    private String pinCode;

    @Column(name = "country", nullable = false, length = 2)
    private String country;

    @Column(name = "timezone", length = 50)
    private String timezone;

    @Column(name = "country_id")
    private UUID countryId;

    @Column(name = "state_id")
    private UUID stateId;

    @Column(name = "city_id")
    private UUID cityId;

    @Column(name = "establishment_type_id")
    private UUID establishmentTypeId;

    @Column(name = "working_conditions", length = 500)
    private String workingConditions;

    @Column(name = "exemption_flags", length = 500)
    private String exemptionFlags;

    protected Branch() {
    }

    public Branch(
            UUID tenantId,
            String branchCode,
            String branchName,
            String addressLine1,
            String addressLine2,
            String city,
            String state,
            String pinCode,
            String country,
            String timezone,
            UUID countryId,
            UUID stateId,
            UUID cityId,
            UUID actorId,
            UUID establishmentTypeId,
            String workingConditions,
            String exemptionFlags) {
        this.branchId = UUID.randomUUID();
        initializeCommon(tenantId, actorId);
        this.branchCode = branchCode;
        this.branchName = branchName;
        this.addressLine1 = addressLine1;
        this.addressLine2 = addressLine2;
        this.city = city;
        this.state = state;
        this.pinCode = pinCode;
        this.country = country;
        this.timezone = timezone;
        this.countryId = countryId;
        this.stateId = stateId;
        this.cityId = cityId;
        this.establishmentTypeId = establishmentTypeId;
        this.workingConditions = workingConditions;
        this.exemptionFlags = exemptionFlags;
    }

    public void update(
            String branchCode,
            String branchName,
            String addressLine1,
            String addressLine2,
            String city,
            String state,
            String pinCode,
            String country,
            String timezone,
            UUID countryId,
            UUID stateId,
            UUID cityId,
            UUID actorId,
            UUID establishmentTypeId,
            String workingConditions,
            String exemptionFlags) {
        this.branchCode = branchCode;
        this.branchName = branchName;
        this.addressLine1 = addressLine1;
        this.addressLine2 = addressLine2;
        this.city = city;
        this.state = state;
        this.pinCode = pinCode;
        this.country = country;
        this.timezone = timezone;
        this.countryId = countryId;
        this.stateId = stateId;
        this.cityId = cityId;
        this.establishmentTypeId = establishmentTypeId;
        this.workingConditions = workingConditions;
        this.exemptionFlags = exemptionFlags;
        touch(actorId);
    }

    public UUID getBranchId() {
        return branchId;
    }

    public String getBranchCode() {
        return branchCode;
    }

    public String getBranchName() {
        return branchName;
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

    public String getTimezone() {
        return timezone;
    }

    public UUID getCountryId() {
        return countryId;
    }

    public UUID getStateId() {
        return stateId;
    }

    public UUID getCityId() {
        return cityId;
    }

    public UUID getEstablishmentTypeId() {
        return establishmentTypeId;
    }

    public String getWorkingConditions() {
        return workingConditions;
    }

    public String getExemptionFlags() {
        return exemptionFlags;
    }
}
