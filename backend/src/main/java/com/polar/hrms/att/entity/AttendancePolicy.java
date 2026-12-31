package com.polar.hrms.att.entity;

import com.polar.hrms.common.persistence.BaseTenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

/**
 * Tenant-level attendance policy. Exactly one live policy exists per tenant.
 *
 * <p>The policy supplies the expected working window and the half-day/full-day
 * thresholds when the employee has no shift assignment, and always supplies
 * the thresholds used to classify a completed day. Weekly off days are the
 * fallback when no shift pattern is available.</p>
 */
@Entity
@Table(name = "att_policies", schema = "polar_att")
public class AttendancePolicy extends BaseTenantEntity {

    public static final String DEFAULT_NAME = "Default Attendance Policy";
    public static final LocalTime DEFAULT_START = LocalTime.of(9, 0);
    public static final LocalTime DEFAULT_END = LocalTime.of(18, 0);
    public static final int DEFAULT_GRACE_MINUTES = 10;
    public static final int DEFAULT_EARLY_GRACE_MINUTES = 0;
    public static final int DEFAULT_HALF_DAY_MINUTES = 240;
    public static final int DEFAULT_FULL_DAY_MINUTES = 480;
    public static final List<Integer> DEFAULT_WEEKLY_OFF_DAYS = List.of(6, 7);
    public static final int DEFAULT_REGULARIZATION_DAYS = 30;
    public static final int DEFAULT_AUTO_ABSENT_WINDOW_HOURS = 48;
    public static final int DEFAULT_COMP_OFF_EXPIRY_DAYS = 90;
    public static final int DEFAULT_COMP_OFF_MIN_WORKED_MINUTES = 240;
    public static final int DEFAULT_SWAP_MAX_PER_MONTH = 4;
    public static final int DEFAULT_SWAP_MIN_NOTICE_HOURS = 24;

    @Id
    @Column(name = "attendance_policy_id", nullable = false, updatable = false)
    private UUID attendancePolicyId;

    @Column(name = "policy_name", nullable = false, length = 150)
    private String policyName;

    @Column(name = "standard_start_time", nullable = false)
    private LocalTime standardStartTime;

    @Column(name = "standard_end_time", nullable = false)
    private LocalTime standardEndTime;

    @Column(name = "grace_period_minutes", nullable = false)
    private int gracePeriodMinutes;

    @Column(name = "early_departure_grace_minutes", nullable = false)
    private int earlyDepartureGraceMinutes;

    @Column(name = "half_day_minimum_minutes", nullable = false)
    private int halfDayMinimumMinutes;

