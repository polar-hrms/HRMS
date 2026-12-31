package com.polar.hrms.shift.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;

public record RotationPatternRequest(
        @NotBlank
        @Size(max = 40)
        @Pattern(regexp = "^[A-Za-z0-9-]{2,40}$",
                message = "Pattern code may contain letters, digits and hyphens")
        String patternCode,
        @NotBlank @Size(max = 150) String patternName,
        @NotNull @Min(1) @Max(366) Integer cycleDays,
        @NotEmpty @Size(max = 50) List<@Valid RotationSequenceItem> shiftSequence,
        @Size(max = 2000) String description,
        Boolean active) {
}
