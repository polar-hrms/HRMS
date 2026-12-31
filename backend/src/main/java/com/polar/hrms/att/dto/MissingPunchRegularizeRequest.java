package com.polar.hrms.att.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

public record MissingPunchRegularizeRequest(
        @NotNull UUID regularizationRequestId,
        @Size(max = 500) String notes) {
}
