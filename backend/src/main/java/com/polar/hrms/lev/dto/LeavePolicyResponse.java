package com.polar.hrms.lev.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record LeavePolicyResponse(
        UUID leavePolicyId,
        UUID leaveTypeId,
        String leaveTypeCode,
        String leaveTypeName,
        UUID leaveCategoryId,
        String leaveCategoryCode,
        String leaveCategoryName,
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
        Instant createdAt,
        Instant updatedAt,
        UUID applicableEmployeeCategoryId,
        UUID applicableEstablishmentTypeId,
        String applicableState,
        boolean sandwichRuleEnabled) {
}
