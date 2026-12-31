package com.polar.hrms.tenant.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * GAP-M1-05: assign one role to a tenant user.
 */
public record UserRoleAssignRequest(@NotBlank String roleCode) {
}
