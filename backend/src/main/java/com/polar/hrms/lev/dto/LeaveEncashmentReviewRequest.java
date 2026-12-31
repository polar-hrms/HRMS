package com.polar.hrms.lev.dto;

import jakarta.validation.constraints.Size;

public record LeaveEncashmentReviewRequest(@Size(max = 1000) String remarks) {
}