    @Column(name = "full_day_minimum_minutes", nullable = false)
    private int fullDayMinimumMinutes;

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "weekly_off_days", nullable = false, columnDefinition = "integer[]")
    private List<Integer> weeklyOffDays;

    @Column(name = "max_regularization_days_back", nullable = false)
    private int maxRegularizationDaysBack;

    @Column(name = "auto_absent_window_hours", nullable = false)
    private int autoAbsentWindowHours;

    @Column(name = "comp_off_enabled", nullable = false)
    private boolean compOffEnabled;

    @Column(name = "comp_off_expiry_days", nullable = false)
    private int compOffExpiryDays;

    @Column(name = "comp_off_requires_approval", nullable = false)
    private boolean compOffRequiresApproval;

    @Column(name = "comp_off_min_worked_minutes", nullable = false)
    private int compOffMinWorkedMinutes;

    @Column(name = "swap_max_per_month", nullable = false)
    private int swapMaxPerMonth;

    @Column(name = "swap_min_notice_hours", nullable = false)
    private int swapMinNoticeHours;

    @Column(name = "description")
    private String description;

    protected AttendancePolicy() {
    }

    public AttendancePolicy(UUID tenantId, String policyName, UUID actorId) {
        this.attendancePolicyId = UUID.randomUUID();
        initializeCommon(tenantId, actorId);
        this.policyName = policyName;
        this.standardStartTime = DEFAULT_START;
        this.standardEndTime = DEFAULT_END;
        this.gracePeriodMinutes = DEFAULT_GRACE_MINUTES;
        this.earlyDepartureGraceMinutes = DEFAULT_EARLY_GRACE_MINUTES;
        this.halfDayMinimumMinutes = DEFAULT_HALF_DAY_MINUTES;
        this.fullDayMinimumMinutes = DEFAULT_FULL_DAY_MINUTES;
        this.weeklyOffDays = DEFAULT_WEEKLY_OFF_DAYS;
        this.maxRegularizationDaysBack = DEFAULT_REGULARIZATION_DAYS;
        this.autoAbsentWindowHours = DEFAULT_AUTO_ABSENT_WINDOW_HOURS;
        this.compOffEnabled = false;
        this.compOffExpiryDays = DEFAULT_COMP_OFF_EXPIRY_DAYS;
        this.compOffRequiresApproval = true;
        this.compOffMinWorkedMinutes = DEFAULT_COMP_OFF_MIN_WORKED_MINUTES;
        this.swapMaxPerMonth = DEFAULT_SWAP_MAX_PER_MONTH;
        this.swapMinNoticeHours = DEFAULT_SWAP_MIN_NOTICE_HOURS;
    }

    public void update(
            String policyName,
            LocalTime standardStartTime,
            LocalTime standardEndTime,
            int gracePeriodMinutes,
            int earlyDepartureGraceMinutes,
            int halfDayMinimumMinutes,
            int fullDayMinimumMinutes,
            List<Integer> weeklyOffDays,
            int maxRegularizationDaysBack,
            boolean compOffEnabled,
            int compOffExpiryDays,
            boolean compOffRequiresApproval,
            int compOffMinWorkedMinutes,
            int swapMaxPerMonth,
            int swapMinNoticeHours,
            String description,
            UUID actorId) {
        this.policyName = policyName;
        this.standardStartTime = standardStartTime;
        this.standardEndTime = standardEndTime;
        this.gracePeriodMinutes = gracePeriodMinutes;
        this.earlyDepartureGraceMinutes = earlyDepartureGraceMinutes;
        this.halfDayMinimumMinutes = halfDayMinimumMinutes;
        this.fullDayMinimumMinutes = fullDayMinimumMinutes;
        this.weeklyOffDays = weeklyOffDays;
        this.maxRegularizationDaysBack = maxRegularizationDaysBack;
        this.compOffEnabled = compOffEnabled;
        this.compOffExpiryDays = compOffExpiryDays;
        this.compOffRequiresApproval = compOffRequiresApproval;
        this.compOffMinWorkedMinutes = compOffMinWorkedMinutes;
        this.swapMaxPerMonth = swapMaxPerMonth;
        this.swapMinNoticeHours = swapMinNoticeHours;
        this.description = description;
        touch(actorId);
    }

    public UUID getAttendancePolicyId() {
        return attendancePolicyId;
    }

    public String getPolicyName() {
        return policyName;
    }

    public LocalTime getStandardStartTime() {
        return standardStartTime;
    }

    public LocalTime getStandardEndTime() {
        return standardEndTime;
    }

    public int getGracePeriodMinutes() {
        return gracePeriodMinutes;
    }

    public int getEarlyDepartureGraceMinutes() {
        return earlyDepartureGraceMinutes;
    }

    public int getHalfDayMinimumMinutes() {
        return halfDayMinimumMinutes;
    }

    public int getFullDayMinimumMinutes() {
        return fullDayMinimumMinutes;
    }

    public List<Integer> getWeeklyOffDays() {
        return weeklyOffDays;
    }

    public int getMaxRegularizationDaysBack() {
        return maxRegularizationDaysBack;
    }

    public int getAutoAbsentWindowHours() {
        return autoAbsentWindowHours;
    }

    public boolean isCompOffEnabled() {
        return compOffEnabled;
    }

    public int getCompOffExpiryDays() {
        return compOffExpiryDays;
    }

    public boolean isCompOffRequiresApproval() {
        return compOffRequiresApproval;
    }

    public int getCompOffMinWorkedMinutes() {
        return compOffMinWorkedMinutes;
    }

    public int getSwapMaxPerMonth() {
        return swapMaxPerMonth;
    }

    public int getSwapMinNoticeHours() {
        return swapMinNoticeHours;
    }

    public String getDescription() {
        return description;
    }
}
