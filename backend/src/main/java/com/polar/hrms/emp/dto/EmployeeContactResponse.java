package com.polar.hrms.emp.dto;

import java.time.Instant;
import java.util.UUID;

public record EmployeeContactResponse(
        UUID employeeContactId,
        UUID employeeId,
        String contactType,
        String contactValue,
        String contactName,
        String relationship,
        Instant createdAt,
        Instant updatedAt
) {
}
