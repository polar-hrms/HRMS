package com.polar.hrms.org.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record OrganizationProfileUpdateRequest(
        @Size(max = 200) String legalName,
        @Size(max = 500) String logoUrl,
        @Size(max = 200) String website,
        @Email @Size(max = 255) String businessEmail,
        @Size(max = 30) String contactNumber,
        @Size(max = 200) String addressLine1,
        @Size(max = 200) String addressLine2,
        @Size(max = 100) String city,
        @Size(max = 100) String state,
        @Pattern(regexp = "^$|^[1-9][0-9]{5}$", message = "PIN code must be 6 digits and cannot start with 0")
        String pinCode,
        @Size(min = 2, max = 2) String country,
        @Pattern(regexp = "^$|^[A-Za-z]{3}$", message = "Currency must be a three-letter ISO code")
        String currency,
        @NotBlank @Size(max = 50) String timezone,
        @NotBlank @Size(max = 20) String dateFormat,
        @NotNull @Min(1) @Max(7) Integer weekStart,
        @NotNull @Min(1) @Max(12) Integer financialYearStartMonth,
        @NotNull @Min(1) @Max(7) Integer defaultWorkingDays,
        @NotBlank @Size(max = 10) @Pattern(regexp = "^[A-Za-z0-9-]+$", message = "Prefix may contain letters, digits and hyphens")
        String employeeCodePrefix
) {
}
