package com.polar.hrms.platform.entity;

import com.polar.hrms.common.persistence.CodedMasterEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.util.UUID;

@Entity
@Table(name = "sys_leave_categories", schema = "polar_sys")
public class SysLeaveCategory extends CodedMasterEntity {

    @Id
    @Column(name = "leave_category_id", nullable = false, updatable = false)
    private UUID leaveCategoryId;

    @Column(name = "description", length = 255)
    private String description;

    @Column(name = "is_paid", nullable = false)
    private boolean paid;

    @Column(name = "is_statutory", nullable = false)
    private boolean statutory;

    protected SysLeaveCategory() {
    }

    public SysLeaveCategory(
            String code, String name, String description,
            boolean paid, boolean statutory, int sortOrder, UUID actorId) {
        this.leaveCategoryId = UUID.randomUUID();
        initializeCoded(code, name, sortOrder, actorId);
        this.description = description;
        this.paid = paid;
        this.statutory = statutory;
    }

    public void update(
            String code, String name, String description,
            boolean paid, boolean statutory, int sortOrder, boolean active, UUID actorId) {
        updateCoded(code, name, sortOrder, active, actorId);
        this.description = description;
        this.paid = paid;
        this.statutory = statutory;
    }

    public UUID getLeaveCategoryId() {
        return leaveCategoryId;
    }

    public String getDescription() {
        return description;
    }

    public boolean isPaid() {
        return paid;
    }

    public boolean isStatutory() {
        return statutory;
    }
}
