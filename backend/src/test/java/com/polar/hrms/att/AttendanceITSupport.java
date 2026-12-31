package com.polar.hrms.att;

import tools.jackson.databind.JsonNode;
import com.polar.hrms.auth.dto.LoginResponse;
import com.polar.hrms.auth.dto.TenantRegistrationRequest;
import com.polar.hrms.auth.dto.TenantRegistrationResponse;
import com.polar.hrms.support.AbstractPostgresIT;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.PostgreSQLContainer;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Shared HTTP and database helpers for the Phase 6 attendance integration
 * tests. Each concrete test class owns its PostgreSQL 17 container.
 */
public abstract class AttendanceITSupport extends AbstractPostgresIT {

    @Autowired
    private TenantAwareTransactionCallback transactionCallback;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    protected static final String PASSWORD = "StrongPass#2026";
    protected static final UUID SYSTEM_ACTOR =
            UUID.fromString("00000000-0000-0000-0000-000000000000");

    protected Session registerAndLogin(String prefix) {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String slug = prefix + "-" + suffix;
        String organizationName = "Org " + slug;
        String email = "admin-" + slug + "@example.com";
        TenantRegistrationRequest registration = new TenantRegistrationRequest(
                organizationName,
                slug,
                "hello-" + slug + "@example.com",
                "HR Contact",
                "+91 90000 00000",
                "HR Admin",
                email,
                PASSWORD);

        ResponseEntity<TenantRegistrationResponse> registered = restTemplate.exchange(
                "/api/v1/auth/register",
                HttpMethod.POST,
                new HttpEntity<>(registration, jsonHeaders(null)),
                TenantRegistrationResponse.class);
        assertThat(registered.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        markEmailVerified(registered.getBody().tenantId(), email, true);

        ResponseEntity<LoginResponse> login = restTemplate.exchange(
                "/api/v1/auth/login",
                HttpMethod.POST,
                new HttpEntity<>(
                        Map.of("email", email, "password", PASSWORD),
                        jsonHeaders(null)),
                LoginResponse.class);
        assertThat(login.getStatusCode()).isEqualTo(HttpStatus.OK);

        return new Session(
                login.getBody().accessToken(),
                registered.getBody().tenantId(),
                email,
                slug,
                organizationName);
    }

    /**
     * Integration fixtures skip the out-of-band verification click, so the
     * registered tenant admin is marked verified before sign-in. AuthFlowIT
     * exercises the real unverified-login rejection.
     */
    private void markEmailVerified(UUID tenantId, String email, boolean verified) {
        transactionCallback.executeInTenant(tenantId, () -> jdbcTemplate.update("""
                UPDATE polar_tenant.tenant_users
                SET email_verified = ?
                WHERE tenant_id = ? AND lower(email) = lower(?)
                """, verified, tenantId, email));
    }

    protected Session login(String email) {
        ResponseEntity<LoginResponse> login = restTemplate.exchange(
                "/api/v1/auth/login",
                HttpMethod.POST,
                new HttpEntity<>(
                        Map.of("email", email, "password", PASSWORD),
                        jsonHeaders(null)),
                LoginResponse.class);
        assertThat(login.getStatusCode()).isEqualTo(HttpStatus.OK);
        return new Session(
                login.getBody().accessToken(),
                login.getBody().tenantId(),
                email,
                null,
                null);
    }

    protected String createEmployee(
            Session session, String officialEmail, String firstName, String lastName) {
        Map<String, Object> body = new HashMap<>();
        body.put("firstName", firstName);
        body.put("lastName", lastName);
        body.put("officialEmail", officialEmail);
        body.put("dateOfJoining", LocalDate.now().minusDays(30).toString());
        body.put("contactNumber", "+91 90000 00000");

        ResponseEntity<JsonNode> created = exchange(
                HttpMethod.POST, "/api/v1/employees", body, session.token());
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return created.getBody().get("employeeId").asString();
    }

    protected String createEmployeeReportingTo(
            Session session,
            String managerEmployeeId,
            String officialEmail,
            String firstName,
            String lastName) {
        Map<String, Object> body = new HashMap<>();
        body.put("firstName", firstName);
        body.put("lastName", lastName);
        body.put("officialEmail", officialEmail);
        body.put("dateOfJoining", LocalDate.now().minusDays(30).toString());
        body.put("reportingManagerId", managerEmployeeId);
        body.put("contactNumber", "+91 90000 00000");

        ResponseEntity<JsonNode> created = exchange(
                HttpMethod.POST, "/api/v1/employees", body, session.token());
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return created.getBody().get("employeeId").asString();
    }

    protected String findEmployeeId(Session session, String email) {
        ResponseEntity<JsonNode> employees = exchange(
                HttpMethod.GET, "/api/v1/employees?q=" + email, null, session.token());
        assertThat(employees.getStatusCode()).isEqualTo(HttpStatus.OK);
        return employees.getBody().get("content").get(0).get("employeeId").asString();
    }

    protected JsonNode createShift(
            Session session,
            String code,
            String name,
            String startTime,
            String endTime,
            List<Integer> workingDays) {
        Map<String, Object> body = new HashMap<>();
        body.put("shiftCode", code);
        body.put("shiftName", name);
        body.put("startTime", startTime);
        body.put("endTime", endTime);
        body.put("breakDurationMinutes", 60);
        body.put("gracePeriodMinutes", 10);
        body.put("workingDays", workingDays);
        body.put("description", "Phase 6 test shift");
        body.put("active", true);

        ResponseEntity<JsonNode> created = exchange(
                HttpMethod.POST, "/api/v1/shifts", body, session.token());
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return created.getBody();
    }

    protected void assign(
            Session session,
            String employeeId,
            String shiftId,
            LocalDate effectiveFrom,
            LocalDate effectiveTo) {
        Map<String, Object> body = new HashMap<>();
        body.put("shiftId", shiftId);
        body.put("effectiveFrom", effectiveFrom.toString());
        if (effectiveTo != null) {
            body.put("effectiveTo", effectiveTo.toString());
        }
        ResponseEntity<JsonNode> created = exchange(
                HttpMethod.POST,
                "/api/v1/employees/" + employeeId + "/shift-assignments",
                body,
                session.token());
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
    }

    /**
     * Provisions a tenant-user login with the given global role and links the
     * employee profile through the sign-in email, mirroring the Phase 5 tests
     * until tenant-user invitations exist.
     */
    protected Session createTenantUserWithRole(
            PostgreSQLContainer<?> postgres,
            Session admin,
            String email,
            String roleCode,
            String firstName,
            String lastName) {
        return createTenantUserWithRole(
                postgres, admin, email, roleCode, firstName, lastName, null);
    }

    protected Session createTenantUserWithRole(
            PostgreSQLContainer<?> postgres,
            Session admin,
            String email,
            String roleCode,
            String firstName,
            String lastName,
            String reportingManagerId) {
        JdbcTemplate owner = ownerJdbcTemplate(postgres);
        UUID tenantUserId = UUID.randomUUID();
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
                firstName + " " + lastName,
                SYSTEM_ACTOR,
                SYSTEM_ACTOR);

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
                SYSTEM_ACTOR,
                SYSTEM_ACTOR);

        if (reportingManagerId == null) {
            createEmployee(admin, email, firstName, lastName);
        } else {
            createEmployeeReportingTo(
                    admin, reportingManagerId, email, firstName, lastName);
        }
        return login(email);
    }

    protected ResponseEntity<JsonNode> exchange(
            HttpMethod method, String path, Object body, String accessToken) {
        return restTemplate.exchange(
                path,
                method,
                new HttpEntity<>(body, jsonHeaders(accessToken)),
                JsonNode.class);
    }

    protected HttpHeaders jsonHeaders(String accessToken) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        if (accessToken != null) {
            headers.setBearerAuth(accessToken);
        }
        return headers;
    }

    public record Session(
            String token,
            UUID tenantId,
            String email,
            String slug,
            String organizationName) {
    }
}
