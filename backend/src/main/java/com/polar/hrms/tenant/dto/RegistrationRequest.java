package com.polar.hrms.tenant.dto;

/**
 * Tenant-owned command used by the tenant module. The auth controller maps its
 * validated HTTP DTO into this request so the tenant module does not depend on
 * auth web types.
 */
public record RegistrationRequest(
        String organizationName,
        String slug,
        String businessEmail,
        String contactPerson,
        String contactNumber,
        String adminFullName,
        String adminEmail,
        String adminPassword
) {
}
