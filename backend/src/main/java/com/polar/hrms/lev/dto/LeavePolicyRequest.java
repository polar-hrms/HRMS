package com.polar.hrms.lev.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

public record LeavePolicyRequest(
        UUID leaveTypeId,
        UUID leaveCategoryId,
        BigDecimal annualEntitlementDays,
        String accrualFrequency,
        Boolean carryForwardEnabled,
        BigDecimal maxCarryForwardDays,
        Integer maxConsecutiveDays,
        Boolean halfDayAllowed,
        Boolean allowsNegativeBalance,
        Boolean requiresManagerApproval,
        Boolean requiresHrFinalApproval,
        UUID applicableWorkLocationId,
        LocalDate effectiveFrom,
        LocalDate effectiveTo,
        Boolean active,
        UUID applicableEmployeeCategoryId,
        UUID applicableEstablishmentTypeId,
        String applicableState,
        Boolean sandwichRuleEnabled) {
}
