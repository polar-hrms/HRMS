package com.polar.hrms.att;

import tools.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * GAP-M5-01: optional IP allow-list on work locations restricts self
 * check-in/out; HR manual entry is unaffected and tenants without a list are
 * unaffected.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class AttendanceIpRestrictionIT extends AttendanceITSupport {

    @Container
    protected static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:17"));

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        databaseProperties(registry, POSTGRES);
    }

    @Test
    void blocksSelfPunchOutsideAllowlistAndAllowsWhenDisabled() {
        Session admin = registerAndLogin("att-ip");
        String branchId = createBranch(admin, "IPB", "IP Branch");
        String locationId = createWorkLocation(admin, branchId, "IPL", "IP Location");

        // No allow-list: self punch works as before.
        Session baseline = createTenantUserWithRole(
                POSTGRES, admin, "ip-baseline@example.com", "EMPLOYEE", "Ip", "Base");
        ResponseEntity<JsonNode> unrestricted = punch(baseline, "check-in");
        assertThat(unrestricted.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(exchange(HttpMethod.POST, "/api/v1/attendance/check-out",
                Map.of(), baseline.token()).getStatusCode()).isEqualTo(HttpStatus.OK);
        Session self = createTenantUserWithRole(
                POSTGRES, admin, "ip-self@example.com", "EMPLOYEE", "Ip", "Self");
        String employeeId = findEmployeeId(admin, "ip-self@example.com");

        // Restrict the location to a network that does not include the test client.
        Map<String, Object> locationUpdate = new HashMap<>();
        locationUpdate.put("branchId", branchId);
        locationUpdate.put("workLocationCode", "IPL");
        locationUpdate.put("workLocationName", "IP Location");
        locationUpdate.put("ipAllowlist", "10.20.0.0/16, 192.168.50.10");
        ResponseEntity<JsonNode> updated = exchange(
                HttpMethod.PUT, "/api/v1/org/work-locations/" + locationId,
                locationUpdate, admin.token());
        assertThat(updated.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(updated.getBody().get("ipAllowlist").asString())
                .isEqualTo("10.20.0.0/16,192.168.50.10");

        ownerJdbcTemplate(POSTGRES).update(
                "UPDATE polar_emp.emp_employees SET work_location_id = ? "
                        + "WHERE tenant_id = ? AND employee_id = ?",
                UUID.fromString(locationId), admin.tenantId(), UUID.fromString(employeeId));

        ResponseEntity<JsonNode> blocked = punch(self, "check-in");
        assertThat(blocked.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(blocked.getBody().get("code").asString())
                .isEqualTo("ATTENDANCE_NETWORK_NOT_ALLOWED");

        // HR manual entry is not restricted by the network list.
        Map<String, Object> manual = new HashMap<>();
        manual.put("employeeId", employeeId);
        LocalDate manualDate = LocalDate.now().minusDays(1);
        manual.put("attendanceDate", manualDate.toString());
        manual.put("status", "PRESENT");
        manual.put("checkInAt", manualDate + "T09:00:00");
        manual.put("checkOutAt", manualDate + "T18:00:00");
        ResponseEntity<JsonNode> manualEntry = exchange(
                HttpMethod.POST, "/api/v1/attendance", manual, admin.token());
        assertThat(manualEntry.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        // Invalid allow-list entries are rejected.
        locationUpdate.put("ipAllowlist", "not-an-ip");
        ResponseEntity<JsonNode> badEntry = exchange(
                HttpMethod.PUT, "/api/v1/org/work-locations/" + locationId,
                locationUpdate, admin.token());
        assertThat(badEntry.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);

        // Allow-list that matches the loopback test client works again.
        Map<String, Object> allowedLocation = new HashMap<>(locationUpdate);
        allowedLocation.put("ipAllowlist", "127.0.0.0/8");
        assertThat(exchange(HttpMethod.PUT, "/api/v1/org/work-locations/" + locationId,
                allowedLocation, admin.token()).getStatusCode()).isEqualTo(HttpStatus.OK);
        ResponseEntity<JsonNode> allowed = punch(self, "check-in");
        assertThat(allowed.getStatusCode()).isEqualTo(HttpStatus.CREATED);
    }

    private ResponseEntity<JsonNode> punch(Session session, String action) {
        return exchange(HttpMethod.POST, "/api/v1/attendance/" + action,
                Map.of(), session.token());
    }

    private String createBranch(Session session, String code, String name) {
        ResponseEntity<JsonNode> created = exchange(
                HttpMethod.POST, "/api/v1/org/branches",
                Map.of("branchCode", code, "branchName", name, "state", "Telangana"),
                session.token());
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return created.getBody().get("branchId").asString();
    }

    private String createWorkLocation(
            Session session, String branchId, String code, String name) {
        ResponseEntity<JsonNode> created = exchange(
                HttpMethod.POST, "/api/v1/org/work-locations",
                Map.of("branchId", branchId, "workLocationCode", code,
                        "workLocationName", name),
                session.token());
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return created.getBody().get("workLocationId").asString();
    }
}
