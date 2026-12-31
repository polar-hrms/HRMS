package com.polar.hrms.att.dto;

import jakarta.validation.constraints.Size;

public record AttendanceRegularizationReviewRequest(
        @Size(max = 2000) String reviewRemarks) {
}
