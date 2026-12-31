package com.polar.hrms.shift.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;

public record ResolvedShiftResponse(
        UUID employeeId,
        LocalDate date,
        UUID shiftId,
        String shiftCode,
        String shiftName,
        LocalTime startTime,
        LocalTime endTime,
        boolean overnight,
        String source,
        UUID rotationPatternId,
        Integer cycleDay) {
}
