package com.polar.hrms.att.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.util.UUID;

public record AttendanceHolidayRequest(
        @NotNull LocalDate holidayDate,
        @NotBlank @Size(max = 150) String holidayName,
        UUID applicableWorkLocationId,
        UUID applicableBranchId,
        UUID applicableStateId,
        @Size(max = 100) String applicableState,
        UUID applicableEstablishmentTypeId,
        @Size(max = 1000) String description,
        String holidayType) {
}
