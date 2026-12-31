package com.polar.hrms.auth.service;

import com.polar.hrms.platform.service.NotificationTemplateResolver;
import com.polar.hrms.tenant.entity.TenantUser;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

/**
 * Development/test email delivery. The raw token is logged only to the
 * dedicated EMAIL_LINK logger so it never appears in the ordinary application
 * log stream. Phase 9 replaces this with real SMTP delivery.
 */
@Service
@Profile("!prod")
public class LoggingEmailService implements EmailService {

    private static final Logger emailLinkLog = LoggerFactory.getLogger("EMAIL_LINK");

    private final EmailCaptureService captureService;
    private final String frontendBaseUrl;
    private final NotificationTemplateResolver templateResolver;

    public LoggingEmailService(
            EmailCaptureService captureService,
            @Value("${app.auth.frontend-base-url:http://localhost:15173}") String frontendBaseUrl,
            NotificationTemplateResolver templateResolver) {
        this.captureService = captureService;
        this.frontendBaseUrl = frontendBaseUrl;
        this.templateResolver = templateResolver;
    }

    @Override
    public void sendVerificationEmail(TenantUser user, String rawToken) {
        String link = frontendBaseUrl + "/verify-email?token=" + rawToken;
        emailLinkLog.info("[{}] to={} link={}", subject(user.getTenantId(), "EMAIL_VERIFICATION",
                "Verify your Polar HRMS email"), user.getEmail(), link);
        captureService.record(user.getEmail(), "EMAIL_VERIFICATION", rawToken, link);
    }

    @Override
    public void sendPasswordResetEmail(TenantUser user, String rawToken) {
        String link = frontendBaseUrl + "/reset-password?token=" + rawToken;
        emailLinkLog.info("[{}] to={} link={}", subject(user.getTenantId(), "PASSWORD_RESET",
                "Reset your Polar HRMS password"), user.getEmail(), link);
        captureService.record(user.getEmail(), "PASSWORD_RESET", rawToken, link);
    }

    @Override
    public void sendOnboardingEmail(TenantUser user, String rawToken) {
        String link = frontendBaseUrl + "/onboarding?token=" + rawToken;
        emailLinkLog.info("[{}] to={} link={}", subject(user.getTenantId(), "EMPLOYEE_ONBOARDING",
                "Welcome to Polar HRMS - set your password"), user.getEmail(), link);
        captureService.record(user.getEmail(), "EMPLOYEE_ONBOARDING", rawToken, link);
    }

    @Override
    public void sendMfaChangedEmail(String toEmail, String event) {
        emailLinkLog.info("[MFA_CHANGED] event={} notice queued", event);
        captureService.record(toEmail, "MFA_" + event, null, null);
    }

    @Override
    public void sendPasswordChangedEmail(TenantUser user) {
        emailLinkLog.info("[PASSWORD_CHANGED] notice queued");
        captureService.record(user.getEmail(), "PASSWORD_CHANGED", null, null);
    }

    @Override
    public void sendPasswordChangedEmail(String email) {
        emailLinkLog.info("[PASSWORD_CHANGED] notice queued");
        captureService.record(email, "PASSWORD_CHANGED", null, null);
    }

    @Override
    public void sendWorkflowEmail(
            java.util.UUID tenantId,
            String toEmail,
            String templateCode,
            String subject,
            String body) {
        // Workflow bodies can contain names and dates. Log only routing facts
        // so personal data never reaches the application log stream.
        emailLinkLog.info("[{}] tenant={} workflow notification rendered", templateCode, tenantId);
        captureService.record(toEmail, templateCode, null, null);
    }

    private String subject(java.util.UUID tenantId, String code, String fallback) {
        return templateResolver.resolve(tenantId, code, "EMAIL", "en", java.util.Map.of())
                .map(NotificationTemplateResolver.Rendered::subject)
                .filter(value -> value != null && !value.isBlank())
                .orElse(fallback);
    }
}
