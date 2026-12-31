package com.polar.hrms.dashboard.dto;

import java.time.LocalDate;

public record AttendanceToday(
        LocalDate date,
        long present,
        long workFromHome,
        long halfDays,
        long absent,
        long onLeave,
        long weeklyOff,
        long holiday,
        long notMarked) {
}
