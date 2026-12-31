package com.polar.hrms.tenant;

import com.polar.hrms.att.AttendanceITSupport;
import com.polar.hrms.auth.dto.LoginResponse;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;
import tools.jackson.databind.JsonNode;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * GAP-M1-05: custom roles, permission writes, escalation ceiling and isolation.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class TenantRoleAdminIT extends AttendanceITSupport {

    @Container
    protected static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:17"));

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        databaseProperties(registry, POSTGRES);
    }

    @Test
    void managesCustomRolesAssignsUsersBlocksEscalationAndIsolatesTenants() {
        Session admin = registerAndLogin("role-admin");
        String employeeEmail = "role-emp-" + admin.slug() + "@example.com";
        Session employee = createTenantUserWithRole(
                POSTGRES, admin, employeeEmail, "EMPLOYEE", "Cara", "Role");
        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        UUID employeeUserId = owner.queryForObject(
                "SELECT tenant_user_id FROM polar_tenant.tenant_users "
                        + "WHERE tenant_id = ? AND email = ?",
                UUID.class, admin.tenantId(), employeeEmail);

        // Create custom role with two permissions inside the admin's set.
        ResponseEntity<JsonNode> created = exchange(HttpMethod.POST,
                "/api/v1/tenant/roles",
                Map.of("code", "AUDITOR", "name", "Auditor",
                        "permissionCodes", List.of("AUDIT_LOG_READ", "TENANT_SETTINGS_MANAGE")),
                admin.token());
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(created.getBody().get("roleCode").asString()).isEqualTo("AUDITOR");
        assertThat(created.getBody().get("permissions").size()).isEqualTo(2);

        ResponseEntity<JsonNode> roles = exchange(HttpMethod.GET,
                "/api/v1/tenant/roles", null, admin.token());
        assertThat(roles.getBody().valueStream().anyMatch(row ->
                "AUDITOR".equals(row.get("roleCode").asString())
                        && "CUSTOM".equals(row.get("type").asString()))).isTrue();

        // System roles are immutable; employees cannot manage roles.
        ResponseEntity<JsonNode> systemUpdate = exchange(HttpMethod.PUT,
                "/api/v1/tenant/roles/TENANT_ADMIN",
                Map.of("name", "Hijack"), admin.token());
        assertThat(systemUpdate.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(systemUpdate.getBody().get("code").asString())
                .isEqualTo("SYSTEM_ROLE_IMMUTABLE");
        assertThat(exchange(HttpMethod.POST, "/api/v1/tenant/roles",
                Map.of("code", "SELFROLE", "name", "Self", "permissionCodes", List.of()),
                employee.token()).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        // Update the permission set and assign the custom role to the employee.
        ResponseEntity<JsonNode> updatedPermissions = exchange(HttpMethod.PUT,
                "/api/v1/tenant/roles/AUDITOR/permissions",
                Map.of("permissionCodes", List.of("AUDIT_LOG_READ")), admin.token());
        assertThat(updatedPermissions.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(updatedPermissions.getBody().get("permissions").size()).isEqualTo(1);
        ResponseEntity<JsonNode> assigned = exchange(HttpMethod.PUT,
                "/api/v1/tenant/users/" + employeeUserId + "/role",
                Map.of("roleCode", "AUDITOR"), admin.token());
        assertThat(assigned.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(assigned.getBody().get("roles").get(0).asString()).isEqualTo("AUDITOR");

        // The old EMPLOYEE token is still restricted; a fresh login gets the new permission.
        assertThat(exchange(HttpMethod.GET, "/api/v1/audit/events", null, employee.token())
                .getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        String freshToken = loginToken(employeeEmail);
        assertThat(exchange(HttpMethod.GET, "/api/v1/audit/events", null, freshToken)
                .getStatusCode()).isEqualTo(HttpStatus.OK);

        // An actor can only grant permissions they already hold.
        ResponseEntity<JsonNode> limitedRole = exchange(HttpMethod.POST,
                "/api/v1/tenant/roles",
                Map.of("code", "LIMITED", "name", "Limited",
                        "permissionCodes", List.of("TENANT_SETTINGS_MANAGE")),
                admin.token());
        assertThat(limitedRole.getStatusCode()).isEqualTo(HttpStatus.OK);
        String limitedEmail = "role-limited-" + admin.slug() + "@example.com";
        createTenantUserWithRole(POSTGRES, admin, limitedEmail, "EMPLOYEE", "Liam", "Limited");
        UUID limitedUserId = owner.queryForObject(
                "SELECT tenant_user_id FROM polar_tenant.tenant_users "
                        + "WHERE tenant_id = ? AND email = ?",
                UUID.class, admin.tenantId(), limitedEmail);
        assertThat(exchange(HttpMethod.PUT,
                "/api/v1/tenant/users/" + limitedUserId + "/role",
                Map.of("roleCode", "LIMITED"), admin.token()).getStatusCode())
                .isEqualTo(HttpStatus.OK);
        String limitedToken = loginToken(limitedEmail);
        ResponseEntity<JsonNode> escalation = exchange(HttpMethod.POST,
                "/api/v1/tenant/roles",
                Map.of("code", "ESCALATE", "name", "Escalate",
                        "permissionCodes", List.of("AUDIT_LOG_READ")),
                limitedToken);
        assertThat(escalation.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(escalation.getBody().get("code").asString())
                .isEqualTo("PERMISSION_CEILING_EXCEEDED");

        // Another tenant cannot see or edit tenant A's custom role.
        Session other = registerAndLogin("role-other");
        ResponseEntity<JsonNode> otherRoles = exchange(HttpMethod.GET,
                "/api/v1/tenant/roles", null, other.token());
        assertThat(otherRoles.getBody().valueStream().noneMatch(row ->
                "AUDITOR".equals(row.get("roleCode").asString()))).isTrue();
        assertThat(exchange(HttpMethod.PUT, "/api/v1/tenant/roles/AUDITOR/permissions",
                Map.of("permissionCodes", List.of()), other.token()).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(exchange(HttpMethod.PUT,
                "/api/v1/tenant/users/" + employeeUserId + "/role",
                Map.of("roleCode", "EMPLOYEE"), other.token()).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);

        Boolean createdAudit = owner.queryForObject(
                "SELECT count(*) > 0 FROM polar_audit.audit_events "
                        + "WHERE tenant_id = ? AND action = 'ROLE_CREATED'",
                Boolean.class, admin.tenantId());
        Boolean permAudit = owner.queryForObject(
                "SELECT count(*) > 0 FROM polar_audit.audit_events "
                        + "WHERE tenant_id = ? AND action = 'ROLE_PERMISSIONS_UPDATED'",
                Boolean.class, admin.tenantId());
        Boolean assignAudit = owner.queryForObject(
                "SELECT count(*) > 0 FROM polar_audit.audit_events "
                        + "WHERE tenant_id = ? AND action = 'USER_ROLE_CHANGED'",
                Boolean.class, admin.tenantId());
        assertThat(createdAudit).isTrue();
        assertThat(permAudit).isTrue();
        assertThat(assignAudit).isTrue();
    }

    private String loginToken(String email) {
        ResponseEntity<LoginResponse> response = restTemplate.exchange(
                "/api/v1/auth/login", HttpMethod.POST,
                new HttpEntity<>(Map.of("email", email, "password", PASSWORD),
                        jsonHeaders(null)),
                LoginResponse.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        return response.getBody().accessToken();
    }
}
