package com.polar.hrms.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.PropertySource;
import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class DemoSeedDefaultsTest {

    @Test
    void demoSeedingDefaultsToDisabledAndPasswordComesFromEnvironment() throws IOException {
        YamlPropertySourceLoader loader = new YamlPropertySourceLoader();
        List<PropertySource<?>> sources =
                loader.load("application", new ClassPathResource("application.yml"));
        assertThat(sources).isNotEmpty();
        PropertySource<?> source = sources.get(0);
        assertThat(source.getProperty("app.demo.seed-enabled"))
                .isEqualTo("${DEMO_SEED_ENABLED:false}");
        assertThat(source.getProperty("app.demo.admin-password"))
                .isEqualTo("${DEMO_ADMIN_PASSWORD:}");
    }

    @Test
    void pendingStoryEndStaysInsideTheStartCalendarYear() {
        assertThat(DemoTenantBaselineProvisioner.storyEnd(LocalDate.of(2026, 12, 24)))
                .isEqualTo(LocalDate.of(2026, 12, 25));
        assertThat(DemoTenantBaselineProvisioner.storyEnd(LocalDate.of(2026, 12, 30)))
                .isEqualTo(LocalDate.of(2026, 12, 31));
        assertThat(DemoTenantBaselineProvisioner.storyEnd(LocalDate.of(2026, 12, 31)))
                .isEqualTo(LocalDate.of(2026, 12, 31));
    }
}
