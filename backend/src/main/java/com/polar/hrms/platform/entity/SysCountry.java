package com.polar.hrms.platform.entity;

import com.polar.hrms.common.persistence.SysReferenceEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.util.UUID;

@Entity
@Table(name = "sys_countries", schema = "polar_sys")
public class SysCountry extends SysReferenceEntity {

    @Id
    @Column(name = "country_id", nullable = false, updatable = false)
    private UUID countryId;

    @Column(name = "iso_code", nullable = false, length = 2)
    private String isoCode;

    @Column(name = "iso3_code", nullable = false, length = 3)
    private String iso3Code;

    @Column(name = "name", nullable = false, length = 100)
    private String name;

    @Column(name = "is_default", nullable = false)
    private boolean isDefault;

    protected SysCountry() {
    }

    public SysCountry(String isoCode, String iso3Code, String name, UUID actorId) {
        this.countryId = UUID.randomUUID();
        initializeCommon(actorId);
        this.isoCode = isoCode;
        this.iso3Code = iso3Code;
        this.name = name;
        this.isDefault = false;
    }

    public void update(String isoCode, String iso3Code, String name, boolean active, UUID actorId) {
        this.isoCode = isoCode;
        this.iso3Code = iso3Code;
        this.name = name;
        changeActive(active, actorId);
    }

    public void markDefault(UUID actorId) {
        this.isDefault = true;
        touch(actorId);
    }

    public void clearDefault(UUID actorId) {
        this.isDefault = false;
        touch(actorId);
    }

    public UUID getCountryId() {
        return countryId;
    }

    public String getIsoCode() {
        return isoCode;
    }

    public String getIso3Code() {
        return iso3Code;
    }

    public String getName() {
        return name;
    }

    public boolean isDefault() {
        return isDefault;
    }
}
