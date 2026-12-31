package com.polar.hrms.shift.dto;

import jakarta.validation.constraints.Size;

public record ShiftSwapReviewRequest(@Size(max = 1000) String remarks) {
}
