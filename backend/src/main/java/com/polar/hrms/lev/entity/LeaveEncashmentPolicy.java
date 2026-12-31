package com.polar.hrms.lev.entity;

import com.polar.hrms.common.persistence.BaseTenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.util.UUID;

/** Encashment rules for one leave type. */
@Entity
@Table(name = "lev_leave_encashment_policies", schema = "polar_lev")
public class LeaveEncashmentPolicy extends BaseTenantEntity {

    public static final String RATE_BASIC = "BASIC";
    public static final String RATE_GROSS = "GROSS";
    public static final String RATE_CUSTOM = "CUSTOM";

    @Id
    @Column(name = "encashment_policy_id", nullable = false, updatable = false)
    private UUID encashmentPolicyId;

    @Column(name = "leave_type_id", nullable = false, updatable = false)
    private UUID leaveTypeId;

    @Column(name = "max_encashment_percent", nullable = false, precision = 5, scale = 2)
    private BigDecimal maxEncashmentPercent;

    @Column(name = "eligibility_months", nullable = false)
    private int eligibilityMonths;

    @Column(name = "encashment_rate", nullable = false, length = 20)
    private String encashmentRate;

    @Column(name = "custom_rate_amount", precision = 12, scale = 2)
    private BigDecimal customRateAmount;

    @Column(name = "financial_year_applicability", nullable = false, length = 20)
    private String financialYearApplicability;

    protected LeaveEncashmentPolicy() {
    }

    public LeaveEncashmentPolicy(
            UUID tenantId,
            UUID leaveTypeId,
            BigDecimal maxEncashmentPercent,
            int eligibilityMonths,
            String encashmentRate,
            BigDecimal customRateAmount,
            String financialYearApplicability,
            UUID actorId) {
        this.encashmentPolicyId = UUID.randomUUID();
        initializeCommon(tenantId, actorId);
        this.leaveTypeId = leaveTypeId;
        apply(
                maxEncashmentPercent,
                eligibilityMonths,
                encashmentRate,
                customRateAmount,
                financialYearApplicability);
    }

    public void update(
            BigDecimal maxEncashmentPercent,
            int eligibilityMonths,
            String encashmentRate,
            BigDecimal customRateAmount,
            String financialYearApplicability,
            boolean active,
            UUID actorId) {
        apply(
                maxEncashmentPercent,
                eligibilityMonths,
                encashmentRate,
                customRateAmount,
                financialYearApplicability);
        changeActive(active, actorId);
    }

    private void apply(
            BigDecimal maxEncashmentPercent,
            int eligibilityMonths,
            String encashmentRate,
            BigDecimal customRateAmount,
            String financialYearApplicability) {
        this.maxEncashmentPercent = maxEncashmentPercent;
        this.eligibilityMonths = eligibilityMonths;
        this.encashmentRate = encashmentRate;
        this.customRateAmount = customRateAmount;
        this.financialYearApplicability = financialYearApplicability;
    }

    public UUID getEncashmentPolicyId() {
        return encashmentPolicyId;
    }

    public UUID getLeaveTypeId() {
        return leaveTypeId;
    }

    public BigDecimal getMaxEncashmentPercent() {
        return maxEncashmentPercent;
    }

    public int getEligibilityMonths() {
        return eligibilityMonths;
    }

    public String getEncashmentRate() {
        return encashmentRate;
    }

    public BigDecimal getCustomRateAmount() {
        return customRateAmount;
    }

    public String getFinancialYearApplicability() {
        return financialYearApplicability;
    }
}
