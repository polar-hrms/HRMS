package com.polar.hrms.att.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record AttendanceHolidayResponse(
        UUID holidayId,
        LocalDate holidayDate,
        String holidayName,
        UUID applicableWorkLocationId,
        String applicableWorkLocationName,
        UUID applicableBranchId,
        String applicableBranchName,
        UUID applicableStateId,
        String applicableState,
        UUID applicableEstablishmentTypeId,
        String applicableEstablishmentTypeName,
        String description,
        String holidayType,
        Instant createdAt,
        Instant updatedAt) {
}
