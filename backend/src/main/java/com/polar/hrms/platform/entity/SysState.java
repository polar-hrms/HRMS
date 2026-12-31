package com.polar.hrms.platform.entity;

import com.polar.hrms.common.persistence.SysReferenceEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.util.UUID;

@Entity
@Table(name = "sys_states", schema = "polar_sys")
public class SysState extends SysReferenceEntity {

    @Id
    @Column(name = "state_id", nullable = false, updatable = false)
    private UUID stateId;

    @Column(name = "country_id", nullable = false)
    private UUID countryId;

    @Column(name = "code", nullable = false, length = 10)
    private String code;

    @Column(name = "name", nullable = false, length = 120)
    private String name;

    @Column(name = "state_type", nullable = false, length = 20)
    private String stateType;

    protected SysState() {
    }

    public SysState(UUID countryId, String code, String name, String stateType, UUID actorId) {
        this.stateId = UUID.randomUUID();
        initializeCommon(actorId);
        this.countryId = countryId;
        this.code = code;
        this.name = name;
        this.stateType = stateType;
    }

    public void update(String code, String name, String stateType, boolean active, UUID actorId) {
        this.code = code;
        this.name = name;
        this.stateType = stateType;
        changeActive(active, actorId);
    }

    public UUID getStateId() {
        return stateId;
    }

    public UUID getCountryId() {
        return countryId;
    }

    public String getCode() {
        return code;
    }

    public String getName() {
        return name;
    }

    public String getStateType() {
        return stateType;
    }
}
