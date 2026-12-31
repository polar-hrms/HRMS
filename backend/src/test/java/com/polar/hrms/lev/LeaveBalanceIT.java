package com.polar.hrms.lev;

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

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class LeaveBalanceIT extends LeaveITSupport {

    @Container
    protected static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:17"));

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        databaseProperties(registry, POSTGRES);
    }

    private int currentYear() {
        return LocalDate.now().getYear();
    }

    private ResponseEntity<JsonNode> initialize(Session session, int year) {
        return exchange(
                HttpMethod.POST,
                "/api/v1/leave/balances/initialize",
                Map.of("year", year),
                session.token());
    }

    private List<Map<String, Object>> ledgerRowsFor(
            Scenario scenario, String leaveBalanceId) {
        ResponseEntity<JsonNode> ledger = exchange(
                HttpMethod.GET,
                "/api/v1/leave/balances/" + leaveBalanceId + "/ledger",
                null,
                scenario.admin().token());
        assertThat(ledger.getStatusCode()).isEqualTo(HttpStatus.OK);
        return ledger.getBody().findValues("entryType").stream()
                .map(node -> Map.<String, Object>of("entryType", node.asString()))
                .toList();
    }

    @Test
    void initializeCreatesBalancesWithOpeningLedger() {
        Scenario scenario = setupScenario(POSTGRES, "bal-init", true);
        int year = currentYear();

        ResponseEntity<JsonNode> response = initialize(scenario.admin(), year);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody().get("year").asInt()).isEqualTo(year);
        assertThat(response.getBody().get("created").asInt())
                .isGreaterThanOrEqualTo(1);
        assertThat(response.getBody().get("skipped").asInt()).isZero();

        Map<String, Object> balance = findBalance(
                POSTGRES,
                scenario.admin().tenantId(),
                scenario.employeeId(),
                scenario.leaveTypeId(),
                year);
        assertThat((BigDecimal) balance.get("opening_days"))
                .isEqualByComparingTo(new BigDecimal("12.00"));
        assertThat((BigDecimal) balance.get("balance_days"))
                .isEqualByComparingTo(new BigDecimal("12.00"));
        assertThat((BigDecimal) balance.get("used_days"))
                .isEqualByComparingTo(BigDecimal.ZERO);

        List<Map<String, Object>> ledger = ledgerRows(
                POSTGRES,
                scenario.admin().tenantId(),
                scenario.employeeId(),
                scenario.leaveTypeId(),
                year);
        assertThat(ledger).hasSize(1);
        assertThat(ledger.get(0).get("entry_type")).isEqualTo("OPENING");
        assertThat((BigDecimal) ledger.get(0).get("amount_days"))
                .isEqualByComparingTo(new BigDecimal("12.00"));
    }

    @Test
    void initializeAfterApprovedLeaveReconcilesLedgerCache() {
        Scenario scenario = setupScenario(POSTGRES, "bal-after-approve", true);
        LocalDate day = nextWorkingDay();
        Integer before = ownerJdbcTemplate(POSTGRES).queryForObject("""
                SELECT count(*) FROM polar_lev.lev_leave_balances
                WHERE tenant_id = ? AND employee_id = ?::uuid
                  AND leave_type_id = ?::uuid AND balance_year = ?
                """, Integer.class,
                scenario.admin().tenantId(),
                scenario.employeeId(),
                scenario.leaveTypeId(),
                day.getYear());
        assertThat(before).isZero();

        ResponseEntity<JsonNode> applied = applyLeave(
                scenario.employee(),
                scenario.leaveTypeId(),
                day,
                day,
                false,
                null,
                "Leave before initialize");
        assertThat(applied.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(approveLeave(
                scenario.admin(), requestId(applied), "Approved first")
                .getStatusCode()).isEqualTo(HttpStatus.OK);

        Map<String, Object> created = findBalance(
                POSTGRES,
                scenario.admin().tenantId(),
                scenario.employeeId(),
                scenario.leaveTypeId(),
                day.getYear());
        assertThat((BigDecimal) created.get("opening_days"))
                .isEqualByComparingTo(new BigDecimal("12.00"));
        assertThat((BigDecimal) created.get("balance_days"))
                .isEqualByComparingTo(new BigDecimal("11.00"));

        ResponseEntity<JsonNode> initialized = initialize(
                scenario.admin(), day.getYear());

        assertThat(initialized.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(initialized.getBody().get("skipped").asInt())
                .isGreaterThanOrEqualTo(1);
        Map<String, Object> reconciled = findBalance(
                POSTGRES,
                scenario.admin().tenantId(),
                scenario.employeeId(),
                scenario.leaveTypeId(),
                day.getYear());
        assertThat((BigDecimal) reconciled.get("opening_days"))
                .isEqualByComparingTo(new BigDecimal("12.00"));
        assertThat((BigDecimal) reconciled.get("used_days"))
                .isEqualByComparingTo(new BigDecimal("1.00"));
        assertThat((BigDecimal) reconciled.get("balance_days"))
                .isEqualByComparingTo(new BigDecimal("11.00"));
        assertThat(ledgerRows(
                POSTGRES,
                scenario.admin().tenantId(),
                scenario.employeeId(),
                scenario.leaveTypeId(),
                day.getYear()).stream()
                .filter(row -> "OPENING".equals(row.get("entry_type"))))
                .hasSize(1);
    }

    @Test
    void initializeIsIdempotent() {
        Scenario scenario = setupScenario(POSTGRES, "bal-idempotent", true);
        int year = currentYear();
        assertThat(initialize(scenario.admin(), year).getStatusCode())
                .isEqualTo(HttpStatus.OK);

        ResponseEntity<JsonNode> second = initialize(scenario.admin(), year);

        assertThat(second.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(second.getBody().get("created").asInt()).isZero();
        assertThat(second.getBody().get("skipped").asInt())
                .isGreaterThanOrEqualTo(1);
        assertThat(ledgerRows(
                POSTGRES,
                scenario.admin().tenantId(),
                scenario.employeeId(),
                scenario.leaveTypeId(),
                year)).hasSize(1);
    }

    @Test
    void myBalancesReturnOwnBalance() {
        Scenario scenario = setupScenario(POSTGRES, "bal-me", true);
        int year = currentYear();
        assertThat(initialize(scenario.admin(), year).getStatusCode())
                .isEqualTo(HttpStatus.OK);

        ResponseEntity<JsonNode> response = exchange(
                HttpMethod.GET,
                "/api/v1/leave/balances/me?year=" + year,
                null,
                scenario.employee().token());

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).hasSize(1);
        JsonNode balance = response.getBody().get(0);
        assertThat(balance.get("employeeId").asString())
                .isEqualTo(scenario.employeeId());
        assertThat(balance.get("leaveTypeCode").asString()).isEqualTo("CL");
        assertThat(balance.get("balanceDays").decimalValue())
                .isEqualByComparingTo(new BigDecimal("12.00"));
    }

    @Test
    void adjustAddsDaysAndWritesLedger() {
        Scenario scenario = setupScenario(POSTGRES, "bal-adjust", true);
        int year = currentYear();
        assertThat(initialize(scenario.admin(), year).getStatusCode())
                .isEqualTo(HttpStatus.OK);
        String balanceId = findBalance(
                POSTGRES,
                scenario.admin().tenantId(),
                scenario.employeeId(),
                scenario.leaveTypeId(),
                year).get("leave_balance_id").toString();

        Map<String, Object> body = new HashMap<>();
        body.put("days", new BigDecimal("2.50"));
        body.put("reason", "Joining bonus leave");
        body.put("effectiveDate", LocalDate.of(year, 2, 1).toString());
        ResponseEntity<JsonNode> adjusted = exchange(
                HttpMethod.POST,
                "/api/v1/leave/balances/" + balanceId + "/adjust",
                body,
                scenario.admin().token());

        assertThat(adjusted.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(adjusted.getBody().get("adjustedDays").decimalValue())
                .isEqualByComparingTo(new BigDecimal("2.50"));
        assertThat(adjusted.getBody().get("balanceDays").decimalValue())
                .isEqualByComparingTo(new BigDecimal("14.50"));

        List<Map<String, Object>> ledger = ledgerRows(
                POSTGRES,
                scenario.admin().tenantId(),
                scenario.employeeId(),
                scenario.leaveTypeId(),
                year);
        assertThat(ledger).hasSize(2);
        assertThat(ledger.stream().map(row -> row.get("entry_type")))
                .containsExactlyInAnyOrder("OPENING", "ADJUSTMENT");
        assertThat(ledgerRowsFor(scenario, balanceId)).hasSize(2);
    }

    @Test
    void zeroAdjustmentIsRejected() {
        Scenario scenario = setupScenario(POSTGRES, "bal-zero", true);
        int year = currentYear();
        assertThat(initialize(scenario.admin(), year).getStatusCode())
                .isEqualTo(HttpStatus.OK);
        String balanceId = findBalance(
                POSTGRES,
                scenario.admin().tenantId(),
                scenario.employeeId(),
                scenario.leaveTypeId(),
                year).get("leave_balance_id").toString();

        ResponseEntity<JsonNode> response = exchange(
                HttpMethod.POST,
                "/api/v1/leave/balances/" + balanceId + "/adjust",
                Map.of("days", BigDecimal.ZERO, "reason", "No-op adjustment"),
                scenario.admin().token());

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody().get("code").asString())
                .isEqualTo("LEAVE_BALANCE_ADJUSTMENT_INVALID");
    }

    @Test
    void negativeAdjustmentBelowZeroIsRejected() {
        Scenario scenario = setupScenario(POSTGRES, "bal-negative", true);
        int year = currentYear();
        assertThat(initialize(scenario.admin(), year).getStatusCode())
                .isEqualTo(HttpStatus.OK);
        String balanceId = findBalance(
                POSTGRES,
                scenario.admin().tenantId(),
                scenario.employeeId(),
                scenario.leaveTypeId(),
                year).get("leave_balance_id").toString();

        ResponseEntity<JsonNode> response = exchange(
                HttpMethod.POST,
                "/api/v1/leave/balances/" + balanceId + "/adjust",
                Map.of(
                        "days", new BigDecimal("-20.00"),
                        "reason", "Excessive correction"),
                scenario.admin().token());

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(response.getBody().get("code").asString())
                .isEqualTo("LEAVE_INSUFFICIENT_BALANCE");
    }

    @Test
    void employeeCannotAdjustOrReadAnotherEmployeesBalance() {
        Scenario scenario = setupScenario(POSTGRES, "bal-rbac", true);
        String otherEmail = "other-" + scenario.admin().slug() + "@example.com";
        Session other = createTenantUserWithRole(
                POSTGRES,
                scenario.admin(),
                otherEmail,
                "EMPLOYEE",
                "Owen",
                "Other");
        int year = currentYear();
        assertThat(initialize(scenario.admin(), year).getStatusCode())
                .isEqualTo(HttpStatus.OK);
        String balanceId = findBalance(
                POSTGRES,
                scenario.admin().tenantId(),
                scenario.employeeId(),
                scenario.leaveTypeId(),
                year).get("leave_balance_id").toString();

        ResponseEntity<JsonNode> adjust = exchange(
                HttpMethod.POST,
                "/api/v1/leave/balances/" + balanceId + "/adjust",
                Map.of("days", BigDecimal.ONE, "reason", "Self adjustment"),
                scenario.employee().token());
        ResponseEntity<JsonNode> readOther = exchange(
                HttpMethod.GET,
                "/api/v1/leave/balances/" + balanceId,
                null,
                other.token());

        assertThat(adjust.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(readOther.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void employeeBalanceListDefaultsToSelf() {
        Scenario scenario = setupScenario(POSTGRES, "bal-self-list", true);
        String otherEmail = "other-" + scenario.admin().slug() + "@example.com";
        createTenantUserWithRole(
                POSTGRES, scenario.admin(), otherEmail, "EMPLOYEE", "Owen", "Other");
        int year = currentYear();
        assertThat(initialize(scenario.admin(), year).getStatusCode())
                .isEqualTo(HttpStatus.OK);

        ResponseEntity<JsonNode> response = exchange(
                HttpMethod.GET,
                "/api/v1/leave/balances?year=" + year,
                null,
                scenario.employee().token());

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).hasSize(1);
        assertThat(response.getBody().get(0).get("employeeId").asString())
                .isEqualTo(scenario.employeeId());
    }
}
