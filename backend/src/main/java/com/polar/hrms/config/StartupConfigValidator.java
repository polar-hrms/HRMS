package com.polar.hrms.config;

import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.util.StringUtils;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Locale;

/**
 * Validates required environment variables before any DataSource or JWT bean is
 * created. Missing values fail startup with an actionable message instead of
 * falling back to insecure defaults.
 */
@Configuration
public class StartupConfigValidator {

    private static final Logger log = LoggerFactory.getLogger(StartupConfigValidator.class);

    private static final int MIN_JWT_SECRET_BYTES = 32;

    private static final String PROD_PROFILE = "prod";

    private static final String DEV_LOCAL_MASTER_KEY = "drDuw5vrRXypvq7KfKilnNKxFMxn5g+tCHPNdaUe/Kc=";

    private static final List<String> PROD_SECRET_VARIABLES = List.of(
            "JWT_SECRET",
            "DB_PASSWORD",
            "APP_DB_RUNTIME_PASSWORD",
            "APP_PLATFORM_ADMIN_PASSWORD",
            "MAIL_PASSWORD",
            "APP_ENCRYPTION_MASTER_KEY"
    );

    private static final List<String> REQUIRED_VARIABLES = List.of(
            "DB_URL",
            "DB_USERNAME",
            "DB_PASSWORD",
            "APP_DB_RUNTIME_USERNAME",
            "APP_DB_RUNTIME_PASSWORD",
            "JWT_SECRET"
    );

    private static final List<String> REQUIRED_PROD_MAIL_VARIABLES = List.of(
            "MAIL_FROM",
            "MAIL_HOST",
            "MAIL_PORT",
            "MAIL_USERNAME",
            "MAIL_PASSWORD"
    );

    @Bean
    static BeanFactoryPostProcessor startupEnvironmentValidator(Environment environment) {
        return beanFactory -> {
            List<String> missing = new ArrayList<>(REQUIRED_VARIABLES.stream()
                    .filter(name -> !StringUtils.hasText(environment.getProperty(name)))
                    .toList());

            boolean prodProfile = Arrays.asList(environment.getActiveProfiles()).contains("prod");
            if (prodProfile) {
                missing.addAll(REQUIRED_PROD_MAIL_VARIABLES.stream()
                        .filter(name -> !StringUtils.hasText(environment.getProperty(name)))
                        .toList());
            }

            if (!missing.isEmpty()) {
                throw new IllegalStateException(
                        "Missing required environment variables: " + String.join(", ", missing)
                                + ". Copy backend/.env.example to backend/.env or export the variables before starting the backend.");
            }

            String jwtSecret = environment.getProperty("JWT_SECRET");
            if (jwtSecret != null
                    && jwtSecret.getBytes(StandardCharsets.UTF_8).length < MIN_JWT_SECRET_BYTES) {
                throw new IllegalStateException(
                        "JWT_SECRET must be at least " + MIN_JWT_SECRET_BYTES
                                + " bytes long (configured length: "
                                + jwtSecret.getBytes(StandardCharsets.UTF_8).length + " bytes).");
            }

            assertProfileMatchesHardening(environment);
            assertEmailVerificationPolicy(environment);
            assertEncryptionKey(environment);
            assertStorageRoot(environment);
            assertBillingSafety(environment);
            assertProdSecretsNotPlaceholders(environment);
        };
    }

    /**
     * Refuses documented placeholder secrets and passwords in the prod profile.
     * The error names only the variables, never their values.
     */
    static void assertProdSecretsNotPlaceholders(Environment environment) {
        boolean prodProfile = Arrays.asList(environment.getActiveProfiles())
                .contains(PROD_PROFILE);
        if (!prodProfile) {
            return;
        }
        List<String> placeholders = PROD_SECRET_VARIABLES.stream()
                .filter(name -> isPlaceholder(environment.getProperty(name)))
                .toList();
        if (!placeholders.isEmpty()) {
            throw new IllegalStateException(
                    "Placeholder values are refused in the 'prod' profile for: "
                            + String.join(", ", placeholders)
                            + ". Set real secret values for the named variables.");
        }
    }

    static boolean isPlaceholder(String value) {
        if (!StringUtils.hasText(value)) {
            return false;
        }
        String normalized = value.trim().toLowerCase(Locale.ROOT);
        if (normalized.equals(DEV_LOCAL_MASTER_KEY.toLowerCase(Locale.ROOT))) {
            return true;
        }
        if (normalized.startsWith("<") && normalized.endsWith(">")) {
            return true;
        }
        if (normalized.equals("change-me")
                || normalized.equals("change_me")
                || normalized.equals("changeme")
                || normalized.equals("replace-me")
                || normalized.equals("replace_me")
                || normalized.equals("your_secure_password_here")
                || normalized.equals("your_secure_password")
                || normalized.equals("password")
                || normalized.equals("secret")) {
            return true;
        }
        return normalized.startsWith("ci-only")
                || normalized.startsWith("change-me")
                || normalized.startsWith("replace-me")
                || normalized.startsWith("your_secure")
                || normalized.contains("placeholder");
    }

