package com.polar.hrms.platform.entity;

import com.polar.hrms.common.persistence.BaseTenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "tenant_feature_usage", schema = "polar_tenant")
public class TenantFeatureUsage extends BaseTenantEntity {

    @Id
    @Column(name = "usage_id", nullable = false, updatable = false)
    private UUID usageId;

    @Column(name = "feature_code", nullable = false, length = 60)
    private String featureCode;

    @Column(name = "current_value", nullable = false)
    private long currentValue;

    @Column(name = "limit_value")
    private Long limitValue;

    @Column(name = "period_start", nullable = false)
    private LocalDate periodStart;

    @Column(name = "period_end", nullable = false)
    private LocalDate periodEnd;

    protected TenantFeatureUsage() {
    }

    public TenantFeatureUsage(UUID tenantId, String featureCode, long currentValue, Long limitValue,
                              LocalDate periodStart, LocalDate periodEnd, UUID actorId) {
        this.usageId = UUID.randomUUID();
        initializeCommon(tenantId, actorId);
        this.featureCode = featureCode;
        this.currentValue = currentValue;
        this.limitValue = limitValue;
        this.periodStart = periodStart;
        this.periodEnd = periodEnd;
    }

    public void updateUsage(long currentValue, Long limitValue, UUID actorId) {
        this.currentValue = currentValue;
        this.limitValue = limitValue;
        touch(actorId);
    }

    public UUID getUsageId() {
        return usageId;
    }

    public String getFeatureCode() {
        return featureCode;
    }

    public long getCurrentValue() {
        return currentValue;
    }

    public Long getLimitValue() {
        return limitValue;
    }

    public LocalDate getPeriodStart() {
        return periodStart;
    }

    public LocalDate getPeriodEnd() {
        return periodEnd;
    }
}
