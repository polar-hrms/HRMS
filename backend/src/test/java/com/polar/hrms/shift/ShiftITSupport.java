package com.polar.hrms.shift;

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

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Shared HTTP helpers for the Phase 5 shift integration tests. Concrete test
 * classes own their PostgreSQL container and dynamic properties.
 */
abstract class ShiftITSupport extends AbstractPostgresIT {

    @Autowired
    private TenantAwareTransactionCallback transactionCallback;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    protected static final String PASSWORD = "StrongPass#2026";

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
        transactionCallback.executeInTenant(registered.getBody().tenantId(), () -> jdbcTemplate.update("""
                UPDATE polar_tenant.tenant_users
                SET email_verified = TRUE
                WHERE tenant_id = ? AND lower(email) = lower(?)
                """, registered.getBody().tenantId(), email));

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
        return createEmployee(session, officialEmail, firstName, lastName, null);
    }

    protected String createEmployee(
            Session session,
            String officialEmail,
            String firstName,
            String lastName,
            String workLocationId) {
        // Phase 16 auto-provisioned the administrator's employee profile, so a
        // create with the session address resolves to that existing record.
        if (officialEmail != null && officialEmail.equalsIgnoreCase(session.email())) {
            ResponseEntity<JsonNode> me = exchange(
                    HttpMethod.GET, "/api/v1/employees/me", null, session.token());
            assertThat(me.getStatusCode()).isEqualTo(HttpStatus.OK);
            return me.getBody().get("employeeId").asString();
        }
        Map<String, Object> body = new HashMap<>();
        body.put("firstName", firstName);
        body.put("lastName", lastName);
        body.put("officialEmail", officialEmail);
        body.put("dateOfJoining", LocalDate.now().toString());
        body.put("contactNumber", "+91 90000 00000");
        if (workLocationId != null) {
            body.put("workLocationId", workLocationId);
        }

        ResponseEntity<JsonNode> created = exchange(
                HttpMethod.POST, "/api/v1/employees", body, session.token());
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return created.getBody().get("employeeId").asString();
    }

    protected String createBranch(Session session, String code, String name) {
        ResponseEntity<JsonNode> created = exchange(
                HttpMethod.POST,
                "/api/v1/org/branches",
                Map.of("branchCode", code, "branchName", name),
                session.token());
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return created.getBody().get("branchId").asString();
    }

    protected String createWorkLocation(
            Session session, String branchId, String code, String name) {
        ResponseEntity<JsonNode> created = exchange(
                HttpMethod.POST,
                "/api/v1/org/work-locations",
                Map.of(
                        "branchId", branchId,
                        "workLocationCode", code,
                        "workLocationName", name),
                session.token());
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return created.getBody().get("workLocationId").asString();
    }

    protected void deactivateWorkLocation(Session session, String workLocationId) {
        ResponseEntity<JsonNode> deactivated = exchange(
                HttpMethod.PATCH,
                "/api/v1/org/work-locations/" + workLocationId + "/status",
                Map.of("status", "INACTIVE"),
                session.token());
        assertThat(deactivated.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(deactivated.getBody().get("active").asBoolean()).isFalse();
    }

    protected JsonNode createShift(
            Session session,
            String code,
            String name,
            String startTime,
            String endTime,
            List<Integer> workingDays) {
        return createShift(
                session, code, name, startTime, endTime, workingDays, null);
    }

    protected JsonNode createShift(
            Session session,
            String code,
            String name,
            String startTime,
            String endTime,
            List<Integer> workingDays,
            String applicableWorkLocationId) {
        Map<String, Object> body =
                shiftRequest(code, name, startTime, endTime, workingDays);
        if (applicableWorkLocationId != null) {
            body.put("applicableWorkLocationId", applicableWorkLocationId);
        }
        ResponseEntity<JsonNode> created = exchange(
                HttpMethod.POST, "/api/v1/shifts", body, session.token());
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return created.getBody();
    }

    protected Map<String, Object> shiftRequest(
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
        body.put("description", "Phase 5 test shift");
        body.put("active", true);
        return body;
    }

    protected ResponseEntity<JsonNode> assign(
            Session session,
            String employeeId,
            String shiftId,
            LocalDate effectiveFrom,
            LocalDate effectiveTo,
            String changeReason) {
        Map<String, Object> body = new HashMap<>();
        body.put("shiftId", shiftId);
        body.put("effectiveFrom", effectiveFrom.toString());
        if (effectiveTo != null) {
            body.put("effectiveTo", effectiveTo.toString());
        }
        if (changeReason != null) {
            body.put("changeReason", changeReason);
        }
        return exchange(
                HttpMethod.POST,
                "/api/v1/employees/" + employeeId + "/shift-assignments",
                body,
                session.token());
    }

    protected ResponseEntity<JsonNode> endAssignment(
            Session session, String employeeId, String assignmentId, LocalDate effectiveTo) {
        return exchange(
                HttpMethod.PATCH,
                "/api/v1/employees/" + employeeId + "/shift-assignments/"
                        + assignmentId + "/end",
                Map.of("effectiveTo", effectiveTo.toString()),
                session.token());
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

    protected record Session(
            String token,
            UUID tenantId,
            String email,
            String slug,
            String organizationName) {
    }
}