    /**
     * Billing safety: simulation is opt-in, has no default secret and is refused
     * in prod. Live Razorpay keys (rzp_live_) need the prod profile, the owner
     * switch app.billing.live-enabled=true, and (at runtime) LIVE mode with
     * confirmed real supplier fields and no dummy values.
     */
    static void assertBillingSafety(Environment environment) {
        boolean prodProfile = Arrays.asList(environment.getActiveProfiles())
                .contains(PROD_PROFILE);
        boolean simulationEnabled = Boolean.parseBoolean(environment.getProperty(
                "app.billing.simulation-enabled", "false"));
        boolean liveEnabled = Boolean.parseBoolean(environment.getProperty(
                "app.billing.live-enabled", "false"));
        String keyId = trim(environment.getProperty("app.billing.razorpay-key-id", ""));
        String keySecret = trim(environment.getProperty("app.billing.razorpay-key-secret", ""));
        String simulatedSecret = trim(environment.getProperty(
                "app.billing.simulated-secret", ""));

        if (keyId.startsWith("rzp_live_") || keySecret.startsWith("rzp_live_")) {
            if (!prodProfile || !liveEnabled) {
                throw new IllegalStateException(
                        "Live Razorpay keys (rzp_live_) are refused unless the 'prod' profile is active "
                                + "and the owner switch app.billing.live-enabled=true is set. "
                                + "Use Razorpay test-mode keys (rzp_test_) or leave the keys empty.");
            }
        }
        if (!keyId.isEmpty() && !keyId.startsWith("rzp_test_") && !keyId.startsWith("rzp_live_")) {
            throw new IllegalStateException(
                    "RAZORPAY_KEY_ID must be a Razorpay test-mode key (rzp_test_) or a live key "
                            + "(rzp_live_) with the owner switch, or left empty.");
        }
        if (prodProfile && simulationEnabled) {
            throw new IllegalStateException(
                    "BILLING_SIMULATION_ENABLED=true is not allowed in the 'prod' profile. "
                            + "Simulated payments are for local and test environments only.");
        }
        if (prodProfile && (keyId.startsWith("rzp_test_") || keySecret.startsWith("rzp_test_"))) {
            throw new IllegalStateException(
                    "Razorpay test-mode keys (rzp_test_) are refused in the 'prod' profile. "
                            + "Use real live keys only after they are enabled by the owner.");
        }
        if (simulationEnabled && simulatedSecret.isEmpty()) {
            throw new IllegalStateException(
                    "BILLING_SIMULATED_SECRET must be set when BILLING_SIMULATION_ENABLED=true; "
                            + "there is no default simulated secret.");
        }
    }

    private static String trim(String value) {
        return value == null ? "" : value.trim();
    }

    /**
     * Email verification is mandatory in production and optional in non-prod
     * profiles (dev defaults it off for local onboarding). The prod profile
     * forces the property to true in application-prod.yml; this assertion is a
     * belt-and-braces guard against an explicit override. The effective value
     * is logged at startup so operators can see the mode without reading code.
     */
    static void assertEmailVerificationPolicy(Environment environment) {
        boolean prodProfile = Arrays.asList(environment.getActiveProfiles())
                .contains(PROD_PROFILE);
        boolean verificationRequired = environment.getProperty(
                "app.email.verification-required", Boolean.class, true);

        if (prodProfile && !verificationRequired) {
            throw new IllegalStateException(
                    "app.email.verification-required=false is not allowed in the 'prod' profile; "
                            + "email verification is mandatory in production.");
        }

        if (prodProfile) {
            log.info("Email verification required: true (prod profile; cannot be disabled)");
        } else {
            log.info("Email verification required: {} (non-prod profile; set EMAIL_VERIFICATION_REQUIRED to override)",
                    verificationRequired);
        }
    }

