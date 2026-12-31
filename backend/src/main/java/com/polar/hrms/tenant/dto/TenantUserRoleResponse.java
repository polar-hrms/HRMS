package com.polar.hrms.tenant.dto;

import java.util.List;
import java.util.UUID;

/**
 * GAP-M1-05: tenant user row with assigned role codes.
 */
public record TenantUserRoleResponse(
        UUID userId,
        String email,
        String displayName,
        List<String> roles) {
}
