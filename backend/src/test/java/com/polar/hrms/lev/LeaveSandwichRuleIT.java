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
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class LeaveSandwichRuleIT extends LeaveITSupport {

    @Container
    protected static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:17"));

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        databaseProperties(registry, POSTGRES);
    }

    @Test
    void sandwichRuleCountsWeekendBetweenFridayAndMonday() {
        Scenario scenario = setupTeamScenario(POSTGRES, "sandwich-on", true);
        String policyId = policyId(scenario.admin(), scenario.leaveTypeId());
        updatePolicy(scenario.admin(), policyId, scenario.leaveTypeId(), true);

        LocalDate friday = nextFridayInCurrentYear();
        LocalDate monday = friday.plusDays(3);

        ResponseEntity<JsonNode> preview = exchange(
                HttpMethod.GET,
                "/api/v1/leave/requests/preview?leaveTypeId=" + scenario.leaveTypeId()
                        + "&startDate=" + friday + "&endDate=" + monday
                        + "&halfDay=false",
                null,
                scenario.employee().token());
        assertThat(preview.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(preview.getBody().get("totalDays").decimalValue())
                .isEqualByComparingTo(new BigDecimal("4.00"));
        List<String> dates = new java.util.ArrayList<>();
        for (JsonNode node : preview.getBody().get("workingDates")) {
            dates.add(node.asString());
        }
        assertThat(dates).contains(friday.toString(), friday.plusDays(1).toString(),
                friday.plusDays(2).toString(), monday.toString());

        ResponseEntity<JsonNode> applied = applyLeave(
                scenario.employee(), scenario.leaveTypeId(), friday, monday,
                false, null, "Long weekend trip");
        assertThat(applied.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String requestId = requestId(applied);
        assertThat(applied.getBody().get("request").get("totalDays").decimalValue())
                .isEqualByComparingTo(new BigDecimal("4.00"));

        ResponseEntity<JsonNode> approved = approveLeave(
                scenario.manager(), requestId, "Approved");
        assertThat(approved.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(approved.getBody().get("request").get("status").asString())
                .isEqualTo("APPROVED");

        Map<String, Object> balance = findBalance(
                POSTGRES, scenario.admin().tenantId(), scenario.employeeId(),
                scenario.leaveTypeId(), friday.getYear());
        assertThat((BigDecimal) balance.get("used_days"))
                .isEqualByComparingTo(new BigDecimal("4.00"));
        assertThat((BigDecimal) balance.get("balance_days"))
                .isEqualByComparingTo(new BigDecimal("8.00"));
        List<Map<String, Object>> attendance = attendanceRows(
                POSTGRES, scenario.admin().tenantId(), scenario.employeeId(),
                friday, monday);
        assertThat(attendance).hasSize(4);
        assertThat(attendance).allMatch(row ->
                "ON_LEAVE".equals(row.get("attendance_status")));
    }

    @Test
    void sandwichRuleDisabledSkipsWeekend() {
        Scenario scenario = setupTeamScenario(POSTGRES, "sandwich-off", true);
        String policyId = policyId(scenario.admin(), scenario.leaveTypeId());
        updatePolicy(scenario.admin(), policyId, scenario.leaveTypeId(), false);

        LocalDate friday = nextFridayInCurrentYear();
        LocalDate monday = friday.plusDays(3);

        ResponseEntity<JsonNode> applied = applyLeave(
                scenario.employee(), scenario.leaveTypeId(), friday, monday,
                false, null, "Weekend off");
        assertThat(applied.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(applied.getBody().get("request").get("totalDays").decimalValue())
                .isEqualByComparingTo(new BigDecimal("2.00"));
    }

    private String policyId(Session admin, String leaveTypeId) {
        ResponseEntity<JsonNode> policies = exchange(
                HttpMethod.GET,
                "/api/v1/leave/policies?leaveTypeId=" + leaveTypeId,
                null,
                admin.token());
        assertThat(policies.getStatusCode()).isEqualTo(HttpStatus.OK);
        return policies.getBody().get(0).get("leavePolicyId").asString();
    }

    private void updatePolicy(
            Session admin, String policyId, String leaveTypeId, boolean sandwich) {
        Map<String, Object> body = new HashMap<>();
        body.put("leaveTypeId", leaveTypeId);
        body.put("annualEntitlementDays", new BigDecimal("12.00"));
        body.put("accrualFrequency", "NONE");
        body.put("carryForwardEnabled", false);
        body.put("halfDayAllowed", true);
        body.put("allowsNegativeBalance", false);
        body.put("requiresManagerApproval", true);
        body.put("requiresHrFinalApproval", false);
        body.put("sandwichRuleEnabled", sandwich);
        body.put("effectiveFrom", LocalDate.now().minusYears(1).toString());
        body.put("active", true);
        ResponseEntity<JsonNode> updated = exchange(
                HttpMethod.PUT,
                "/api/v1/leave/policies/" + policyId,
                body,
                admin.token());
        assertThat(updated.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(updated.getBody().get("sandwichRuleEnabled").asBoolean())
                .isEqualTo(sandwich);
    }

    private LocalDate nextFridayInCurrentYear() {
        LocalDate friday = nextWorkingDay();
        while (friday.getDayOfWeek() != DayOfWeek.FRIDAY) {
            friday = friday.plusDays(1);
        }
        while (friday.plusDays(3).getYear() != friday.getYear()) {
            friday = friday.plusWeeks(1);
        }
        return friday;
    }
}
