package com.polar.hrms.att.entity;

import com.polar.hrms.common.persistence.BaseTenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Tenant-level overtime calculation policy. One active policy exists per tenant.
 */
@Entity
@Table(name = "att_overtime_policies", schema = "polar_att")
public class OvertimePolicy extends BaseTenantEntity {

    public static final String DEFAULT_NAME = "Default Overtime Policy";
    public static final int DEFAULT_DAILY_CAP = 180;
    public static final int DEFAULT_WEEKLY_CAP = 720;
    public static final int DEFAULT_MONTHLY_CAP = 2880;
    public static final int DEFAULT_MINIMUM_OT = 30;
    public static final BigDecimal DEFAULT_WEEKDAY = new BigDecimal("1.50");
    public static final BigDecimal DEFAULT_WEEKEND = new BigDecimal("2.00");
    public static final BigDecimal DEFAULT_HOLIDAY = new BigDecimal("3.00");

    @Id
    @Column(name = "overtime_policy_id", nullable = false, updatable = false)
    private UUID overtimePolicyId;

    @Column(name = "policy_name", nullable = false, length = 150)
    private String policyName;

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "eligibility_employment_type_ids", columnDefinition = "uuid[]")
    private List<UUID> eligibilityEmploymentTypeIds;

    @Column(name = "daily_cap_minutes", nullable = false)
    private int dailyCapMinutes;

    @Column(name = "weekly_cap_minutes", nullable = false)
    private int weeklyCapMinutes;

    @Column(name = "monthly_cap_minutes", nullable = false)
    private int monthlyCapMinutes;

    @Column(name = "minimum_ot_minutes", nullable = false)
    private int minimumOtMinutes;

    @Column(name = "weekday_multiplier", nullable = false, precision = 4, scale = 2)
    private BigDecimal weekdayMultiplier;

    @Column(name = "weekend_multiplier", nullable = false, precision = 4, scale = 2)
    private BigDecimal weekendMultiplier;

    @Column(name = "holiday_multiplier", nullable = false, precision = 4, scale = 2)
    private BigDecimal holidayMultiplier;

    @Column(name = "approval_required", nullable = false)
    private boolean approvalRequired;

    @Column(name = "effective_from", nullable = false)
    private LocalDate effectiveFrom;

    protected OvertimePolicy() {
    }

    public OvertimePolicy(UUID tenantId, String policyName, UUID actorId) {
        this.overtimePolicyId = UUID.randomUUID();
        initializeCommon(tenantId, actorId);
        this.policyName = policyName;
        this.dailyCapMinutes = DEFAULT_DAILY_CAP;
        this.weeklyCapMinutes = DEFAULT_WEEKLY_CAP;
        this.monthlyCapMinutes = DEFAULT_MONTHLY_CAP;
        this.minimumOtMinutes = DEFAULT_MINIMUM_OT;
        this.weekdayMultiplier = DEFAULT_WEEKDAY;
        this.weekendMultiplier = DEFAULT_WEEKEND;
        this.holidayMultiplier = DEFAULT_HOLIDAY;
        this.approvalRequired = true;
        this.effectiveFrom = LocalDate.now();
    }

    public void update(
            String policyName,
            List<UUID> eligibilityEmploymentTypeIds,
            int dailyCapMinutes,
            int weeklyCapMinutes,
            int monthlyCapMinutes,
            int minimumOtMinutes,
            BigDecimal weekdayMultiplier,
            BigDecimal weekendMultiplier,
            BigDecimal holidayMultiplier,
            boolean approvalRequired,
            LocalDate effectiveFrom,
            UUID actorId) {
        this.policyName = policyName;
        this.eligibilityEmploymentTypeIds = eligibilityEmploymentTypeIds;
        this.dailyCapMinutes = dailyCapMinutes;
        this.weeklyCapMinutes = weeklyCapMinutes;
        this.monthlyCapMinutes = monthlyCapMinutes;
        this.minimumOtMinutes = minimumOtMinutes;
        this.weekdayMultiplier = weekdayMultiplier;
        this.weekendMultiplier = weekendMultiplier;
        this.holidayMultiplier = holidayMultiplier;
        this.approvalRequired = approvalRequired;
        this.effectiveFrom = effectiveFrom;
        touch(actorId);
    }

    public BigDecimal multiplierFor(String otType) {
        return switch (otType) {
            case OvertimeEntry.TYPE_WEEKEND -> weekendMultiplier;
            case OvertimeEntry.TYPE_HOLIDAY -> holidayMultiplier;
            default -> weekdayMultiplier;
        };
    }

    public UUID getOvertimePolicyId() {
        return overtimePolicyId;
    }

    public String getPolicyName() {
        return policyName;
    }

    public List<UUID> getEligibilityEmploymentTypeIds() {
        return eligibilityEmploymentTypeIds;
    }

    public int getDailyCapMinutes() {
        return dailyCapMinutes;
    }

    public int getWeeklyCapMinutes() {
        return weeklyCapMinutes;
    }

    public int getMonthlyCapMinutes() {
        return monthlyCapMinutes;
    }

    public int getMinimumOtMinutes() {
        return minimumOtMinutes;
    }

    public BigDecimal getWeekdayMultiplier() {
        return weekdayMultiplier;
    }

    public BigDecimal getWeekendMultiplier() {
        return weekendMultiplier;
    }

    public BigDecimal getHolidayMultiplier() {
        return holidayMultiplier;
    }

    public boolean isApprovalRequired() {
        return approvalRequired;
    }

    public LocalDate getEffectiveFrom() {
        return effectiveFrom;
    }
}
