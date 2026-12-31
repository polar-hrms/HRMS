package com.polar.hrms.lev.dto;

import jakarta.validation.constraints.Size;

public record LeaveTypeRequest(
        String leaveTypeCode,
        String leaveTypeName,
        Boolean paid,
        @Size(max = 1000, message = "Description supports up to 1000 characters")
        String description,
        Boolean active) {
}
