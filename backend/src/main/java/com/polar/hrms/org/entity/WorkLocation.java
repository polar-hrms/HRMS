package com.polar.hrms.org.entity;

import com.polar.hrms.common.persistence.BaseTenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.util.UUID;

@Entity
@Table(name = "org_work_locations", schema = "polar_org")
public class WorkLocation extends BaseTenantEntity {

    @Id
    @Column(name = "work_location_id", nullable = false, updatable = false)
    private UUID workLocationId;

    @Column(name = "branch_id", nullable = false)
    private UUID branchId;

    @Column(name = "work_location_code", nullable = false, length = 40)
    private String workLocationCode;

    @Column(name = "work_location_name", nullable = false, length = 150)
    private String workLocationName;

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

    @Column(name = "country_id")
    private UUID countryId;

    @Column(name = "state_id")
    private UUID stateId;

    @Column(name = "city_id")
    private UUID cityId;

    @Column(name = "ip_allowlist", length = 1000)
    private String ipAllowlist;

    protected WorkLocation() {
    }

    public WorkLocation(
            UUID tenantId,
            UUID branchId,
            String workLocationCode,
            String workLocationName,
            String addressLine1,
            String addressLine2,
            String city,
            String state,
            String pinCode,
            UUID countryId,
            UUID stateId,
            UUID cityId,
            String ipAllowlist,
            UUID actorId) {
        this.workLocationId = UUID.randomUUID();
        initializeCommon(tenantId, actorId);
        this.branchId = branchId;
        this.workLocationCode = workLocationCode;
        this.workLocationName = workLocationName;
        this.addressLine1 = addressLine1;
        this.addressLine2 = addressLine2;
        this.city = city;
        this.state = state;
        this.pinCode = pinCode;
        this.countryId = countryId;
        this.stateId = stateId;
        this.cityId = cityId;
        this.ipAllowlist = ipAllowlist;
    }

    public void update(
            UUID branchId,
            String workLocationCode,
            String workLocationName,
            String addressLine1,
            String addressLine2,
            String city,
            String state,
            String pinCode,
            UUID countryId,
            UUID stateId,
            UUID cityId,
            String ipAllowlist,
            UUID actorId) {
        this.branchId = branchId;
        this.workLocationCode = workLocationCode;
        this.workLocationName = workLocationName;
        this.addressLine1 = addressLine1;
        this.addressLine2 = addressLine2;
        this.city = city;
        this.state = state;
        this.pinCode = pinCode;
        this.countryId = countryId;
        this.stateId = stateId;
        this.cityId = cityId;
        this.ipAllowlist = ipAllowlist;
        touch(actorId);
    }

    public UUID getWorkLocationId() {
        return workLocationId;
    }

    public UUID getBranchId() {
        return branchId;
    }

    public String getWorkLocationCode() {
        return workLocationCode;
    }

    public String getWorkLocationName() {
        return workLocationName;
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

    public UUID getCountryId() {
        return countryId;
    }

    public UUID getStateId() {
        return stateId;
    }

    public UUID getCityId() {
        return cityId;
    }

    public String getIpAllowlist() {
        return ipAllowlist;
    }
}
