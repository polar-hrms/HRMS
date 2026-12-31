package com.polar.hrms.emp.dto;

import java.time.Instant;
import java.util.UUID;

public record EmployeeAddressResponse(
        UUID employeeAddressId,
        UUID employeeId,
        String addressType,
        String addressLine1,
        String addressLine2,
        String city,
        String state,
        String pinCode,
        String country,
        Instant createdAt,
        Instant updatedAt
) {
}
