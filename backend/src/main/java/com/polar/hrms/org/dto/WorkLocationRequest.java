package com.polar.hrms.org.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.UUID;

public record WorkLocationRequest(
        @NotNull UUID branchId,
        @NotBlank @Size(max = 40) String workLocationCode,
        @NotBlank @Size(max = 150) String workLocationName,
        @Size(max = 200) String addressLine1,
        @Size(max = 200) String addressLine2,
        @Size(max = 100) String city,
        @Size(max = 100) String state,
        @Pattern(regexp = "^$|^[1-9][0-9]{5}$", message = "PIN code must be 6 digits and cannot start with 0")
        String pinCode,
        UUID countryId,
        UUID stateId,
        UUID cityId,
        @Size(max = 1000) String ipAllowlist
) {
}
