package com.polar.hrms.platform.service;

import com.polar.hrms.platform.config.PlatformAdminSeedGuard;
import com.polar.hrms.platform.entity.PlatformUser;
import com.polar.hrms.platform.repository.PlatformUserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.core.env.Environment;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.Arrays;

/**
 * PADM-003: seeds the platform administrator credential from
 * APP_PLATFORM_ADMIN_EMAIL and APP_PLATFORM_ADMIN_PASSWORD only while the
 * migration placeholder is still present. After the credential is in use,
 * an environment password does not overwrite an in-app password change unless
 * APP_PLATFORM_ADMIN_FORCE_SYNC=true is set explicitly. Runs before
 * {@link PlatformAdminSeedGuard} so a configured prod deployment can start.
 * No usable credential exists in a migration (PA-01).
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class PlatformAdminPasswordBootstrap implements CommandLineRunner {

    public static final String DEFAULT_ADMIN_EMAIL = "platform.admin@polar.local";

    private static final Logger log = LoggerFactory.getLogger(PlatformAdminPasswordBootstrap.class);

    private final PlatformUserRepository platformUserRepository;
    private final PasswordEncoder passwordEncoder;
    private final Environment environment;

    public PlatformAdminPasswordBootstrap(
            PlatformUserRepository platformUserRepository,
            PasswordEncoder passwordEncoder,
            Environment environment) {
        this.platformUserRepository = platformUserRepository;
        this.passwordEncoder = passwordEncoder;
        this.environment = environment;
    }

    @Override
    public void run(String... args) {
        String password = environment.getProperty("APP_PLATFORM_ADMIN_PASSWORD");
        String configuredEmail = environment.getProperty("APP_PLATFORM_ADMIN_EMAIL");
        String email = StringUtils.hasText(configuredEmail)
                ? configuredEmail.trim()
                : DEFAULT_ADMIN_EMAIL;

        if (StringUtils.hasText(password)) {
            PlatformUser platformUser = platformUserRepository.findFirstByOrderByCreatedAtAsc()
                    .orElseThrow(() -> new IllegalStateException(
                            "Platform administrator seed row is missing"));
            boolean placeholder = PlatformAdminSeedGuard.PLACEHOLDER_PASSWORD_HASH
                    .equals(platformUser.getPasswordHash());
            boolean forceSync = Boolean.parseBoolean(
                    environment.getProperty("APP_PLATFORM_ADMIN_FORCE_SYNC", "false"));
            if (!placeholder && !forceSync) {
                log.info("platform admin credential already initialized; environment password ignored");
                return;
            }
            boolean changed = false;
            if (!email.equalsIgnoreCase(platformUser.getEmail())) {
                platformUser.changeEmail(email);
                changed = true;
            }
            if (placeholder || forceSync) {
                if (!passwordEncoder.matches(password, platformUser.getPasswordHash())) {
                    platformUser.changePasswordHash(passwordEncoder.encode(password));
                    changed = true;
                }
            }
            if (changed) {
                platformUserRepository.saveAndFlush(platformUser);
            }
            log.info("platform admin credential initialized from environment");
            return;
        }

        boolean placeholderPresent = platformUserRepository.existsByPasswordHash(
                PlatformAdminSeedGuard.PLACEHOLDER_PASSWORD_HASH);
        if (!placeholderPresent) {
            return;
        }

        boolean prodProfile = Arrays.asList(environment.getActiveProfiles()).contains("prod");
        if (prodProfile) {
            // PlatformAdminSeedGuard performs the hard failure with the
            // actionable message. This warning keeps the sequence explicit.
            log.warn("APP_PLATFORM_ADMIN_PASSWORD is not set; prod startup will be refused while the placeholder remains");
        } else {
            log.warn("APP_PLATFORM_ADMIN_PASSWORD is not set; platform administrator login remains unavailable");
        }
    }
}
