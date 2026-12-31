package com.polar.hrms.platform.config;

import com.polar.hrms.audit.service.AuditService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * Task 1: APP_PLATFORM_MFA_REQUIRED=false is an explicit weakening of platform
 * operator security. Log a startup warning and write a platform audit event so
 * every start without mandatory platform MFA is recorded.
 */
@Component
@Order(Ordered.LOWEST_PRECEDENCE)
public class PlatformMfaPolicyStartup implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(PlatformMfaPolicyStartup.class);

    private final boolean platformMfaRequired;
    private final AuditService auditService;

    public PlatformMfaPolicyStartup(
            @Value("${app.platform.mfa-required:true}") boolean platformMfaRequired,
            AuditService auditService) {
        this.platformMfaRequired = platformMfaRequired;
        this.auditService = auditService;
    }

    @Override
    public void run(String... args) {
        if (platformMfaRequired) {
            return;
        }
        log.warn("APP_PLATFORM_MFA_REQUIRED=false: platform operator MFA is optional for this "
                + "deployment. Platform operators can sign in and step up with their password.");
        auditService.recordPlatformSystemEvent(
                "PLATFORM_MFA_OPTIONAL",
                "PLATFORM_SETTING",
                null,
                Map.of("mfaRequired", false));
    }
}
