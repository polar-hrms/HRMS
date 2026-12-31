package com.polar.hrms.lev.entity;

import com.polar.hrms.common.persistence.BaseTenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Entitlement and eligibility configuration for a leave type.
 *
 * <p>A null applicable work location means the policy applies to every
 * location. Accrual frequency and carry-forward settings are stored for
 * future phases; Phase 7 does not execute them (D-44).</p>
 */
@Entity
@Table(name = "lev_leave_policies", schema = "polar_lev")
public class LeavePolicy extends BaseTenantEntity {

    public static final String ACCRUAL_NONE = "NONE";
    public static final String ACCRUAL_MONTHLY = "MONTHLY";
    public static final String ACCRUAL_QUARTERLY = "QUARTERLY";
    public static final String ACCRUAL_YEARLY = "YEARLY";

    @Id
    @Column(name = "leave_policy_id", nullable = false, updatable = false)
    private UUID leavePolicyId;

    @Column(name = "leave_type_id", nullable = false, updatable = false)
    private UUID leaveTypeId;

    @Column(name = "leave_category_id")
    private UUID leaveCategoryId;

    @Column(name = "annual_entitlement_days", nullable = false, precision = 5, scale = 2)
    private BigDecimal annualEntitlementDays;

    @Column(name = "accrual_frequency", nullable = false, length = 20)
    private String accrualFrequency;

    @Column(name = "carry_forward_enabled", nullable = false)
    private boolean carryForwardEnabled;

    @Column(name = "max_carry_forward_days", precision = 5, scale = 2)
    private BigDecimal maxCarryForwardDays;

    @Column(name = "max_consecutive_days")
    private Integer maxConsecutiveDays;

    @Column(name = "half_day_allowed", nullable = false)
    private boolean halfDayAllowed;

    @Column(name = "allows_negative_balance", nullable = false)
    private boolean allowsNegativeBalance;

    @Column(name = "requires_manager_approval", nullable = false)
    private boolean requiresManagerApproval;

    @Column(name = "requires_hr_final_approval", nullable = false)
    private boolean requiresHrFinalApproval;

    @Column(name = "sandwich_rule_enabled", nullable = false)
    private boolean sandwichRuleEnabled;

    @Column(name = "applicable_work_location_id")
    private UUID applicableWorkLocationId;

    @Column(name = "applicable_employee_category_id")
    private UUID applicableEmployeeCategoryId;

    @Column(name = "applicable_establishment_type_id")
    private UUID applicableEstablishmentTypeId;

    @Column(name = "applicable_state", length = 100)
    private String applicableState;

    @Column(name = "last_accrual_run_at")
    private java.time.Instant lastAccrualRunAt;

    @Column(name = "last_carry_forward_run_at")
    private java.time.Instant lastCarryForwardRunAt;

    @Column(name = "effective_from", nullable = false)
    private LocalDate effectiveFrom;

    @Column(name = "effective_to")
    private LocalDate effectiveTo;

    protected LeavePolicy() {
    }

    public LeavePolicy(
            UUID tenantId,
            UUID leaveTypeId,
            UUID leaveCategoryId,
            BigDecimal annualEntitlementDays,
            String accrualFrequency,
            boolean carryForwardEnabled,
            BigDecimal maxCarryForwardDays,
            Integer maxConsecutiveDays,
            boolean halfDayAllowed,
            boolean allowsNegativeBalance,
            boolean requiresManagerApproval,
            boolean requiresHrFinalApproval,
            UUID applicableWorkLocationId,
            LocalDate effectiveFrom,
            LocalDate effectiveTo,
            UUID actorId,
            UUID applicableEmployeeCategoryId,
            UUID applicableEstablishmentTypeId,
            String applicableState,
            boolean sandwichRuleEnabled) {
        this.leavePolicyId = UUID.randomUUID();
        initializeCommon(tenantId, actorId);
        this.leaveTypeId = leaveTypeId;
        this.leaveCategoryId = leaveCategoryId;
        apply(
                annualEntitlementDays,
                accrualFrequency,
                carryForwardEnabled,
                maxCarryForwardDays,
                maxConsecutiveDays,
                halfDayAllowed,
                allowsNegativeBalance,
                requiresManagerApproval,
                requiresHrFinalApproval,
                applicableWorkLocationId,
                effectiveFrom,
                effectiveTo,
                applicableEmployeeCategoryId,
                applicableEstablishmentTypeId,
                applicableState,
                sandwichRuleEnabled);
    }

