package com.polar.hrms.org.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record EmploymentTypeRequest(
        @NotBlank @Size(max = 40) String employmentTypeCode,
        @NotBlank @Size(max = 100) String employmentTypeName,
        String description,
        Integer probationPeriodMonths,
        Boolean autoConfirmEnabled
) {
}
