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
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class LeaveApprovedCancellationIT extends LeaveITSupport {

    @Container
    protected static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:17"));

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        databaseProperties(registry, POSTGRES);
    }

    private ResponseEntity<JsonNode> cancelApproved(Session session, String requestId, String reason) {
        return exchange(
                HttpMethod.POST,
                "/api/v1/leave/requests/" + requestId + "/cancel-approved",
                Map.of("cancellationReason", reason),
                session.token());
    }

    @Test
    void cancellingApprovedLeaveRefundsBalanceAndRevertsAttendance() {
        Scenario scenario = setupTeamScenario(POSTGRES, "cancel-approved", true);
        LocalDate day = nextWorkingDay();
        ResponseEntity<JsonNode> applied = applyLeave(
                scenario.employee(), scenario.leaveTypeId(), day, day,
                false, null, "Medical checkup");
        assertThat(applied.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String requestId = requestId(applied);
        assertThat(approveLeave(scenario.manager(), requestId, "Approved").getStatusCode())
                .isEqualTo(HttpStatus.OK);

        Map<String, Object> before = findBalance(
                POSTGRES, scenario.admin().tenantId(), scenario.employeeId(),
                scenario.leaveTypeId(), day.getYear());
        assertThat((BigDecimal) before.get("balance_days"))
                .isEqualByComparingTo(new BigDecimal("11.00"));
        assertThat(attendanceRows(
                POSTGRES, scenario.admin().tenantId(), scenario.employeeId(), day, day))
                .anyMatch(row -> "ON_LEAVE".equals(row.get("attendance_status")));

        ResponseEntity<JsonNode> cancelled = cancelApproved(
                scenario.employee(), requestId, "Plans changed");
        assertThat(cancelled.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(cancelled.getBody().get("request").get("status").asString())
                .isEqualTo("CANCELLED");
        assertThat(cancelled.getBody().get("request").get("cancellationReason").asString())
                .isEqualTo("Plans changed");

        Map<String, Object> after = findBalance(
                POSTGRES, scenario.admin().tenantId(), scenario.employeeId(),
                scenario.leaveTypeId(), day.getYear());
        assertThat((BigDecimal) after.get("balance_days"))
                .isEqualByComparingTo(new BigDecimal("12.00"));
        assertThat((BigDecimal) after.get("used_days"))
                .isEqualByComparingTo(BigDecimal.ZERO);
        List<Map<String, Object>> ledger = ledgerRows(
                POSTGRES, scenario.admin().tenantId(), scenario.employeeId(),
                scenario.leaveTypeId(), day.getYear());
        assertThat(ledger).anyMatch(row -> "REFUND".equals(row.get("entry_type")));

        assertThat(attendanceRows(
                POSTGRES, scenario.admin().tenantId(), scenario.employeeId(), day, day))
                .noneMatch(row -> "ON_LEAVE".equals(row.get("attendance_status")));
        assertThat(attendanceHistoryTypes(
                POSTGRES, scenario.admin().tenantId(), scenario.employeeId(), day, day))
                .contains("LEAVE_CANCELLED");

        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        String metadata = owner.queryForObject("""
                SELECT safe_metadata::text FROM polar_audit.audit_events
                WHERE tenant_id = ? AND action = 'LEAVE_APPROVED_CANCELLED'
                  AND entity_id = ?::uuid
                ORDER BY created_at DESC LIMIT 1
                """, String.class, scenario.admin().tenantId(), requestId);
        assertThat(metadata).contains("refundedDays").contains("1.00");

        ResponseEntity<JsonNode> second = cancelApproved(
                scenario.employee(), requestId, "Again");
        assertThat(second.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(second.getBody().get("code").asString())
                .isEqualTo("LEAVE_REQUEST_NOT_APPROVED");
    }

    @Test
    void lockedAttendancePeriodBlocksApprovedCancellation() {
        Scenario scenario = setupTeamScenario(POSTGRES, "cancel-approved-lock", true);
        LocalDate day = nextWorkingDay();
        String requestId = requestId(applyLeave(
                scenario.employee(), scenario.leaveTypeId(), day, day,
                false, null, "Locked month leave"));
        assertThat(approveLeave(scenario.manager(), requestId, "Approved").getStatusCode())
                .isEqualTo(HttpStatus.OK);
        assertThat(lockAttendancePeriod(scenario.admin(), day).getStatusCode())
                .isEqualTo(HttpStatus.CREATED);

        ResponseEntity<JsonNode> cancelled = cancelApproved(
                scenario.employee(), requestId, "Trying to cancel after lock");
        assertThat(cancelled.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(cancelled.getBody().get("code").asString())
                .isEqualTo("ATTENDANCE_PERIOD_LOCKED");
        Map<String, Object> balance = findBalance(
                POSTGRES, scenario.admin().tenantId(), scenario.employeeId(),
                scenario.leaveTypeId(), day.getYear());
        assertThat((BigDecimal) balance.get("balance_days"))
                .isEqualByComparingTo(new BigDecimal("11.00"));
    }
}
