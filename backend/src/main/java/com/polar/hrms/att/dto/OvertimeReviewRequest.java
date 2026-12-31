package com.polar.hrms.att.dto;

import jakarta.validation.constraints.Size;

public record OvertimeReviewRequest(@Size(max = 1000) String remarks) {
}