    /**
     * Validates APP_ENCRYPTION_MASTER_KEY when supplied. The dev profile uses a
     * documented local-only default when it is blank; all other profiles must
     * set a real 32-byte base64 key. Errors name only the variable.
     */
    static void assertEncryptionKey(Environment environment) {
        boolean prodProfile = Arrays.asList(environment.getActiveProfiles())
                .contains(PROD_PROFILE);
        String configured = environment.getProperty("APP_ENCRYPTION_MASTER_KEY");
        if (!StringUtils.hasText(configured)) {
            if (prodProfile) {
                throw new IllegalStateException(
                        "APP_ENCRYPTION_MASTER_KEY must be set to a base64-encoded 32-byte key "
                                + "in the 'prod' profile.");
            }
            log.warn("APP_ENCRYPTION_MASTER_KEY is not set; the dev profile uses the "
                    + "documented local-only default key. Existing encrypted data is readable "
                    + "only with that key; set a real key outside dev.");
            return;
        }
        byte[] decoded;
        try {
            decoded = Base64.getDecoder().decode(configured.trim());
        } catch (IllegalArgumentException exception) {
            throw new IllegalStateException(
                    "APP_ENCRYPTION_MASTER_KEY is not valid base64; set a base64-encoded "
                            + "32-byte key.");
        }
        if (decoded.length != 32) {
            throw new IllegalStateException(
                    "APP_ENCRYPTION_MASTER_KEY must decode to exactly 32 bytes; "
                            + "configured length: " + decoded.length + " bytes.");
        }
    }

    /**
     * Stored files must not silently land in the system temp directory, which is
     * lost on reboot or host replacement. Production fails when the root is
     * blank; non-production warns because the launcher requires the variable
     * and the dev fallback is temporary. Any profile refuses an explicit temp
     * path.
     */
    static void assertStorageRoot(Environment environment) {
        boolean prodProfile = Arrays.asList(environment.getActiveProfiles())
                .contains(PROD_PROFILE);
        String configured = environment.getProperty("APP_STORAGE_ROOT");
        if (!StringUtils.hasText(configured)) {
            configured = environment.getProperty("app.storage.root");
        }
        if (!StringUtils.hasText(configured)) {
            if (prodProfile) {
                throw new IllegalStateException(
                        "APP_STORAGE_ROOT must be set to a persistent directory in the 'prod' profile; "
                                + "the default temporary storage folder is not allowed in production.");
            }
            log.warn("APP_STORAGE_ROOT is not set; stored files use a temporary folder "
                    + "under the system temp directory and can be lost. Set an absolute "
                    + "persistent path in backend/.env and database/.env.");
            return;
        }
        String trimmed = configured.trim();
        Path root = Paths.get(trimmed).toAbsolutePath().normalize();
        Path tempRoot = Paths.get(System.getProperty("java.io.tmpdir"))
                .toAbsolutePath().normalize();
        String portable = trimmed.replace('\\', '/');
        if (root.startsWith(tempRoot)
                || portable.equals("/tmp")
                || portable.startsWith("/tmp/")) {
            throw new IllegalStateException(
                    "APP_STORAGE_ROOT must not be inside the system temporary directory "
                            + "('" + tempRoot + "'); set a persistent path.");
        }
        log.info("Stored-file root: {} (profile: {})", root,
                Arrays.toString(environment.getActiveProfiles()));
    }

    /**
     * SEC-005: the security baseline (HSTS, CSP, tenant-header rejection,
     * secure refresh cookie) is keyed off the literal {@code prod} profile.
     * A deployment that enables TLS or the secure refresh cookie while running
     * any other profile would silently lose that baseline, so startup fails
     * with an actionable message instead.
     */
    static void assertProfileMatchesHardening(Environment environment) {
        boolean prodProfile = Arrays.asList(environment.getActiveProfiles())
                .contains(PROD_PROFILE);
        boolean sslEnabled = environment.getProperty(
                "server.ssl.enabled", Boolean.class, false);
        boolean secureRefreshCookie = environment.getProperty(
                "app.auth.refresh-cookie-secure", Boolean.class, false);

        if (prodProfile) {
            if (!sslEnabled || !secureRefreshCookie) {
                log.warn("Active profile is 'prod' but server.ssl.enabled={} and "
                                + "app.auth.refresh-cookie-secure={}; confirm TLS terminates "
                                + "at a trusted proxy and the refresh cookie is secure in prod.",
                        sslEnabled, secureRefreshCookie);
            }
            return;
        }

        if (sslEnabled || secureRefreshCookie) {
            throw new IllegalStateException(
                    "server.ssl.enabled=" + sslEnabled
                            + " and app.auth.refresh-cookie-secure=" + secureRefreshCookie
                            + " require the 'prod' profile, but the active profiles are "
                            + Arrays.toString(environment.getActiveProfiles())
                            + ". Production hardening (HSTS, CSP, tenant-header rejection) "
                            + "is applied only for the literal 'prod' profile; set "
                            + "SPRING_PROFILES_ACTIVE=prod or disable the prod-only flags.");
        }
    }
}
