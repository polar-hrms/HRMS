package com.polar.hrms.auth;

import com.icegreen.greenmail.util.GreenMail;
import com.icegreen.greenmail.util.ServerSetupTest;
import com.polar.hrms.auth.service.SmtpEmailService;
import com.polar.hrms.tenant.entity.TenantUser;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mail.javamail.JavaMailSenderImpl;

import java.util.Properties;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Exercises the exact prod-profile SMTP implementation against a real test
 * SMTP server. No Spring context and no real addresses are involved.
 */
class SmtpEmailIT {

    private GreenMail greenMail;

    @AfterEach
    void stopServer() {
        if (greenMail != null) {
            greenMail.stop();
        }
    }

    @Test
    void verificationEmailIsDeliveredToSmtpServer() throws Exception {
        greenMail = new GreenMail(ServerSetupTest.SMTP);
        greenMail.start();

        JavaMailSenderImpl sender = new JavaMailSenderImpl();
        sender.setHost("127.0.0.1");
        sender.setPort(greenMail.getSmtp().getPort());
        sender.setJavaMailProperties(new Properties());

        SmtpEmailService service = new SmtpEmailService(
                sender, "hr@polar.test", "https://hrms.polar.test");

        TenantUser user = new TenantUser(
                UUID.randomUUID(),
                UUID.randomUUID(),
                "employee@polar.test",
                "$2a$12$notarealhashnotarealhashnotarealhashnotarealhash",
                "Test Employee",
                false,
                UUID.randomUUID());

        service.sendVerificationEmail(user, "raw-verification-token");

        assertThat(greenMail.waitForIncomingEmail(5000, 1)).isTrue();
        MimeMessage[] messages = greenMail.getReceivedMessages();
        assertThat(messages).hasSize(1);
        assertThat(messages[0].getSubject()).isEqualTo("Verify your Polar HRMS email");
        assertThat(messages[0].getAllRecipients()[0].toString())
                .isEqualTo("employee@polar.test");
        assertThat(GreenMailUtil.body(messages[0]))
                .contains("https://hrms.polar.test/verify-email?token=raw-verification-token");
        assertThat(messages[0].getFrom()[0].toString()).isEqualTo("hr@polar.test");
    }

    private static final class GreenMailUtil {
        private GreenMailUtil() {
        }

        static String body(MimeMessage message) throws Exception {
            Object content = message.getContent();
            return content == null ? "" : content.toString();
        }
    }
}
