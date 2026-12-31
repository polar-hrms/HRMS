package com.polar.hrms.org.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record DesignationRequest(
        @NotBlank @Size(max = 40) String designationCode,
        @NotBlank @Size(max = 150) String designationName,
        String description
) {
}
