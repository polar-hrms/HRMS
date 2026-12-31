package com.polar.hrms.lev.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;

public record CompOffAdjustRequest(
        @NotNull BigDecimal days,
        @NotBlank @Size(max = 500) String reason,
        LocalDate effectiveDate,
        LocalDate expiryDate) {
}
