package com.polar.hrms.org.dto;

import java.time.Instant;
import java.util.UUID;

public record BranchResponse(
        UUID branchId,
        String branchCode,
        String branchName,
        String addressLine1,
        String addressLine2,
        String city,
        String state,
        String pinCode,
        String country,
        String timezone,
        UUID countryId,
        UUID stateId,
        UUID cityId,
        UUID establishmentTypeId,
        String workingConditions,
        String exemptionFlags,
        boolean active,
        Instant createdAt,
        Instant updatedAt
) {
}
