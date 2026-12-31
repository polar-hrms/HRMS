package com.polar.hrms.tenant.dto;

import jakarta.validation.constraints.NotNull;

import java.util.List;

/**
 * GAP-M1-05: replace the permission set of a custom tenant role.
 */
public record TenantRolePermissionsUpdateRequest(
        @NotNull List<String> permissionCodes) {
}
