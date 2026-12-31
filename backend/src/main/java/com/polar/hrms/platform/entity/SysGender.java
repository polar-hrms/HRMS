package com.polar.hrms.platform.entity;

import com.polar.hrms.common.persistence.CodedMasterEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.util.UUID;

@Entity
@Table(name = "sys_genders", schema = "polar_sys")
public class SysGender extends CodedMasterEntity {

    @Id
    @Column(name = "gender_id", nullable = false, updatable = false)
    private UUID genderId;

    protected SysGender() {
    }

    public SysGender(String code, String name, int sortOrder, UUID actorId) {
        this.genderId = UUID.randomUUID();
        initializeCoded(code, name, sortOrder, actorId);
    }

    public void update(String code, String name, int sortOrder, boolean active, UUID actorId) {
        updateCoded(code, name, sortOrder, active, actorId);
    }

    public UUID getGenderId() {
        return genderId;
    }
}
