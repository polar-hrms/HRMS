package com.polar.hrms.org.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.UUID;

public record BranchRequest(
        @NotBlank @Size(max = 40) String branchCode,
        @NotBlank @Size(max = 150) String branchName,
        @Size(max = 200) String addressLine1,
        @Size(max = 200) String addressLine2,
        @Size(max = 100) String city,
        @Size(max = 100) String state,
        @Pattern(regexp = "^$|^[1-9][0-9]{5}$", message = "PIN code must be 6 digits and cannot start with 0")
        String pinCode,
        @Size(min = 2, max = 2) String country,
        @Size(max = 50) String timezone,
        UUID countryId,
        UUID stateId,
        UUID cityId,
        UUID establishmentTypeId,
        @Size(max = 500) String workingConditions,
        @Size(max = 500) String exemptionFlags
) {
}
