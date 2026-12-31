package com.polar.hrms.platform.config;

import com.polar.hrms.platform.repository.PlatformUserRepository;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import java.util.Arrays;

/**
 * Refuses to start the prod profile while the seeded platform administrator
 * still uses the migration placeholder instead of a real BCrypt hash.
 */
@Component
@Order(Ordered.LOWEST_PRECEDENCE)
public class PlatformAdminSeedGuard implements ApplicationRunner {

    public static final String PLACEHOLDER_PASSWORD_HASH = "CHANGE_ME_AT_RUNTIME";

    private final Environment environment;
    private final PlatformUserRepository platformUserRepository;

    public PlatformAdminSeedGuard(
            Environment environment,
            PlatformUserRepository platformUserRepository) {
        this.environment = environment;
        this.platformUserRepository = platformUserRepository;
    }

    @Override
    public void run(ApplicationArguments args) {
        boolean prodProfile = Arrays.asList(environment.getActiveProfiles()).contains("prod");
        if (prodProfile && platformUserRepository.existsByPasswordHash(PLACEHOLDER_PASSWORD_HASH)) {
            throw new IllegalStateException(
                    "Refusing to start in the prod profile: the seeded platform administrator still has "
                            + "password_hash='" + PLACEHOLDER_PASSWORD_HASH + "'. Provision a real platform "
                            + "administrator credential before starting production.");
        }
    }
}
