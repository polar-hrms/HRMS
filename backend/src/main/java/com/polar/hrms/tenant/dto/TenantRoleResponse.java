package com.polar.hrms.tenant.dto;

import java.time.LocalDate;

/**
 * One built-in tenant role row for the Phase 16 RBAC management table.
 *
 * <p>{@code type} is {@code BUILT_IN} because the four tenant roles are seeded
 * by migration and cannot be edited or deleted by a tenant. {@code scope} is
 * {@code ENTIRE_COMPANY}: every built-in tenant role applies across the whole
 * tenant.</p>
 */
public record TenantRoleResponse(
        String roleCode,
        String roleName,
        String type,
        String status,
        String scope,
        long permissionCount,
        long memberCount,
        LocalDate createdAt) {
}
