package com.polar.hrms.emp;

import tools.jackson.databind.JsonNode;
import com.polar.hrms.audit.Phase9ITSupport;
import com.polar.hrms.auth.dto.LoginResponse;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class EmployeeProvisioningIT extends Phase9ITSupport {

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
    void provisionAndDeprovisionAnEmployeeAccount() {
        Session admin = registerAndLogin("emp-provision");
        String email = "provision-" + admin.slug() + "@example.com";
        String employeeId = createEmployee(admin, email, "Pia", "Provision");

        JsonNode before = employeeDetail(admin, employeeId);
        assertThat(before.get("provisioned").asBoolean()).isFalse();
        assertThat(before.get("tenantUserId").isNull()).isTrue();

        ResponseEntity<JsonNode> provisioned = exchange(
                HttpMethod.POST,
                "/api/v1/employees/" + employeeId + "/provision-user",
                null,
                admin.token());
        assertThat(provisioned.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String tenantUserId = provisioned.getBody().get("tenantUserId").asString();
        assertThat(tenantUserId).isNotBlank();
        assertThat(provisioned.getBody().get("email").asString()).isEqualTo(email);
        assertThat(provisioned.getBody().get("onboardingEmailSent").asBoolean()).isTrue();

        JsonNode after = employeeDetail(admin, employeeId);
        assertThat(after.get("provisioned").asBoolean()).isTrue();
        assertThat(after.get("tenantUserId").asString()).isEqualTo(tenantUserId);

        // The random placeholder password can never be used to sign in.
        ResponseEntity<LoginResponse> loginBeforeOnboarding = restTemplate.exchange(
                "/api/v1/auth/login",
                HttpMethod.POST,
                new HttpEntity<>(Map.of("email", email, "password", PASSWORD), jsonHeaders(null)),
                LoginResponse.class);
        assertThat(loginBeforeOnboarding.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);

        ResponseEntity<JsonNode> duplicate = exchange(
                HttpMethod.POST,
                "/api/v1/employees/" + employeeId + "/provision-user",
                null,
                admin.token());
        assertThat(duplicate.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(duplicate.getBody().get("code").asString())
                .isEqualTo("EMPLOYEE_ALREADY_PROVISIONED");

        JsonNode provisionAudit = auditEvents(
                admin, "action=EMPLOYEE_USER_PROVISIONED&entityId=" + employeeId);
        assertThat(provisionAudit.get("totalElements").asLong()).isEqualTo(1);
        assertThat(provisionAudit.get("content").get(0)
                .get("safeMetadata").get("tenantUserId").asString()).isEqualTo(tenantUserId);

        ResponseEntity<Void> deprovisioned = restTemplate.exchange(
                "/api/v1/employees/" + employeeId + "/deprovision-user",
                HttpMethod.POST,
                new HttpEntity<>(jsonHeaders(admin.token())),
                Void.class);
        assertThat(deprovisioned.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        JsonNode cleared = employeeDetail(admin, employeeId);
        assertThat(cleared.get("provisioned").asBoolean()).isFalse();
        assertThat(cleared.get("tenantUserId").isNull()).isTrue();
        assertThat(auditCount(admin, "EMPLOYEE_USER_DEPROVISIONED")).isEqualTo(1);

        ResponseEntity<JsonNode> notProvisioned = exchange(
                HttpMethod.POST,
                "/api/v1/employees/" + employeeId + "/deprovision-user",
                null,
                admin.token());
        assertThat(notProvisioned.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(notProvisioned.getBody().get("code").asString())
                .isEqualTo("EMPLOYEE_NOT_PROVISIONED");
    }

    @Test
    void provisioningRequiresTheDedicatedPermission() {
        Session admin = registerAndLogin("emp-provision-guard");
        String employeeId = createEmployee(
                admin, "provision-guard-" + admin.slug() + "@example.com", "Gus", "Guard");
        Session employee = createTenantUserWithRole(
                POSTGRES, admin,
                "provision-guard-user-" + admin.slug() + "@example.com",
                "EMPLOYEE", "Evan", "Employee");

        assertThat(exchange(
                HttpMethod.POST,
                "/api/v1/employees/" + employeeId + "/provision-user",
                null,
                employee.token())
                .getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }
}
