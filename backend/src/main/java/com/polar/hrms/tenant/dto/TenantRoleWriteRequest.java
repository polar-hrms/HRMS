package com.polar.hrms.tenant.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * GAP-M1-05: create/update custom tenant role payload.
 */
public record TenantRoleWriteRequest(
        @Pattern(regexp = "^$|^[A-Za-z][A-Za-z0-9_]{1,49}$",
                message = "Role code must start with a letter and use letters, digits or underscore")
        @Size(max = 50) String code,
        @NotBlank @Size(max = 100) String name,
        List<String> permissionCodes) {
}
