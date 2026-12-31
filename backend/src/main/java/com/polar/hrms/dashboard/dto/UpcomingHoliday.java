package com.polar.hrms.dashboard.dto;

import java.time.LocalDate;
import java.util.UUID;

public record UpcomingHoliday(
        LocalDate holidayDate,
        String holidayName,
        UUID applicableWorkLocationId,
        String applicableWorkLocationName) {
}
