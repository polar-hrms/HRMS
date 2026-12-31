package com.polar.hrms.att.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;

public record AttendanceRecordResponse(
        UUID attendanceId,
        UUID employeeId,
        String employeeCode,
        String employeeName,
        LocalDate attendanceDate,
        String status,
        UUID shiftId,
        String shiftCode,
        String shiftName,
        LocalTime shiftStartTime,
        LocalTime shiftEndTime,
        boolean shiftOvernight,
        Instant expectedStartAt,
        Instant expectedEndAt,
        Instant checkInAt,
        Instant checkOutAt,
        String checkInSource,
        String checkOutSource,
        UUID checkInPunchTypeId,
        UUID checkOutPunchTypeId,
        int breakMinutes,
        Integer workedMinutes,
        int lateMinutes,
        int earlyDepartureMinutes,
        String remarks,
        Instant createdAt,
        Instant updatedAt) {
}
