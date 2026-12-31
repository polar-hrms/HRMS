package com.polar.hrms.att.dto;

import java.time.Instant;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

public record AttendancePolicyResponse(
        UUID attendancePolicyId,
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
        boolean active,
        Instant createdAt,
        Instant updatedAt) {
}
