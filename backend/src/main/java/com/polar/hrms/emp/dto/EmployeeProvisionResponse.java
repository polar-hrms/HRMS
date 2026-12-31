package com.polar.hrms.emp.dto;

import java.util.UUID;

/**
 * Provisioning result. The one-time password is never returned; the employee
 * receives an onboarding link and must set their own password.
 */
public record EmployeeProvisionResponse(
        UUID tenantUserId,
        String email,
        boolean onboardingEmailSent) {
}
