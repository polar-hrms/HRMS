package com.polar.hrms.auth.service;

import com.polar.hrms.platform.service.NotificationTemplateResolver;
import com.polar.hrms.tenant.entity.TenantUser;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

/**
 * Production SMTP email delivery. Required MAIL_* configuration is validated
 * at startup by StartupConfigValidator.
 */
@Service
@Profile("prod")
public class SmtpEmailService implements EmailService {

    private final JavaMailSender mailSender;
    private final String fromAddress;
    private final String frontendBaseUrl;
    private final NotificationTemplateResolver templateResolver;

    public SmtpEmailService(
            JavaMailSender mailSender,
            String fromAddress,
            String frontendBaseUrl) {
        this(mailSender, fromAddress, frontendBaseUrl, null);
    }

    @Autowired
    public SmtpEmailService(
            JavaMailSender mailSender,
            @Value("${MAIL_FROM}") String fromAddress,
            @Value("${app.auth.frontend-base-url}") String frontendBaseUrl,
            NotificationTemplateResolver templateResolver) {
        this.mailSender = mailSender;
        this.fromAddress = fromAddress;
        this.frontendBaseUrl = frontendBaseUrl;
        this.templateResolver = templateResolver;
    }

    @Override
    public void sendVerificationEmail(TenantUser user, String rawToken) {
        String link = frontendBaseUrl + "/verify-email?token=" + rawToken;
        String name = user.getDisplayName();
        NotificationTemplateResolver.Rendered template = resolve(
                user.getTenantId(), "EMAIL_VERIFICATION", name, link, "24 hours");
        send(user.getEmail(),
                template == null ? "Verify your Polar HRMS email" : template.subject(),
                template == null
                        ? "Hello " + name + ",\n\n"
                                + "Verify your email address by opening this link:\n" + link + "\n\n"
                                + "This link expires in 24 hours.\n"
                        : template.body());
    }

    @Override
    public void sendPasswordResetEmail(TenantUser user, String rawToken) {
        String link = frontendBaseUrl + "/reset-password?token=" + rawToken;
        String name = user.getDisplayName();
        NotificationTemplateResolver.Rendered template = resolve(
                user.getTenantId(), "PASSWORD_RESET", name, link, "60 minutes");
        send(user.getEmail(),
                template == null ? "Reset your Polar HRMS password" : template.subject(),
                template == null
                        ? "Hello " + name + ",\n\n"
                                + "Reset your password by opening this link:\n" + link + "\n\n"
                                + "This link expires in 60 minutes. If you did not request this, ignore this email.\n"
                        : template.body());
    }

    @Override
    public void sendOnboardingEmail(TenantUser user, String rawToken) {
        String link = frontendBaseUrl + "/onboarding?token=" + rawToken;
        String name = user.getDisplayName();
        NotificationTemplateResolver.Rendered template = resolve(
                user.getTenantId(), "EMPLOYEE_ONBOARDING", name, link, "24 hours");
        send(user.getEmail(),
                template == null ? "Welcome to Polar HRMS - set your password" : template.subject(),
                template == null
                        ? "Hello " + name + ",\n\n"
                                + "Your employee account has been created. Set your password and verify your email by opening this link:\n"
                                + link + "\n\n"
                                + "This link expires in 24 hours.\n"
                        : template.body());
    }

    @Override
    public void sendMfaChangedEmail(String toEmail, String event) {
        send(toEmail,
                "Security settings changed for your Polar HRMS account",
                "Multi-factor authentication was changed (" + event + "). "
                        + "If you did not make this change, contact your administrator immediately.");
    }

    @Override
    public void sendPasswordChangedEmail(TenantUser user) {
        send(user.getEmail(),
                "Your Polar HRMS password was changed",
                "Hello " + user.getDisplayName() + ",\n\n"
                        + "Your password was changed from your signed-in session. "
                        + "All other sessions were signed out. If you did not make this change, contact your administrator immediately.");
    }

    @Override
    public void sendPasswordChangedEmail(String email) {
        send(email,
                "Your Polar HRMS platform password was changed",
                "Your platform operator password was changed from your signed-in session. "
                        + "All other sessions were signed out. If you did not make this change, "
                        + "contact the platform owner immediately.");
    }

    @Override
    public void sendWorkflowEmail(
            java.util.UUID tenantId,
            String toEmail,
            String templateCode,
            String subject,
            String body) {
        send(toEmail,
                subject == null || subject.isBlank() ? templateCode : subject,
                body == null ? "" : body);
    }

    private NotificationTemplateResolver.Rendered resolve(
            java.util.UUID tenantId, String code, String name, String link, String expiry) {
        if (templateResolver == null) {
            return null;
        }
        return templateResolver.resolve(tenantId, code, "EMAIL", "en", java.util.Map.of(
                "name", name,
                "link", link,
                "expiry", expiry)).orElse(null);
    }

    private void send(String to, String subject, String body) {
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(fromAddress);
        message.setTo(to);
        message.setSubject(subject);
        message.setText(body);
        mailSender.send(message);
    }
}
