package com.polar.hrms.auth.service;

import com.polar.hrms.tenant.entity.TenantUser;

public interface EmailService {

    void sendVerificationEmail(TenantUser user, String rawToken);

    void sendPasswordResetEmail(TenantUser user, String rawToken);

    /**
     * First-login onboarding: the employee sets a password and verifies the
     * address in one step. Used by employee account provisioning.
     */
    void sendOnboardingEmail(TenantUser user, String rawToken);

    /**
     * Sends a workflow notification email rendered from a notification
     * template. Delivery failures are reported by throwing; the caller records
     * the failure on the notification outbox row and does not roll back the
     * business transaction.
     */
    /**
     * Security notice sent after a multi-factor authentication change. Best
     * effort: callers must not fail the change when delivery fails.
     */
    void sendMfaChangedEmail(String toEmail, String event);

    /**
     * Security notice sent after a signed-in user changes their own password.
     * Best effort: callers must not fail the change when delivery fails.
     */
    void sendPasswordChangedEmail(TenantUser user);

    /** Security notice for a platform operator password change. */
    void sendPasswordChangedEmail(String email);

    void sendWorkflowEmail(
            java.util.UUID tenantId,
            String toEmail,
            String templateCode,
            String subject,
            String body);
}
