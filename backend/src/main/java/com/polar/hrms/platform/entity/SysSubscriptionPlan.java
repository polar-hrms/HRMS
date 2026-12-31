package com.polar.hrms.platform.entity;

import com.polar.hrms.common.persistence.SysReferenceEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.util.UUID;

@Entity
@Table(name = "sys_subscription_plans", schema = "polar_sys")
public class SysSubscriptionPlan extends SysReferenceEntity {

    @Id
    @Column(name = "plan_id", nullable = false, updatable = false)
    private UUID planId;

    @Column(name = "code", nullable = false, length = 40)
    private String code;

    @Column(name = "name", nullable = false, length = 120)
    private String name;

    @Column(name = "description", length = 500)
    private String description;

    @Column(name = "monthly_price", nullable = false, precision = 12, scale = 2)
    private BigDecimal monthlyPrice;

    @Column(name = "annual_price", nullable = false, precision = 12, scale = 2)
    private BigDecimal annualPrice;

    @Column(name = "currency_code", nullable = false, length = 3)
    private String currencyCode;

    @Column(name = "trial_days", nullable = false)
    private int trialDays;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    @Column(name = "is_public", nullable = false)
    private boolean publicPlan;

    protected SysSubscriptionPlan() {
    }

    public SysSubscriptionPlan(String code, String name, String description, BigDecimal monthlyPrice,
                               BigDecimal annualPrice, String currencyCode, int trialDays,
                               int sortOrder, UUID actorId) {
        this.planId = UUID.randomUUID();
        initializeCommon(actorId);
        this.code = code;
        this.name = name;
        this.description = description;
        this.monthlyPrice = monthlyPrice;
        this.annualPrice = annualPrice;
        this.currencyCode = currencyCode;
        this.trialDays = trialDays;
        this.sortOrder = sortOrder;
        this.publicPlan = true;
    }

    public void update(String name, String description, BigDecimal monthlyPrice, BigDecimal annualPrice,
                       int trialDays, int sortOrder, boolean publicPlan, boolean active, UUID actorId) {
        this.name = name;
        this.description = description;
        this.monthlyPrice = monthlyPrice;
        this.annualPrice = annualPrice;
        this.trialDays = trialDays;
        this.sortOrder = sortOrder;
        this.publicPlan = publicPlan;
        changeActive(active, actorId);
    }

    public UUID getPlanId() {
        return planId;
    }

    public String getCode() {
        return code;
    }

    public String getName() {
        return name;
    }

    public String getDescription() {
        return description;
    }

    public BigDecimal getMonthlyPrice() {
        return monthlyPrice;
    }

    public BigDecimal getAnnualPrice() {
        return annualPrice;
    }

    public String getCurrencyCode() {
        return currencyCode;
    }

    public int getTrialDays() {
        return trialDays;
    }

    public int getSortOrder() {
        return sortOrder;
    }

    public boolean isPublicPlan() {
        return publicPlan;
    }
}
