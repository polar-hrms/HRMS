package com.polar.hrms.emp.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record EmployeeAddressRequest(
        @NotBlank
        @Pattern(regexp = "CURRENT|PERMANENT", message = "Address type must be CURRENT or PERMANENT")
        String addressType,
        @NotBlank @Size(max = 200) String addressLine1,
        @Size(max = 200) String addressLine2,
        @NotBlank @Size(max = 100) String city,
        @NotBlank @Size(max = 100) String state,
        @Pattern(regexp = "^$|^[1-9][0-9]{5}$", message = "PIN code must be 6 digits and cannot start with 0")
        String pinCode,
        @Size(min = 2, max = 2) String country
) {
}
