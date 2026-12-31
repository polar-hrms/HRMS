package com.polar.hrms.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.PropertySource;
import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class EmailVerificationDefaultsTest {

    @Test
    void verificationRequiredDefaultsTrueAndDevDefaultsFalseWhileProdForcesTrue() throws IOException {
        assertThat(property("application.yml", "app.email.verification-required"))
                .isEqualTo("${EMAIL_VERIFICATION_REQUIRED:true}");
        assertThat(property("application-dev.yml", "app.email.verification-required"))
                .isEqualTo("${EMAIL_VERIFICATION_REQUIRED:false}");
        assertThat(property("application-prod.yml", "app.email.verification-required"))
                .isEqualTo(true);
    }

    private Object property(String resource, String key) throws IOException {
        YamlPropertySourceLoader loader = new YamlPropertySourceLoader();
        List<PropertySource<?>> sources = loader.load("test", new ClassPathResource(resource));
        assertThat(sources).isNotEmpty();
        return sources.get(0).getProperty(key);
    }
}
