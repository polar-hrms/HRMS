package com.polar.hrms.dashboard.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record TodayAttendance(
        UUID attendanceId,
        LocalDate attendanceDate,
        String status,
        Instant checkInAt,
        Instant checkOutAt,
        Integer workedMinutes,
        boolean canCheckIn,
        boolean canCheckOut) {
}
