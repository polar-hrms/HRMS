package com.polar.hrms.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.mock.env.MockEnvironment;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * SEC-005: production-only flags must not be enabled under a non-prod profile.
 */
@ExtendWith(OutputCaptureExtension.class)
class StartupConfigValidatorTest {

    @Test
    void missingRequiredVariableMessageNamesVariableAndNeverItsValue() {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("dev");
        environment.setProperty("DB_URL", "jdbc:postgresql://localhost:5440/polar_hrms");
        environment.setProperty("DB_USERNAME", "polar_app");
        environment.setProperty("DB_PASSWORD", "super-secret-value-123");
        environment.setProperty("APP_DB_RUNTIME_USERNAME", "polar_runtime");
        environment.setProperty("APP_DB_RUNTIME_PASSWORD", "runtime-secret-456");
        environment.setProperty("APP_ENCRYPTION_MASTER_KEY",
                "cG9sYXItaHJtcy10ZXN0LW9ubHktYWVzLWtleS0zMmI=");

        BeanFactoryPostProcessor validator =
                StartupConfigValidator.startupEnvironmentValidator(environment);

        assertThatThrownBy(() -> validator.postProcessBeanFactory(new DefaultListableBeanFactory()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("JWT_SECRET")
                .hasMessageNotContaining("super-secret-value-123")
                .hasMessageNotContaining("runtime-secret-456");
    }

    @Test
    void shortJwtSecretMessageNamesVariableAndNeverItsValue() {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("dev");
        environment.setProperty("DB_URL", "jdbc:postgresql://localhost:5440/polar_hrms");
        environment.setProperty("DB_USERNAME", "polar_app");
        environment.setProperty("DB_PASSWORD", "super-secret-value-123");
        environment.setProperty("APP_DB_RUNTIME_USERNAME", "polar_runtime");
        environment.setProperty("APP_DB_RUNTIME_PASSWORD", "runtime-secret-456");
        environment.setProperty("APP_ENCRYPTION_MASTER_KEY",
                "cG9sYXItaHJtcy10ZXN0LW9ubHktYWVzLWtleS0zMmI=");
        environment.setProperty("JWT_SECRET", "short-secret");

        BeanFactoryPostProcessor validator =
                StartupConfigValidator.startupEnvironmentValidator(environment);

        assertThatThrownBy(() -> validator.postProcessBeanFactory(new DefaultListableBeanFactory()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("JWT_SECRET")
                .hasMessageNotContaining("short-secret");
    }

    @Test
    void prodProfileRejectsPlaceholderSecretsAndNamesOnlyVariables() {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("prod");
        environment.setProperty("JWT_SECRET", "ci-only-test-jwt-secret-0123456789abcdef");
        environment.setProperty("DB_PASSWORD", "change-me");
        environment.setProperty("APP_DB_RUNTIME_PASSWORD", "your_secure_password_here");
        environment.setProperty("APP_PLATFORM_ADMIN_PASSWORD", "change-me");
        environment.setProperty("MAIL_PASSWORD", "change-me");
        environment.setProperty("APP_ENCRYPTION_MASTER_KEY",
                "drDuw5vrRXypvq7KfKilnNKxFMxn5g+tCHPNdaUe/Kc=");

        assertThatThrownBy(() -> StartupConfigValidator.assertProdSecretsNotPlaceholders(environment))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("JWT_SECRET")
                .hasMessageContaining("DB_PASSWORD")
                .hasMessageContaining("APP_DB_RUNTIME_PASSWORD")
                .hasMessageContaining("APP_PLATFORM_ADMIN_PASSWORD")
                .hasMessageContaining("MAIL_PASSWORD")
                .hasMessageContaining("APP_ENCRYPTION_MASTER_KEY")
                .hasMessageNotContaining("ci-only-test-jwt-secret")
                .hasMessageNotContaining("change-me")
                .hasMessageNotContaining("your_secure_password_here")
                .hasMessageNotContaining("drDuw5vrRXypvq7KfKilnNKxFMxn5g");
    }

    @Test
    void prodProfileAcceptsNonPlaceholderSecrets() {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("prod");
        environment.setProperty("JWT_SECRET", "real-random-jwt-signing-material-0123456789");
        environment.setProperty("DB_PASSWORD", "real-db-owner-password-xyz");
        environment.setProperty("APP_DB_RUNTIME_PASSWORD", "real-runtime-password-xyz");
        environment.setProperty("APP_PLATFORM_ADMIN_PASSWORD", "real-platform-admin-password");
        environment.setProperty("MAIL_PASSWORD", "real-smtp-password");
        environment.setProperty("APP_ENCRYPTION_MASTER_KEY",
                "MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=");

        assertThatCode(() -> StartupConfigValidator.assertProdSecretsNotPlaceholders(environment))
                .doesNotThrowAnyException();
    }

    @Test
    void nonProdProfileAllowsPlaceholders() {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("dev");
        environment.setProperty("DB_PASSWORD", "change-me");
        environment.setProperty("JWT_SECRET", "ci-only-test-jwt-secret-0123456789abcdef");

        assertThatCode(() -> StartupConfigValidator.assertProdSecretsNotPlaceholders(environment))
                .doesNotThrowAnyException();
    }

    @Test
    void prodFlagsOutsideProdProfileFailFast() {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("staging");
        environment.setProperty("server.ssl.enabled", "true");

        assertThatThrownBy(() -> StartupConfigValidator.assertProfileMatchesHardening(environment))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("require the 'prod' profile")
                .hasMessageContaining("staging");
    }

    @Test
    void secureRefreshCookieOutsideProdProfileFailsFast() {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("dev");
        environment.setProperty("app.auth.refresh-cookie-secure", "true");

        assertThatThrownBy(() -> StartupConfigValidator.assertProfileMatchesHardening(environment))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("app.auth.refresh-cookie-secure=true");
    }

    @Test
    void prodProfileWithSecureCookieAndTlsIsAccepted() {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("prod");
        environment.setProperty("server.ssl.enabled", "true");
        environment.setProperty("app.auth.refresh-cookie-secure", "true");

        assertThatCode(() -> StartupConfigValidator.assertProfileMatchesHardening(environment))
                .doesNotThrowAnyException();
    }

    @Test
    void devProfileWithoutProdFlagsIsAccepted() {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("dev");

        assertThatCode(() -> StartupConfigValidator.assertProfileMatchesHardening(environment))
                .doesNotThrowAnyException();
    }

    @Test
    void prodProfileRejectsDisabledEmailVerification() {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("prod");
        environment.setProperty("app.email.verification-required", "false");

        assertThatThrownBy(() -> StartupConfigValidator.assertEmailVerificationPolicy(environment))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("app.email.verification-required=false")
                .hasMessageContaining("prod");
    }

    @Test
    void prodProfileAcceptsRequiredEmailVerification() {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("prod");
        environment.setProperty("app.email.verification-required", "true");

        assertThatCode(() -> StartupConfigValidator.assertEmailVerificationPolicy(environment))
                .doesNotThrowAnyException();
    }

    @Test
    void prodProfileRejectsBlankStorageRoot() {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("prod");
        environment.setProperty("app.storage.root", "");

        assertThatThrownBy(() -> StartupConfigValidator.assertStorageRoot(environment))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("APP_STORAGE_ROOT must be set");
    }

    @Test
    void prodProfileRejectsTemporaryStorageRoot() {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("prod");
        environment.setProperty("APP_STORAGE_ROOT",
                java.nio.file.Paths.get(System.getProperty("java.io.tmpdir"), "polar-hrms-storage")
                        .toString());

        assertThatThrownBy(() -> StartupConfigValidator.assertStorageRoot(environment))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("temporary directory");
    }

    @Test
    void prodProfileRejectsTmpLiteralStorageRoot() {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("prod");
        environment.setProperty("APP_STORAGE_ROOT", "/tmp/polar-hrms-storage");

        assertThatThrownBy(() -> StartupConfigValidator.assertStorageRoot(environment))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("temporary directory");
    }

    @Test
    void prodProfileAcceptsPersistentStorageRoot() {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("prod");
        environment.setProperty("APP_STORAGE_ROOT", "/var/lib/polar-hrms/storage");

        assertThatCode(() -> StartupConfigValidator.assertStorageRoot(environment))
                .doesNotThrowAnyException();
    }

    @Test
    void nonProdProfileWarnsWhenStorageRootIsBlank(CapturedOutput output) {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("dev");

        assertThatCode(() -> StartupConfigValidator.assertStorageRoot(environment))
                .doesNotThrowAnyException();
        org.assertj.core.api.Assertions.assertThat(output.getAll())
                .contains("APP_STORAGE_ROOT is not set");
    }

    @Test
    void nonProdProfileRejectsTemporaryStorageRoot() {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("dev");
        environment.setProperty("APP_STORAGE_ROOT",
                java.nio.file.Paths.get(System.getProperty("java.io.tmpdir"), "polar-hrms-storage")
                        .toString());

        assertThatThrownBy(() -> StartupConfigValidator.assertStorageRoot(environment))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("APP_STORAGE_ROOT")
                .hasMessageContaining("temporary directory");
    }

    @Test
    void nonProdProfileRejectsBlankEncryptionKey() {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("dev");

        assertThatThrownBy(() -> StartupConfigValidator.assertEncryptionKey(environment))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("APP_ENCRYPTION_MASTER_KEY")
                .hasMessageContaining("every profile");
    }

    @Test
    void compromisedDevelopmentEncryptionKeyIsRejectedInEveryProfile() {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("dev");
        environment.setProperty("APP_ENCRYPTION_MASTER_KEY",
                "drDuw5vrRXypvq7KfKilnNKxFMxn5g+tCHPNdaUe/Kc=");

        assertThatThrownBy(() -> StartupConfigValidator.assertEncryptionKey(environment))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("APP_ENCRYPTION_MASTER_KEY")
                .hasMessageContaining("compromised")
                .hasMessageNotContaining("drDuw5vrRXypvq7KfKilnNKxFMxn5g");
    }

    @Test
    void validEncryptionKeyIsAccepted() {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("dev");
        environment.setProperty("APP_ENCRYPTION_MASTER_KEY",
                "MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=");

        assertThatCode(() -> StartupConfigValidator.assertEncryptionKey(environment))
                .doesNotThrowAnyException();
    }

    @Test
    void invalidEncryptionKeyFailsNamingVariableOnly() {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("dev");
        environment.setProperty("APP_ENCRYPTION_MASTER_KEY", "not-a-base64-key-value");

        assertThatThrownBy(() -> StartupConfigValidator.assertEncryptionKey(environment))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("APP_ENCRYPTION_MASTER_KEY")
                .hasMessageNotContaining("not-a-base64-key-value");
    }

    @Test
    void encryptionKeyWithWrongDecodedLengthFails() {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("dev");
        environment.setProperty("APP_ENCRYPTION_MASTER_KEY", "c2hvcnQ=" );

        assertThatThrownBy(() -> StartupConfigValidator.assertEncryptionKey(environment))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("APP_ENCRYPTION_MASTER_KEY")
                .hasMessageContaining("32 bytes")
                .hasMessageNotContaining("c2hvcnQ=");
    }

    @Test
    void prodProfileRejectsBlankEncryptionKey() {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("prod");

        assertThatThrownBy(() -> StartupConfigValidator.assertEncryptionKey(environment))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("APP_ENCRYPTION_MASTER_KEY")
                .hasMessageContaining("every profile");
    }

    @Test
    void devProfileAllowsDisabledEmailVerification() {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("dev");
        environment.setProperty("app.email.verification-required", "false");

        assertThatCode(() -> StartupConfigValidator.assertEmailVerificationPolicy(environment))
                .doesNotThrowAnyException();
    }

    @Test
    void prodProfileRejectsSimulatedPayments() {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("prod");
        environment.setProperty("app.billing.simulation-enabled", "true");
        environment.setProperty("app.billing.simulated-secret", "explicit-test-secret");

        assertThatThrownBy(() -> StartupConfigValidator.assertBillingSafety(environment))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("BILLING_SIMULATION_ENABLED=true")
                .hasMessageContaining("prod");
    }

    @Test
    void prodProfileRejectsRazorpayTestKeys() {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("prod");
        environment.setProperty("app.billing.razorpay-key-id", "rzp_test_example");
        environment.setProperty("app.billing.razorpay-key-secret", "test-secret");

        assertThatThrownBy(() -> StartupConfigValidator.assertBillingSafety(environment))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("test-mode")
                .hasMessageContaining("prod");
    }

    @Test
    void liveRazorpayKeysAreRefusedInEveryProfile() {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("dev");
        environment.setProperty("app.billing.razorpay-key-id", "rzp_live_example");
        environment.setProperty("app.billing.razorpay-key-secret", "live-secret");

        assertThatThrownBy(() -> StartupConfigValidator.assertBillingSafety(environment))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("rzp_live_");
    }

    @Test
    void simulationRequiresAnExplicitSecret() {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("dev");
        environment.setProperty("app.billing.simulation-enabled", "true");
        environment.setProperty("app.billing.simulated-secret", "");

        assertThatThrownBy(() -> StartupConfigValidator.assertBillingSafety(environment))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("BILLING_SIMULATED_SECRET")
                .hasMessageContaining("no default");
    }

    @Test
    void devProfileAcceptsDisabledSimulationAndTestKeys() {
        MockEnvironment devSimulation = new MockEnvironment();
        devSimulation.setActiveProfiles("dev");
        assertThatCode(() -> StartupConfigValidator.assertBillingSafety(devSimulation))
                .doesNotThrowAnyException();

        MockEnvironment devTestKeys = new MockEnvironment();
        devTestKeys.setActiveProfiles("dev");
        devTestKeys.setProperty("app.billing.razorpay-key-id", "rzp_test_example");
        devTestKeys.setProperty("app.billing.razorpay-key-secret", "test-secret");
        assertThatCode(() -> StartupConfigValidator.assertBillingSafety(devTestKeys))
                .doesNotThrowAnyException();
    }
}
