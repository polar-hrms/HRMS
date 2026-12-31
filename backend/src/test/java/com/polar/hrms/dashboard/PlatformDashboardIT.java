package com.polar.hrms.dashboard;

import tools.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class PlatformDashboardIT extends DashboardITSupport {

    @Container
    protected static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:17"));

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        databaseProperties(registry, POSTGRES);
    }

    @Override
    protected PostgreSQLContainer<?> postgresContainer() {
        return POSTGRES;
    }

    @Test
    void platformAdminSeesTenantCountsAndRecentTenantsOnly() {
        Session first = registerAndLogin("dash-platform-one");
        Session second = registerAndLogin("dash-platform-two");
        Session platform = platformSession();

        ResponseEntity<JsonNode> response = dashboard(platform, "platform");

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode dashboard = response.getBody();
        long totalTenants = totalTenantCount();
        assertThat(totalTenants).isGreaterThanOrEqualTo(2);
        assertThat(dashboard.get("tenants").get("totalTenants").asLong())
                .isEqualTo(totalTenants);
        assertThat(dashboard.get("tenants").get("activeTenants").asLong())
                .isEqualTo(tenantCountByStatus(1));
        assertThat(dashboard.get("tenants").get("suspendedTenants").asLong())
                .isEqualTo(tenantCountByStatus(2));
        assertThat(dashboard.get("tenants").get("inactiveTenants").asLong())
                .isEqualTo(tenantCountByStatus(0));
        assertThat(dashboard.get("recentTenants").size())
                .isEqualTo((int) Math.min(5, totalTenants));

        List<String> slugs = new ArrayList<>();
        dashboard.get("recentTenants").forEach(node ->
                slugs.add(node.get("slug").asString()));
        assertThat(slugs).contains(first.slug(), second.slug());

        // No tenant business data may cross the platform boundary (D-24).
        assertThat(dashboard.has("employees")).isFalse();
        assertThat(dashboard.has("attendanceToday")).isFalse();
        assertThat(dashboard.has("leave")).isFalse();
        assertThat(dashboard.get("suspendedTenants")).isNotNull();
        assertThat(dashboard.size()).isEqualTo(3);
    }

    @Test
    void tenantStatusMapping() {
        registerAndLogin("dash-status-active");
        Session suspended = registerAndLogin("dash-status-suspended");
        Session inactive = registerAndLogin("dash-status-inactive");
        setTenantStatus(suspended.tenantId(), 2);
        setTenantStatus(inactive.tenantId(), 0);

        JsonNode platformDashboard = dashboard(platformSession(), "platform").getBody();
        JsonNode tenants = platformDashboard.get("tenants");

        assertThat(tenantCountByStatus(1)).isGreaterThanOrEqualTo(1);
        assertThat(tenants.get("activeTenants").asLong()).isEqualTo(tenantCountByStatus(1));
        assertThat(tenants.get("suspendedTenants").asLong())
                .isEqualTo(tenantCountByStatus(2));
        assertThat(tenants.get("inactiveTenants").asLong())
                .isEqualTo(tenantCountByStatus(0));
        assertThat(tenants.get("totalTenants").asLong()).isEqualTo(totalTenantCount());
        // DASH-009: a suspended tenant is listed, not only counted. Suspended
        // tenants have is_active=false, so this also proves the query does not
        // reuse the active-only lookup.
        List<String> suspendedSlugs = new ArrayList<>();
        platformDashboard.get("suspendedTenants").forEach(node ->
                suspendedSlugs.add(node.get("slug").asString()));
        assertThat(suspendedSlugs).contains(suspended.slug());
    }

    @Test
    void platformAdminIsForbiddenOnEveryTenantDashboard() {
        Session platform = platformSession();

        assertThat(dashboard(platform, "admin").getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(dashboard(platform, "manager").getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(dashboard(platform, "employee").getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void tenantAdminIsForbiddenOnPlatformDashboard() {
        Session admin = registerAndLogin("dash-platform-forbid");

        ResponseEntity<JsonNode> response = dashboard(admin, "platform");

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }
}