    public void update(
            UUID leaveCategoryId,
            BigDecimal annualEntitlementDays,
            String accrualFrequency,
            boolean carryForwardEnabled,
            BigDecimal maxCarryForwardDays,
            Integer maxConsecutiveDays,
            boolean halfDayAllowed,
            boolean allowsNegativeBalance,
            boolean requiresManagerApproval,
            boolean requiresHrFinalApproval,
            UUID applicableWorkLocationId,
            LocalDate effectiveFrom,
            LocalDate effectiveTo,
            boolean active,
            UUID actorId,
            UUID applicableEmployeeCategoryId,
            UUID applicableEstablishmentTypeId,
            String applicableState,
            boolean sandwichRuleEnabled) {
        this.leaveCategoryId = leaveCategoryId;
        apply(
                annualEntitlementDays,
                accrualFrequency,
                carryForwardEnabled,
                maxCarryForwardDays,
                maxConsecutiveDays,
                halfDayAllowed,
                allowsNegativeBalance,
                requiresManagerApproval,
                requiresHrFinalApproval,
                applicableWorkLocationId,
                effectiveFrom,
                effectiveTo,
                applicableEmployeeCategoryId,
                applicableEstablishmentTypeId,
                applicableState,
                sandwichRuleEnabled);
        changeActive(active, actorId);
    }

    private void apply(
            BigDecimal annualEntitlementDays,
            String accrualFrequency,
            boolean carryForwardEnabled,
            BigDecimal maxCarryForwardDays,
            Integer maxConsecutiveDays,
            boolean halfDayAllowed,
            boolean allowsNegativeBalance,
            boolean requiresManagerApproval,
            boolean requiresHrFinalApproval,
            UUID applicableWorkLocationId,
            LocalDate effectiveFrom,
            LocalDate effectiveTo,
            UUID applicableEmployeeCategoryId,
            UUID applicableEstablishmentTypeId,
            String applicableState,
            boolean sandwichRuleEnabled) {
        this.annualEntitlementDays = annualEntitlementDays;
        this.accrualFrequency = accrualFrequency;
        this.carryForwardEnabled = carryForwardEnabled;
        this.maxCarryForwardDays = maxCarryForwardDays;
        this.maxConsecutiveDays = maxConsecutiveDays;
        this.halfDayAllowed = halfDayAllowed;
        this.allowsNegativeBalance = allowsNegativeBalance;
        this.requiresManagerApproval = requiresManagerApproval;
        this.requiresHrFinalApproval = requiresHrFinalApproval;
        this.sandwichRuleEnabled = sandwichRuleEnabled;
        this.applicableWorkLocationId = applicableWorkLocationId;
        this.applicableEmployeeCategoryId = applicableEmployeeCategoryId;
        this.applicableEstablishmentTypeId = applicableEstablishmentTypeId;
        this.applicableState = applicableState;
        this.effectiveFrom = effectiveFrom;
        this.effectiveTo = effectiveTo;
    }

    public UUID getLeavePolicyId() {
        return leavePolicyId;
    }

    public UUID getLeaveTypeId() {
        return leaveTypeId;
    }

    public UUID getLeaveCategoryId() {
        return leaveCategoryId;
    }

    public BigDecimal getAnnualEntitlementDays() {
        return annualEntitlementDays;
    }

    public java.time.Instant getLastAccrualRunAt() {
        return lastAccrualRunAt;
    }

    public void markAccrualRun(java.time.Instant at, UUID actorId) {
        this.lastAccrualRunAt = at;
        touch(actorId);
    }

    public java.time.Instant getLastCarryForwardRunAt() {
        return lastCarryForwardRunAt;
    }

    public void markCarryForwardRun(java.time.Instant at, UUID actorId) {
        this.lastCarryForwardRunAt = at;
        touch(actorId);
    }

    public String getAccrualFrequency() {
        return accrualFrequency;
    }

    public boolean isCarryForwardEnabled() {
        return carryForwardEnabled;
    }

    public BigDecimal getMaxCarryForwardDays() {
        return maxCarryForwardDays;
    }

    public Integer getMaxConsecutiveDays() {
        return maxConsecutiveDays;
    }

    public boolean isHalfDayAllowed() {
        return halfDayAllowed;
    }

    public boolean isAllowsNegativeBalance() {
        return allowsNegativeBalance;
    }

    public boolean isRequiresManagerApproval() {
        return requiresManagerApproval;
    }

    public boolean isRequiresHrFinalApproval() {
        return requiresHrFinalApproval;
    }

    public boolean isSandwichRuleEnabled() {
        return sandwichRuleEnabled;
    }

    public UUID getApplicableWorkLocationId() {
        return applicableWorkLocationId;
    }

    public UUID getApplicableEmployeeCategoryId() {
        return applicableEmployeeCategoryId;
    }

    public UUID getApplicableEstablishmentTypeId() {
        return applicableEstablishmentTypeId;
    }

    public String getApplicableState() {
        return applicableState;
    }

    public LocalDate getEffectiveFrom() {
        return effectiveFrom;
    }

    public LocalDate getEffectiveTo() {
        return effectiveTo;
    }
}
