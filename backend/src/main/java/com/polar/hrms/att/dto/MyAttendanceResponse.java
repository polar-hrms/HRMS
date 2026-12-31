package com.polar.hrms.att.dto;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record MyAttendanceResponse(
        UUID employeeId,
        String employeeCode,
        String employeeName,
        LocalDate from,
        LocalDate to,
        List<AttendanceRecordResponse> records,
        AttendanceSummaryResponse summary) {
}
