package com.polar.hrms.att.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalTime;
import java.util.List;

public record AttendancePolicyRequest(
        @NotBlank @Size(max = 150) String policyName,
        @NotNull LocalTime standardStartTime,
        @NotNull LocalTime standardEndTime,
        @NotNull @Min(0) @Max(120) Integer gracePeriodMinutes,
        @NotNull @Min(0) @Max(120) Integer earlyDepartureGraceMinutes,
        @NotNull @Min(1) @Max(1440) Integer halfDayMinimumMinutes,
        @NotNull @Min(1) @Max(1440) Integer fullDayMinimumMinutes,
        @NotNull List<Integer> weeklyOffDays,
        @NotNull @Min(0) @Max(365) Integer maxRegularizationDaysBack,
        Boolean compOffEnabled,
        @Min(0) @Max(365) Integer compOffExpiryDays,
        Boolean compOffRequiresApproval,
        @Min(1) @Max(1440) Integer compOffMinWorkedMinutes,
        @Min(0) @Max(31) Integer swapMaxPerMonth,
        @Min(0) @Max(720) Integer swapMinNoticeHours,
        @Size(max = 2000) String description) {
}
