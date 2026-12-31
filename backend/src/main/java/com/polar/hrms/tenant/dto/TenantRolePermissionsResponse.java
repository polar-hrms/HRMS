package com.polar.hrms.tenant.dto;

import java.util.List;

public record TenantRolePermissionsResponse(
        String roleCode,
        String roleName,
        int permissionCount,
        List<TenantRolePermissionResponse> permissions) {
}
