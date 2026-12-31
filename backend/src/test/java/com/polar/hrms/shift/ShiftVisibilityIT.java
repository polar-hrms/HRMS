package com.polar.hrms.shift;

import tools.jackson.databind.JsonNode;
import com.polar.hrms.auth.dto.LoginResponse;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class ShiftVisibilityIT extends ShiftITSupport {

    @Container
    protected static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:17"));

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        databaseProperties(registry, POSTGRES);
    }

    @Value("${APP_PLATFORM_ADMIN_PASSWORD}")
    private String platformAdminPassword;

    @Test
    void selfServiceCanReadOwnAssignmentsButNotOthers() {
        Session admin = registerAndLogin("visibility");
        String adminEmployeeId = createEmployee(admin, admin.email(), "Admin", "Employee");
        String otherEmployeeId = createEmployee(
                admin, "other-" + admin.slug() + "@example.com", "Other", "Employee");
        JsonNode shift = createShift(
                admin, "GEN", "General Shift", "09:00:00", "18:00:00", List.of(1, 2, 3, 4, 5));
        String shiftId = shift.get("shiftId").asString();
        LocalDate effectiveFrom = LocalDate.now().minusDays(1);

        assertThat(assign(admin, adminEmployeeId, shiftId, effectiveFrom, null, null)
                .getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(assign(admin, otherEmployeeId, shiftId, effectiveFrom, null, null)
                .getStatusCode()).isEqualTo(HttpStatus.CREATED);

        Session employee = createTenantUserWithRole(
                admin, "employee-" + admin.slug() + "@example.com", "EMPLOYEE");
        String employeeId = createEmployee(
                admin, employee.email(), "Self", "Service");
        assertThat(assign(admin, employeeId, shiftId, effectiveFrom, null, null)
                .getStatusCode()).isEqualTo(HttpStatus.CREATED);

        ResponseEntity<JsonNode> ownHistory = exchange(
                HttpMethod.GET,
                "/api/v1/employees/" + employeeId + "/shift-assignments",
                null,
                employee.token());
        assertThat(ownHistory.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(ownHistory.getBody()).hasSize(1);

        ResponseEntity<JsonNode> ownCurrent = exchange(
                HttpMethod.GET,
                "/api/v1/employees/" + employeeId + "/shift-assignments/current",
                null,
                employee.token());
        assertThat(ownCurrent.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(ownCurrent.getBody().get("shiftId").asString()).isEqualTo(shiftId);

        ResponseEntity<JsonNode> myShift = exchange(
                HttpMethod.GET, "/api/v1/shifts/me", null, employee.token());
        assertThat(myShift.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(myShift.getBody().get("current").get("shiftId").asString())
                .isEqualTo(shiftId);
        assertThat(myShift.getBody().get("history")).hasSize(1);

        ResponseEntity<JsonNode> otherHistory = exchange(
                HttpMethod.GET,
                "/api/v1/employees/" + otherEmployeeId + "/shift-assignments",
                null,
                employee.token());
        assertThat(otherHistory.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(otherHistory.getBody().get("code").asString()).isEqualTo("FORBIDDEN");

        ResponseEntity<JsonNode> otherCurrent = exchange(
                HttpMethod.GET,
                "/api/v1/employees/" + otherEmployeeId + "/shift-assignments/current",
                null,
                employee.token());
        assertThat(otherCurrent.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        ResponseEntity<JsonNode> shiftMaster = exchange(
                HttpMethod.GET, "/api/v1/shifts", null, employee.token());
        assertThat(shiftMaster.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        ResponseEntity<JsonNode> shiftDetail = exchange(
                HttpMethod.GET, "/api/v1/shifts/" + shiftId, null, employee.token());
        assertThat(shiftDetail.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        ResponseEntity<JsonNode> adminSeesOther = exchange(
                HttpMethod.GET,
                "/api/v1/employees/" + otherEmployeeId + "/shift-assignments",
                null,
                admin.token());
        assertThat(adminSeesOther.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(adminSeesOther.getBody()).hasSize(1);

        ResponseEntity<JsonNode> adminSeesOtherCurrent = exchange(
                HttpMethod.GET,
                "/api/v1/employees/" + otherEmployeeId + "/shift-assignments/current",
                null,
                admin.token());
        assertThat(adminSeesOtherCurrent.getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    void accountWithoutEmployeeProfileGetsNotFoundForMyShift() {
        Session admin = registerAndLogin("no-profile");
        // The administrator now always has a profile, so the unlinked account
        // must be an additional tenant user provisioned without an employee.
        Session unlinked = createTenantUserWithRole(
                admin, "unlinked-" + admin.slug() + "@example.com", "EMPLOYEE");

        ResponseEntity<JsonNode> me = exchange(
                HttpMethod.GET, "/api/v1/shifts/me", null, unlinked.token());
        assertThat(me.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(me.getBody().get("code").asString()).isEqualTo("NOT_FOUND");
    }

    @Test
    void platformAdministratorIsRejectedFromShiftApis() {
        ResponseEntity<LoginResponse> login = restTemplate.exchange(
                "/api/v1/auth/login",
                HttpMethod.POST,
                new HttpEntity<>(
                        Map.of(
                                "email", "platform.admin@polar.local",
                                "password", platformAdminPassword),
                        jsonHeaders(null)),
                LoginResponse.class);
        assertThat(login.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(login.getBody().tenantId()).isNull();

        ResponseEntity<JsonNode> shifts = exchange(
                HttpMethod.GET, "/api/v1/shifts", null, login.getBody().accessToken());
        assertThat(shifts.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        ResponseEntity<JsonNode> myShift = exchange(
                HttpMethod.GET, "/api/v1/shifts/me", null, login.getBody().accessToken());
        assertThat(myShift.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    /**
     * The product has no tenant-user invitation endpoint yet, so the test
     * provisions an EMPLOYEE-role login directly with the owner connection and
     * reuses the admin password hash. The login itself goes through the normal
     * authentication flow and receives permissions from the seeded role.
     */
    private Session createTenantUserWithRole(Session admin, String email, String roleCode) {
        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        UUID tenantUserId = UUID.randomUUID();
        UUID systemActor = UUID.fromString("00000000-0000-0000-0000-000000000000");
        String passwordHash = owner.queryForObject("""
                SELECT password_hash FROM polar_tenant.tenant_users
                WHERE tenant_id = ? AND email = ?
                """, String.class, admin.tenantId(), admin.email());

        owner.update("""
                INSERT INTO polar_tenant.tenant_users
                    (tenant_user_id, tenant_id, email, password_hash, display_name,
                     is_tenant_admin, email_verified, status, is_active, is_deleted,
                     created_by, updated_by)
                VALUES (?, ?, ?, ?, ?, FALSE, TRUE, 1, TRUE, FALSE, ?, ?)
                """,
                tenantUserId,
                admin.tenantId(),
                email,
                passwordHash,
                "Shift Employee",
                systemActor,
                systemActor);

        UUID roleId = owner.queryForObject("""
                SELECT role_id FROM polar_iam.iam_roles
                WHERE code = ? AND tenant_id IS NULL
                """, UUID.class, roleCode);
        owner.update("""
                INSERT INTO polar_iam.iam_user_role_assignments
                    (user_role_assignment_id, tenant_id, tenant_user_id, role_id,
                     created_by, updated_by)
                VALUES (gen_random_uuid(), ?, ?, ?, ?, ?)
                """,
                admin.tenantId(),
                tenantUserId,
                roleId,
                systemActor,
                systemActor);

        return login(email);
    }
}
