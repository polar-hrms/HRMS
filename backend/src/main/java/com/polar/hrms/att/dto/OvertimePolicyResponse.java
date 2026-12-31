package com.polar.hrms.att.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record OvertimePolicyResponse(
        UUID overtimePolicyId,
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
        boolean active,
        Instant createdAt,
        Instant updatedAt) {
}
