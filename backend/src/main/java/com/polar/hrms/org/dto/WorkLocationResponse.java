package com.polar.hrms.org.dto;

import java.time.Instant;
import java.util.UUID;

public record WorkLocationResponse(
        UUID workLocationId,
        UUID branchId,
        String branchName,
        String workLocationCode,
        String workLocationName,
        String addressLine1,
        String addressLine2,
        String city,
        String state,
        String pinCode,
        UUID countryId,
        UUID stateId,
        UUID cityId,
        String ipAllowlist,
        boolean active,
        Instant createdAt,
        Instant updatedAt
) {
}
