package com.polar.hrms.lev.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record MaternityPaternityPolicyResponse(
        UUID statutoryPolicyId,
        UUID leaveTypeId,
        String leaveTypeCode,
        String leaveTypeName,
        int maxWeeks,
        int eligibilityMonths,
        BigDecimal salaryPercent,
        boolean requiresMedicalCertificate,
        int preDeliveryWeeks,
        int postDeliveryWeeks,
        boolean active,
        Instant createdAt,
        Instant updatedAt) {
}
