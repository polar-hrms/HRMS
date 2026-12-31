package com.polar.hrms.common.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.MappedSuperclass;

import java.util.UUID;

/**
 * Shared shape of the coded global masters in {@code polar_sys}: a stable
 * machine code, a human label and a display order. Subclasses add the columns
 * that are specific to their table.
 */
@MappedSuperclass
public abstract class CodedMasterEntity extends SysReferenceEntity {

    @Column(name = "code", nullable = false, length = 40)
    private String code;

    @Column(name = "name", nullable = false, length = 150)
    private String name;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    protected CodedMasterEntity() {
    }

    protected void initializeCoded(String code, String name, int sortOrder, UUID actorId) {
        initializeCommon(actorId);
        this.code = code;
        this.name = name;
        this.sortOrder = sortOrder;
    }

    protected void updateCoded(String code, String name, int sortOrder, boolean active, UUID actorId) {
        this.code = code;
        this.name = name;
        this.sortOrder = sortOrder;
        changeActive(active, actorId);
    }

    public String getCode() {
        return code;
    }

    public String getName() {
        return name;
    }

    public int getSortOrder() {
        return sortOrder;
    }
}
