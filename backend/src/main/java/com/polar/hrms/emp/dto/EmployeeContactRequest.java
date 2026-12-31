package com.polar.hrms.emp.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record EmployeeContactRequest(
        @NotBlank
        @Pattern(
                regexp = "PERSONAL_EMAIL|PERSONAL_PHONE|EMERGENCY",
                message = "Contact type must be PERSONAL_EMAIL, PERSONAL_PHONE or EMERGENCY")
        String contactType,
        @NotBlank @Size(max = 255) String contactValue,
        @Size(max = 150) String contactName,
        @Size(max = 50) String relationship
) {
}
