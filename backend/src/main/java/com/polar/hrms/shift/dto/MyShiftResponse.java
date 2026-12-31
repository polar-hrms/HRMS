package com.polar.hrms.shift.dto;

import java.util.List;
import java.util.UUID;

/**
 * Self-service payload for {@code GET /api/v1/shifts/me}. It contains only the
 * authenticated employee's current assignment and history.
 */
public record MyShiftResponse(
        UUID employeeId,
        String employeeCode,
        String employeeName,
        CurrentShiftResponse current,
        List<ShiftAssignmentResponse> history
) {
}
