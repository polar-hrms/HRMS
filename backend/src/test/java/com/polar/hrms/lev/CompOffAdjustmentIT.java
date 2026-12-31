package com.polar.hrms.lev;

import tools.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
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

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * GAP-M6-08: HR manual comp-off grant writes ledger and balance, audits and
 * notifies; invalid, duplicate and cross-tenant requests are rejected.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class CompOffAdjustmentIT extends LeaveITSupport {

    @Container
    protected static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:17"));

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        databaseProperties(registry, POSTGRES);
    }

    @Test
    void grantsManualCompOffWithAuditNotificationAndValidation() {
        Session admin = registerAndLogin("comp-off");
        String employeeId = exchange(HttpMethod.GET, "/api/v1/employees/me",
                null, admin.token()).getBody().get("employeeId").asString();

        JsonNode compType = createLeaveType(
                admin, "COMPENSATORY", "Compensatory Off", true);
        String compTypeId = compType.get("leaveTypeId").asString();
        createLeavePolicy(admin, compTypeId, new BigDecimal("10"), true, null, null);

        LocalDate effective = LocalDate.now();
        Map<String, Object> body = new HashMap<>();
        body.put("days", 1);
        body.put("reason", "Worked on a public holiday");
        body.put("effectiveDate", effective.toString());
        body.put("expiryDate", effective.plusDays(90).toString());

        ResponseEntity<JsonNode> granted = exchange(HttpMethod.POST,
                "/api/v1/leave/balances/" + employeeId + "/comp-off", body, admin.token());
        assertThat(granted.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode balance = granted.getBody();
        assertThat(balance.get("accruedDays").asDouble()).isEqualTo(1.0);
        assertThat(balance.get("balanceDays").asDouble()).isEqualTo(11.0);

        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        Integer ledgerRows = owner.queryForObject("""
                SELECT count(*) FROM polar_lev.lev_leave_ledger
                WHERE tenant_id = ? AND employee_id = ?
                  AND entry_type = 'ACCRUAL' AND reference_type = 'MANUAL'
                  AND amount_days = 1
                """, Integer.class, admin.tenantId(), UUID.fromString(employeeId));
        assertThat(ledgerRows).isEqualTo(1);
        Integer audits = owner.queryForObject(
                "SELECT count(*) FROM polar_audit.audit_events WHERE tenant_id = ? "
                        + "AND action = 'COMP_OFF_ADJUSTED'",
                Integer.class, admin.tenantId());
        assertThat(audits).isEqualTo(1);
        Integer notifications = owner.queryForObject("""
                SELECT count(*) FROM polar_notif.notif_notifications
                WHERE tenant_id = ? AND template_code = 'COMP_OFF_ADJUSTED'
                """, Integer.class, admin.tenantId());
        assertThat(notifications).isGreaterThanOrEqualTo(1);

        // Duplicate grant on the same date is rejected.
        ResponseEntity<JsonNode> duplicate = exchange(HttpMethod.POST,
                "/api/v1/leave/balances/" + employeeId + "/comp-off", body, admin.token());
        assertThat(duplicate.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(duplicate.getBody().get("code").asString())
                .isEqualTo("COMP_OFF_ALREADY_GRANTED");

        // Non-positive days and expiry before effective date are rejected.
        Map<String, Object> negative = new HashMap<>(body);
        negative.put("days", -1);
        negative.put("effectiveDate", effective.plusDays(1).toString());
        assertThat(exchange(HttpMethod.POST,
                "/api/v1/leave/balances/" + employeeId + "/comp-off", negative,
                admin.token()).getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        Map<String, Object> badExpiry = new HashMap<>(body);
        badExpiry.put("effectiveDate", effective.plusDays(2).toString());
        badExpiry.put("expiryDate", effective.plusDays(1).toString());
        assertThat(exchange(HttpMethod.POST,
                "/api/v1/leave/balances/" + employeeId + "/comp-off", badExpiry,
                admin.token()).getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);

        // An employee without LEAVE_BALANCE_ADJUST cannot grant comp-off.
        Session employee = createTenantUserWithRole(
                POSTGRES, admin, "comp-off-emp@example.com", "EMPLOYEE", "Comp", "Emp");
        Map<String, Object> nextDay = new HashMap<>(body);
        nextDay.put("effectiveDate", effective.plusDays(1).toString());
        nextDay.put("expiryDate", effective.plusDays(120).toString());
        ResponseEntity<JsonNode> forbidden = exchange(HttpMethod.POST,
                "/api/v1/leave/balances/" + employeeId + "/comp-off", nextDay,
                employee.token());
        assertThat(forbidden.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        // Another tenant cannot grant comp-off to this tenant's employee.
        Session other = registerAndLogin("comp-off-other");
        ResponseEntity<JsonNode> cross = exchange(HttpMethod.POST,
                "/api/v1/leave/balances/" + employeeId + "/comp-off", nextDay, other.token());
        assertThat(cross.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }
}
