package com.polar.hrms.att.dto;

import jakarta.validation.constraints.Size;

public record AttendanceCheckInRequest(
        Boolean workFromHome,
        @Size(max = 500) String remarks) {
}
