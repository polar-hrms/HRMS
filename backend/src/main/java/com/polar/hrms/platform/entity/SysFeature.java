package com.polar.hrms.platform.entity;

import com.polar.hrms.common.persistence.SysReferenceEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.util.UUID;

@Entity
@Table(name = "sys_features", schema = "polar_sys")
public class SysFeature extends SysReferenceEntity {

    @Id
    @Column(name = "feature_id", nullable = false, updatable = false)
    private UUID featureId;

    @Column(name = "feature_code", nullable = false, length = 60)
    private String featureCode;

    @Column(name = "name", nullable = false, length = 120)
    private String name;

    @Column(name = "description", length = 255)
    private String description;

    @Column(name = "default_limit")
    private Long defaultLimit;

    @Column(name = "is_metered", nullable = false)
    private boolean metered;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    protected SysFeature() {
    }

    public SysFeature(String featureCode, String name, String description, Long defaultLimit,
                      boolean metered, int sortOrder, UUID actorId) {
        this.featureId = UUID.randomUUID();
        initializeCommon(actorId);
        this.featureCode = featureCode;
        this.name = name;
        this.description = description;
        this.defaultLimit = defaultLimit;
        this.metered = metered;
        this.sortOrder = sortOrder;
    }

    public void update(String featureCode, String name, String description, Long defaultLimit,
                       boolean metered, int sortOrder, boolean active, UUID actorId) {
        this.featureCode = featureCode;
        this.name = name;
        this.description = description;
        this.defaultLimit = defaultLimit;
        this.metered = metered;
        this.sortOrder = sortOrder;
        changeActive(active, actorId);
    }

    public UUID getFeatureId() {
        return featureId;
    }

    public String getFeatureCode() {
        return featureCode;
    }

    public String getName() {
        return name;
    }

    public String getDescription() {
        return description;
    }

    public Long getDefaultLimit() {
        return defaultLimit;
    }

    public boolean isMetered() {
        return metered;
    }

    public int getSortOrder() {
        return sortOrder;
    }
}
