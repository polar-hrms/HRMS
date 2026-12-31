package com.polar.hrms.emp.dto;

import java.util.List;
import java.util.UUID;

public record EmployeeBulkUpdateResponse(
        int requested,
        int updated,
        int failed,
        List<Failure> failures) {

    public record Failure(UUID employeeId, String message) {
    }
}
