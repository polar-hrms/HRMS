package com.polar.hrms.platform.entity;

import com.polar.hrms.common.persistence.CodedMasterEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.util.UUID;

@Entity
@Table(name = "sys_marital_statuses", schema = "polar_sys")
public class SysMaritalStatus extends CodedMasterEntity {

    @Id
    @Column(name = "marital_status_id", nullable = false, updatable = false)
    private UUID maritalStatusId;

    protected SysMaritalStatus() {
    }

    public SysMaritalStatus(String code, String name, int sortOrder, UUID actorId) {
        this.maritalStatusId = UUID.randomUUID();
        initializeCoded(code, name, sortOrder, actorId);
    }

    public void update(String code, String name, int sortOrder, boolean active, UUID actorId) {
        updateCoded(code, name, sortOrder, active, actorId);
    }

    public UUID getMaritalStatusId() {
        return maritalStatusId;
    }
}
