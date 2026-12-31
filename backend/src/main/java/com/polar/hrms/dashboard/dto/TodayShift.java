package com.polar.hrms.dashboard.dto;

import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.UUID;

public record TodayShift(
        UUID shiftId,
        String shiftCode,
        String shiftName,
        LocalTime startTime,
        LocalTime endTime,
        boolean isOvernight,
        LocalDateTime endsAtLocal,
        boolean endsAtNextDay) {
}
