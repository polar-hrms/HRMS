package com.polar.hrms.platform.entity;

import com.polar.hrms.common.persistence.SysReferenceEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.util.UUID;

@Entity
@Table(name = "sys_cities", schema = "polar_sys")
public class SysCity extends SysReferenceEntity {

    @Id
    @Column(name = "city_id", nullable = false, updatable = false)
    private UUID cityId;

    @Column(name = "state_id", nullable = false)
    private UUID stateId;

    @Column(name = "name", nullable = false, length = 120)
    private String name;

    @Column(name = "pin_code", length = 10)
    private String pinCode;

    protected SysCity() {
    }

    public SysCity(UUID stateId, String name, String pinCode, UUID actorId) {
        this.cityId = UUID.randomUUID();
        initializeCommon(actorId);
        this.stateId = stateId;
        this.name = name;
        this.pinCode = pinCode;
    }

    public void update(String name, String pinCode, boolean active, UUID actorId) {
        this.name = name;
        this.pinCode = pinCode;
        changeActive(active, actorId);
    }

    public UUID getCityId() {
        return cityId;
    }

    public UUID getStateId() {
        return stateId;
    }

    public String getName() {
        return name;
    }

    public String getPinCode() {
        return pinCode;
    }
}
