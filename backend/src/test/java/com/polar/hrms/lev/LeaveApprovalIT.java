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
class LeaveApprovalIT extends LeaveITSupport {

    @Container
    protected static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:17"));

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        databaseProperties(registry, POSTGRES);
    }

    private ResponseEntity<JsonNode> requestDetail(Session session, String requestId) {
        return exchange(
                HttpMethod.GET,
                "/api/v1/leave/requests/" + requestId,
                null,
                session.token());
    }

    private void updatePolicyEntitlement(
            Session admin, String leaveTypeId, BigDecimal entitlement) {
        ResponseEntity<JsonNode> policies = exchange(
                HttpMethod.GET,
                "/api/v1/leave/policies?leaveTypeId=" + leaveTypeId,
                null,
                admin.token());
        assertThat(policies.getStatusCode()).isEqualTo(HttpStatus.OK);
        String policyId = policies.getBody().get(0).get("leavePolicyId").asString();

        Map<String, Object> body = new HashMap<>();
        body.put("leaveTypeId", leaveTypeId);
        body.put("annualEntitlementDays", entitlement);
        body.put("accrualFrequency", "NONE");
        body.put("carryForwardEnabled", false);
        body.put("halfDayAllowed", true);
        body.put("allowsNegativeBalance", false);
        body.put("requiresManagerApproval", true);
        body.put("requiresHrFinalApproval", false);
        body.put("effectiveFrom", LocalDate.now().minusYears(1).toString());
        body.put("active", true);
        ResponseEntity<JsonNode> updated = exchange(
                HttpMethod.PUT,
                "/api/v1/leave/policies/" + policyId,
                body,
                admin.token());
        assertThat(updated.getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    private void updatePolicyApprovalFlags(
            Session admin,
            String leaveTypeId,
            boolean requiresManagerApproval,
            boolean requiresHrFinalApproval) {
        ResponseEntity<JsonNode> policies = exchange(
                HttpMethod.GET,
                "/api/v1/leave/policies?leaveTypeId=" + leaveTypeId,
                null,
                admin.token());
        assertThat(policies.getStatusCode()).isEqualTo(HttpStatus.OK);
        String policyId = policies.getBody().get(0).get("leavePolicyId").asString();

        Map<String, Object> body = new HashMap<>();
        body.put("leaveTypeId", leaveTypeId);
        body.put("annualEntitlementDays", new BigDecimal("12.00"));
        body.put("accrualFrequency", "NONE");
        body.put("carryForwardEnabled", false);
        body.put("halfDayAllowed", true);
        body.put("allowsNegativeBalance", false);
        body.put("requiresManagerApproval", requiresManagerApproval);
        body.put("requiresHrFinalApproval", requiresHrFinalApproval);
        body.put("effectiveFrom", LocalDate.now().minusYears(1).toString());
        body.put("active", true);
        ResponseEntity<JsonNode> updated = exchange(
                HttpMethod.PUT,
                "/api/v1/leave/policies/" + policyId,
                body,
                admin.token());
        assertThat(updated.getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    private void endAssignment(
            Session admin, String employeeId, String assignmentId, LocalDate effectiveTo) {
        ResponseEntity<JsonNode> ended = exchange(
                HttpMethod.PATCH,
                "/api/v1/employees/" + employeeId + "/shift-assignments/"
                        + assignmentId + "/end",
                Map.of("effectiveTo", effectiveTo.toString()),
                admin.token());
        assertThat(ended.getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    private String assignReturningId(
            Session admin,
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
                admin.token());
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return created.getBody().get("shiftAssignmentId").asString();
    }

    private LocalDate nextMonday() {
        LocalDate date = nextWorkingDay();
        while (date.getDayOfWeek() != DayOfWeek.MONDAY) {
            date = date.plusDays(1);
        }
        return date;
    }

    @Test
    void shiftChangeBetweenApplyAndApproveDeductsRecomputedDays() {
        Scenario scenario = setupScenario(POSTGRES, "appr-recompute-shrink", true);
        LocalDate monday = nextMonday();
        LocalDate tuesday = monday.plusDays(1);
        LocalDate wednesday = monday.plusDays(2);

        ResponseEntity<JsonNode> applied = applyLeave(
                scenario.employee(),
                scenario.leaveTypeId(),
                monday,
                wednesday,
                false,
                null,
                "Shift change after apply");
        assertThat(applied.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(applied.getBody().get("request").get("totalDays").decimalValue())
                .isEqualByComparingTo(new BigDecimal("3.00"));
        String requestId = requestId(applied);

        JsonNode shift = createShift(
                scenario.admin(),
                "MON-TUE",
                "Monday Tuesday",
                "09:00:00",
                "18:00:00",
                List.of(1, 2));
        assign(
                scenario.admin(),
                scenario.employeeId(),
                shift.get("shiftId").asString(),
                wednesday,
                null);

        ResponseEntity<JsonNode> approved = approveLeave(
                scenario.admin(), requestId, "Shift reduced the range");

        assertThat(approved.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(approved.getBody().get("request").get("totalDays").decimalValue())
                .isEqualByComparingTo(new BigDecimal("2.00"));
        assertThat(approved.getBody().get("approvals").get(0).get("remarks").asString())
                .contains("Total days adjusted from 3.00 to 2.00");

        Map<String, Object> balance = findBalance(
                POSTGRES,
                scenario.admin().tenantId(),
                scenario.employeeId(),
                scenario.leaveTypeId(),
                monday.getYear());
        assertThat((BigDecimal) balance.get("used_days"))
                .isEqualByComparingTo(new BigDecimal("2.00"));
        assertThat((BigDecimal) balance.get("balance_days"))
                .isEqualByComparingTo(new BigDecimal("10.00"));

        List<Map<String, Object>> attendance = attendanceRows(
                POSTGRES,
                scenario.admin().tenantId(),
                scenario.employeeId(),
                monday,
                wednesday);
        assertThat(attendance).hasSize(2);
        assertThat(attendance).extracting(row -> row.get("attendance_date").toString())
                .containsExactly(monday.toString(), tuesday.toString());
    }

    @Test
    void shiftChangeMakesDayWorkingIncreasesDeduction() {
        Scenario scenario = setupScenario(POSTGRES, "appr-recompute-grow", true);
        LocalDate monday = nextMonday();
        LocalDate tuesday = monday.plusDays(1);
        LocalDate wednesday = monday.plusDays(2);

        JsonNode firstShift = createShift(
                scenario.admin(),
                "MON-TUE-A",
                "Monday Tuesday A",
                "09:00:00",
                "18:00:00",
                List.of(1, 2));
        String firstAssignmentId = assignReturningId(
                scenario.admin(),
                scenario.employeeId(),
                firstShift.get("shiftId").asString(),
                monday,
                null);

        ResponseEntity<JsonNode> applied = applyLeave(
                scenario.employee(),
                scenario.leaveTypeId(),
                monday,
                wednesday,
                false,
                null,
                "Shift change after apply");
        assertThat(applied.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(applied.getBody().get("request").get("totalDays").decimalValue())
                .isEqualByComparingTo(new BigDecimal("2.00"));
        String requestId = requestId(applied);

        endAssignment(
                scenario.admin(), scenario.employeeId(), firstAssignmentId, tuesday);
        JsonNode secondShift = createShift(
                scenario.admin(),
                "MON-WED-B",
                "Monday Wednesday B",
                "09:00:00",
                "18:00:00",
                List.of(1, 2, 3));
        assign(
                scenario.admin(),
                scenario.employeeId(),
                secondShift.get("shiftId").asString(),
                wednesday,
                null);

        ResponseEntity<JsonNode> approved = approveLeave(
                scenario.admin(), requestId, "Shift expanded the range");

        assertThat(approved.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(approved.getBody().get("request").get("totalDays").decimalValue())
                .isEqualByComparingTo(new BigDecimal("3.00"));
        assertThat(approved.getBody().get("approvals").get(0).get("remarks").asString())
                .contains("Total days adjusted from 2.00 to 3.00");

        Map<String, Object> balance = findBalance(
                POSTGRES,
                scenario.admin().tenantId(),
                scenario.employeeId(),
                scenario.leaveTypeId(),
                monday.getYear());
        assertThat((BigDecimal) balance.get("used_days"))
                .isEqualByComparingTo(new BigDecimal("3.00"));
        assertThat(attendanceRows(
                POSTGRES,
                scenario.admin().tenantId(),
                scenario.employeeId(),
                monday,
                wednesday)).hasSize(3);
    }

    @Test
    void approvalRechecksBalanceAndRejects() {
        Scenario scenario = setupScenario(POSTGRES, "appr-recheck", true);
        LocalDate firstMonday = nextMonday();
        if (firstMonday.plusDays(11).getYear() != firstMonday.getYear()) {
            // Keep both full weeks inside one calendar year (year-end edge).
            firstMonday = LocalDate.of(firstMonday.getYear() + 1, 1, 1);
            while (firstMonday.getDayOfWeek() != DayOfWeek.MONDAY) {
                firstMonday = firstMonday.plusDays(1);
            }
        }
        LocalDate firstFriday = firstMonday.plusDays(4);
        LocalDate secondMonday = firstMonday.plusWeeks(1);
        LocalDate secondFriday = secondMonday.plusDays(4);

        ResponseEntity<JsonNode> first = applyLeave(
                scenario.employee(),
                scenario.leaveTypeId(),
                firstMonday,
                firstFriday,
                false,
                null,
                "First full week");
        ResponseEntity<JsonNode> second = applyLeave(
                scenario.employee(),
                scenario.leaveTypeId(),
                secondMonday,
                secondFriday,
                false,
                null,
                "Second full week");
        assertThat(first.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(second.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        updatePolicyEntitlement(
                scenario.admin(), scenario.leaveTypeId(), new BigDecimal("5.00"));

        ResponseEntity<JsonNode> secondApproved = approveLeave(
                scenario.admin(), requestId(second), "Consumes the balance");
        assertThat(secondApproved.getStatusCode()).isEqualTo(HttpStatus.OK);

        ResponseEntity<JsonNode> firstApproved = approveLeave(
                scenario.admin(), requestId(first), "Too late, balance is gone");

        assertThat(firstApproved.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(firstApproved.getBody().get("code").asString())
                .isEqualTo("LEAVE_INSUFFICIENT_BALANCE");
        assertThat(requestDetail(scenario.employee(), requestId(first))
                .getBody().get("request").get("status").asString())
                .isEqualTo("PENDING");
        assertThat(attendanceRows(
                POSTGRES,
                scenario.admin().tenantId(),
                scenario.employeeId(),
                firstMonday,
                firstFriday)).isEmpty();
        List<Map<String, Object>> ledger = ledgerRows(
                POSTGRES,
                scenario.admin().tenantId(),
                scenario.employeeId(),
                scenario.leaveTypeId(),
                firstMonday.getYear());
        assertThat(ledger.stream().filter(row -> "DEDUCTION".equals(row.get("entry_type"))))
                .hasSize(1);
        assertThat(ledger.stream().map(row -> row.get("entry_type")))
                .containsExactlyInAnyOrder("OPENING", "DEDUCTION");
    }

    @Test
    void requiresManagerApprovalFalseStillRequiresApproval() {
        Scenario scenario = setupTeamScenario(POSTGRES, "appr-flag-manager", true);
        updatePolicyApprovalFlags(
                scenario.admin(), scenario.leaveTypeId(), false, false);
        LocalDate day = nextWorkingDay();

        ResponseEntity<JsonNode> applied = applyLeave(
                scenario.employee(),
                scenario.leaveTypeId(),
                day,
                day,
                false,
                null,
                "Flag is decoration only");

        assertThat(applied.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(applied.getBody().get("request").get("status").asString())
                .isEqualTo("PENDING");

        ResponseEntity<JsonNode> approved = approveLeave(
                scenario.manager(), requestId(applied), "Manager approves");
        assertThat(approved.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(approved.getBody().get("request").get("status").asString())
                .isEqualTo("APPROVED");
    }

    @Test
    void requiresHrFinalApprovalDoesNotAddStage() {
        Scenario scenario = setupTeamScenario(POSTGRES, "appr-flag-hr", true);
        updatePolicyApprovalFlags(
                scenario.admin(), scenario.leaveTypeId(), true, true);
        LocalDate day = nextWorkingDay();

        ResponseEntity<JsonNode> applied = applyLeave(
                scenario.employee(),
                scenario.leaveTypeId(),
                day,
                day,
                false,
                null,
                "HR flag is decoration only");
        assertThat(applied.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        ResponseEntity<JsonNode> approved = approveLeave(
                scenario.manager(), requestId(applied), "Single stage still");

        assertThat(approved.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(approved.getBody().get("request").get("status").asString())
                .isEqualTo("APPROVED");
        assertThat(approved.getBody().get("approvals")).hasSize(1);
    }

    @Test
    void managerApprovalDeductsBalanceAndMarksAttendance() {
        Scenario scenario = setupTeamScenario(POSTGRES, "appr-manager", true);
        LocalDate monday = nextWorkingDay();
        if (monday.plusDays(1).getYear() != monday.getYear()) {
            monday = LocalDate.of(monday.getYear() + 1, 1, 1);
            while (monday.getDayOfWeek() != DayOfWeek.MONDAY) {
                monday = monday.plusDays(1);
            }
        }
        if (monday.getDayOfWeek() == DayOfWeek.FRIDAY) {
            monday = monday.plusDays(3);
        }
        LocalDate tuesday = monday.plusDays(1);
        ResponseEntity<JsonNode> applied = applyLeave(
                scenario.employee(),
                scenario.leaveTypeId(),
                monday,
                tuesday,
                false,
                null,
                "Family function");
        assertThat(applied.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String requestId = requestId(applied);

        ResponseEntity<JsonNode> approved = approveLeave(
                scenario.manager(), requestId, "Approved by manager");

        assertThat(approved.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(approved.getBody().get("request").get("status").asString())
                .isEqualTo("APPROVED");
        String managerUserId = ownerJdbcTemplate(POSTGRES).queryForObject("""
                SELECT tenant_user_id::text FROM polar_tenant.tenant_users
                WHERE tenant_id = ? AND email = ?
                """, String.class, scenario.admin().tenantId(), scenario.manager().email());
        assertThat(approved.getBody().get("request").get("reviewedBy").asString())
                .isEqualTo(managerUserId);
        assertThat(approved.getBody().get("approvals")).hasSize(1);
        assertThat(approved.getBody().get("approvals").get(0).get("action").asString())
                .isEqualTo("APPROVED");

        Map<String, Object> balance = findBalance(
                POSTGRES,
                scenario.admin().tenantId(),
                scenario.employeeId(),
                scenario.leaveTypeId(),
                monday.getYear());
        assertThat((BigDecimal) balance.get("used_days"))
                .isEqualByComparingTo(new BigDecimal("2.00"));
        assertThat((BigDecimal) balance.get("balance_days"))
                .isEqualByComparingTo(new BigDecimal("10.00"));

        List<Map<String, Object>> ledger = ledgerRows(
                POSTGRES,
                scenario.admin().tenantId(),
                scenario.employeeId(),
                scenario.leaveTypeId(),
                monday.getYear());
        assertThat(ledger.stream().map(row -> row.get("entry_type")))
                .containsExactlyInAnyOrder("OPENING", "DEDUCTION");
        Map<String, Object> deduction = ledger.stream()
                .filter(row -> "DEDUCTION".equals(row.get("entry_type")))
                .findFirst()
                .orElseThrow();
        assertThat((BigDecimal) deduction.get("amount_days"))
                .isEqualByComparingTo(new BigDecimal("-2.00"));
        assertThat(deduction.get("reference_id").toString()).isEqualTo(requestId);

        List<Map<String, Object>> attendance = attendanceRows(
                POSTGRES,
                scenario.admin().tenantId(),
                scenario.employeeId(),
                monday,
                tuesday);
        assertThat(attendance).hasSize(2);
        assertThat(attendance).allSatisfy(row -> {
            assertThat(row.get("attendance_status")).isEqualTo("ON_LEAVE");
            assertThat(row.get("check_in_at")).isNull();
            assertThat(row.get("check_out_at")).isNull();
        });
        assertThat(attendanceHistoryTypes(
                POSTGRES,
                scenario.admin().tenantId(),
                scenario.employeeId(),
                monday,
                tuesday)).containsOnly("LEAVE_APPROVED");
    }

    @Test
    void selfApprovalIsForbiddenByDefault() {
        Scenario scenario = setupTeamScenario(POSTGRES, "appr-self", true);
        LocalDate day = nextWorkingDay();
        ResponseEntity<JsonNode> applied = applyLeave(
                scenario.manager(),
                scenario.leaveTypeId(),
                day,
                day,
                false,
                null,
                "Manager own leave");
        assertThat(applied.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        ResponseEntity<JsonNode> approved = approveLeave(
                scenario.manager(), requestId(applied), "Self approval");

        assertThat(approved.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(approved.getBody().get("code").asString())
                .isEqualTo("LEAVE_SELF_APPROVAL_FORBIDDEN");
    }

    @Test
    void tenantAdminOverridesManagerStage() {
        Scenario scenario = setupTeamScenario(POSTGRES, "appr-override", true);
        LocalDate day = nextWorkingDay();
        ResponseEntity<JsonNode> applied = applyLeave(
                scenario.employee(),
                scenario.leaveTypeId(),
                day,
                day,
                false,
                null,
                "Manager is unavailable");
        assertThat(applied.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String requestId = requestId(applied);

        ResponseEntity<JsonNode> approved = approveLeave(
                scenario.admin(), requestId, "Admin override while manager is away");

        assertThat(approved.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(approved.getBody().get("request").get("status").asString())
                .isEqualTo("APPROVED");
        assertThat(approved.getBody().get("request").get("reviewRemarks").asString())
                .isEqualTo("Admin override while manager is away");
        assertThat(approved.getBody().get("approvals")).hasSize(1);
        assertThat(approved.getBody().get("approvals").get(0).get("action").asString())
                .isEqualTo("OVERRIDE");
        assertThat(approved.getBody().get("approvals").get(0).get("remarks").asString())
                .isEqualTo("Admin override while manager is away");
        assertThat((BigDecimal) findBalance(
                POSTGRES,
                scenario.admin().tenantId(),
                scenario.employeeId(),
                scenario.leaveTypeId(),
                day.getYear()).get("used_days"))
                .isEqualByComparingTo(new BigDecimal("1.00"));
        assertThat(attendanceRows(
                POSTGRES,
                scenario.admin().tenantId(),
                scenario.employeeId(),
                day,
                day)).hasSize(1);
    }

    @Test
    void tenantAdminCanApproveWithoutManager() {
        Scenario scenario = setupScenario(POSTGRES, "appr-admin", true);
        LocalDate day = nextWorkingDay();
        ResponseEntity<JsonNode> applied = applyLeave(
                scenario.employee(),
                scenario.leaveTypeId(),
                day,
                day,
                false,
                null,
                "No manager assigned");
        assertThat(applied.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        ResponseEntity<JsonNode> approved = approveLeave(
                scenario.admin(), requestId(applied), "HR fallback");

        assertThat(approved.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(approved.getBody().get("request").get("status").asString())
                .isEqualTo("APPROVED");
        assertThat(attendanceRows(
                POSTGRES,
                scenario.admin().tenantId(),
                scenario.employeeId(),
                day,
                day)).hasSize(1);
    }

    @Test
    void employeeCannotApproveAndManagerCannotApproveNonReport() {
        Scenario scenario = setupTeamScenario(POSTGRES, "appr-scope", true);
        LocalDate day = nextWorkingDay();
        ResponseEntity<JsonNode> applied = applyLeave(
                scenario.employee(),
                scenario.leaveTypeId(),
                day,
                day,
                false,
                null,
                "Scoped approval");
        assertThat(applied.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        ResponseEntity<JsonNode> byEmployee = approveLeave(
                scenario.employee(), requestId(applied), "Not allowed");
        assertThat(byEmployee.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        String outsiderEmail = "outsider-" + scenario.admin().slug() + "@example.com";
        Session outsider = createTenantUserWithRole(
                POSTGRES,
                scenario.admin(),
                outsiderEmail,
                "EMPLOYEE",
                "Olive",
                "Outsider");
        ResponseEntity<JsonNode> outsiderLeave = applyLeave(
                outsider,
                scenario.leaveTypeId(),
                day.plusDays(7),
                day.plusDays(7),
                false,
                null,
                "Outsider leave");
        assertThat(outsiderLeave.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        ResponseEntity<JsonNode> byManager = approveLeave(
                scenario.manager(), requestId(outsiderLeave), "Not my report");
        assertThat(byManager.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void rejectionLeavesBalanceAndAttendanceUnchanged() {
        Scenario scenario = setupTeamScenario(POSTGRES, "appr-reject", true);
        LocalDate day = nextWorkingDay();
        ResponseEntity<JsonNode> applied = applyLeave(
                scenario.employee(),
                scenario.leaveTypeId(),
                day,
                day,
                false,
                null,
                "Rejected request");
        String requestId = requestId(applied);

        ResponseEntity<JsonNode> rejected = rejectLeave(
                scenario.manager(), requestId, "Insufficient coverage");

        assertThat(rejected.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(rejected.getBody().get("request").get("status").asString())
                .isEqualTo("REJECTED");
        assertThat(rejected.getBody().get("approvals").get(0).get("action").asString())
                .isEqualTo("REJECTED");
        assertThat(ledgerRows(
                POSTGRES,
                scenario.admin().tenantId(),
                scenario.employeeId(),
                scenario.leaveTypeId(),
                day.getYear())).isEmpty();
        assertThat(attendanceRows(
                POSTGRES,
                scenario.admin().tenantId(),
                scenario.employeeId(),
                day,
                day)).isEmpty();
    }

    @Test
    void employeeCancelsPendingButNotApprovedRequest() {
        Scenario scenario = setupTeamScenario(POSTGRES, "appr-cancel", true);
        LocalDate day = nextWorkingDay();
        ResponseEntity<JsonNode> pending = applyLeave(
                scenario.employee(),
                scenario.leaveTypeId(),
                day,
                day,
                false,
                null,
                "Cancel pending");
        ResponseEntity<JsonNode> cancelled = cancelLeave(
                scenario.employee(), requestId(pending), "Plans changed");

        assertThat(cancelled.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(cancelled.getBody().get("request").get("status").asString())
                .isEqualTo("CANCELLED");
        assertThat(cancelled.getBody().get("approvals").get(0).get("action").asString())
                .isEqualTo("CANCELLED");

        ResponseEntity<JsonNode> approvedRequest = applyLeave(
                scenario.employee(),
                scenario.leaveTypeId(),
                day.plusDays(7),
                day.plusDays(7),
                false,
                null,
                "Approved then cancel");
        assertThat(approveLeave(
                scenario.manager(),
                requestId(approvedRequest),
                "Approved").getStatusCode()).isEqualTo(HttpStatus.OK);

        ResponseEntity<JsonNode> cancelApproved = cancelLeave(
                scenario.employee(),
                requestId(approvedRequest),
                "Too late");
        assertThat(cancelApproved.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(cancelApproved.getBody().get("code").asString())
                .isEqualTo("LEAVE_REQUEST_NOT_PENDING");
    }

    @Test
    void approvingTwiceIsRejected() {
        Scenario scenario = setupTeamScenario(POSTGRES, "appr-twice", true);
        LocalDate day = nextWorkingDay();
        ResponseEntity<JsonNode> applied = applyLeave(
                scenario.employee(),
                scenario.leaveTypeId(),
                day,
                day,
                false,
                null,
                "Double approval");
        String requestId = requestId(applied);
        assertThat(approveLeave(
                scenario.manager(), requestId, "First").getStatusCode())
                .isEqualTo(HttpStatus.OK);

        ResponseEntity<JsonNode> second = approveLeave(
                scenario.manager(), requestId, "Second");

        assertThat(second.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(second.getBody().get("code").asString())
                .isEqualTo("LEAVE_REQUEST_NOT_PENDING");
        assertThat(ledgerRows(
                POSTGRES,
                scenario.admin().tenantId(),
                scenario.employeeId(),
                scenario.leaveTypeId(),
                day.getYear())).hasSize(2);
    }

    @Test
    void insufficientBalanceBlocksApproval() {
        Scenario scenario = setupTeamScenario(POSTGRES, "appr-balance", true);
        LocalDate day = nextWorkingDay();
        ResponseEntity<JsonNode> applied = applyLeave(
                scenario.employee(),
                scenario.leaveTypeId(),
                day,
                day,
                false,
                null,
                "Needs two days");
        updatePolicyEntitlement(
                scenario.admin(), scenario.leaveTypeId(), new BigDecimal("0.50"));

        ResponseEntity<JsonNode> approved = approveLeave(
                scenario.manager(), requestId(applied), "Not enough balance");

        assertThat(approved.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(approved.getBody().get("code").asString())
                .isEqualTo("LEAVE_INSUFFICIENT_BALANCE");
        assertThat(ledgerRows(
                POSTGRES,
                scenario.admin().tenantId(),
                scenario.employeeId(),
                scenario.leaveTypeId(),
                day.getYear())).isEmpty();
        assertThat(attendanceRows(
                POSTGRES,
                scenario.admin().tenantId(),
                scenario.employeeId(),
                day,
                day)).isEmpty();
        assertThat(requestDetail(scenario.employee(), requestId(applied))
                .getBody().get("request").get("status").asString())
                .isEqualTo("PENDING");
    }

    @Test
    void lockedPeriodBlocksApprovalWithoutDeduction() {
        Scenario scenario = setupTeamScenario(POSTGRES, "appr-lock", true);
        LocalDate day = nextWorkingDay();
        ResponseEntity<JsonNode> applied = applyLeave(
                scenario.employee(),
                scenario.leaveTypeId(),
                day,
                day,
                false,
                null,
                "Locked at approval");
        assertThat(lockAttendancePeriod(scenario.admin(), day).getStatusCode())
                .isEqualTo(HttpStatus.CREATED);

        ResponseEntity<JsonNode> approved = approveLeave(
                scenario.manager(), requestId(applied), "After lock");

        assertThat(approved.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(approved.getBody().get("code").asString())
                .isEqualTo("ATTENDANCE_PERIOD_LOCKED");
        assertThat(ledgerRows(
                POSTGRES,
                scenario.admin().tenantId(),
                scenario.employeeId(),
                scenario.leaveTypeId(),
                day.getYear())).isEmpty();
        assertThat(attendanceRows(
                POSTGRES,
                scenario.admin().tenantId(),
                scenario.employeeId(),
                day,
                day)).isEmpty();
    }

    @Test
    void presenceStampBlocksApproval() {
        Scenario scenario = setupTeamScenario(POSTGRES, "appr-stamp", true);
        LocalDate day = nextWorkingDay();
        ResponseEntity<JsonNode> applied = applyLeave(
                scenario.employee(),
                scenario.leaveTypeId(),
                day,
                day,
                false,
                null,
                "Stamp after apply");
        insertAttendanceStamp(
                POSTGRES, scenario.admin().tenantId(), scenario.employeeId(), day);

        ResponseEntity<JsonNode> approved = approveLeave(
                scenario.manager(), requestId(applied), "Conflict");

        assertThat(approved.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(approved.getBody().get("code").asString())
                .isEqualTo("LEAVE_ATTENDANCE_CONFLICT");
        assertThat(ledgerRows(
                POSTGRES,
                scenario.admin().tenantId(),
                scenario.employeeId(),
                scenario.leaveTypeId(),
                day.getYear())).isEmpty();
    }

    @Test
    void approvalConvertsNonPresenceAttendanceRow() {
        Scenario scenario = setupTeamScenario(POSTGRES, "appr-convert", true);
        LocalDate day = nextWorkingDay();
        ResponseEntity<JsonNode> applied = applyLeave(
                scenario.employee(),
                scenario.leaveTypeId(),
                day,
                day,
                false,
                null,
                "Absent row");
        insertAttendanceStatus(
                POSTGRES,
                scenario.admin().tenantId(),
                scenario.employeeId(),
                day,
                "ABSENT");

        ResponseEntity<JsonNode> approved = approveLeave(
                scenario.manager(), requestId(applied), "Convert absent");

        assertThat(approved.getStatusCode()).isEqualTo(HttpStatus.OK);
        List<Map<String, Object>> rows = attendanceRows(
                POSTGRES,
                scenario.admin().tenantId(),
                scenario.employeeId(),
                day,
                day);
        assertThat(rows).hasSize(1);
        assertThat(rows.get(0).get("attendance_status")).isEqualTo("ON_LEAVE");
        assertThat(rows.get(0).get("check_in_at")).isNull();
        assertThat(rows.get(0).get("check_out_at")).isNull();
        assertThat(attendanceHistoryTypes(
                POSTGRES,
                scenario.admin().tenantId(),
                scenario.employeeId(),
                day,
                day)).containsExactly("LEAVE_APPROVED");
    }

    @Test
    void futureApprovedLeaveIsReportedAsUpcomingLeave() {
        Scenario scenario = setupScenario(POSTGRES, "upcoming-leave", false);
        LocalDate leaveDate = nextWorkingDay();
        ResponseEntity<JsonNode> applied = applyLeave(
                scenario.employee(),
                scenario.leaveTypeId(),
                leaveDate,
                leaveDate,
                false,
                null,
                "Future approved leave");
        assertThat(applied.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        ResponseEntity<JsonNode> approved = approveLeave(
                scenario.admin(), requestId(applied), "Approved future leave");
        assertThat(approved.getStatusCode()).isEqualTo(HttpStatus.OK);

        LocalDate today = LocalDate.now();
        ResponseEntity<JsonNode> summary = exchange(
                HttpMethod.GET,
                "/api/v1/attendance/summary?employeeId=" + scenario.employeeId()
                        + "&from=" + today + "&to=" + leaveDate,
                null,
                scenario.admin().token());
        assertThat(summary.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode body = summary.getBody();
        assertThat(body.get("onLeaveDays").asInt()).isZero();
        assertThat(body.get("upcomingLeaveDays").asInt()).isEqualTo(1);
        int total = body.get("totalDays").asInt();
        int accounted = body.get("presentDays").asInt()
                + body.get("workFromHomeDays").asInt()
                + body.get("halfDays").asInt()
                + body.get("absentDays").asInt()
                + body.get("onLeaveDays").asInt()
                + body.get("notMarkedDays").asInt()
                + body.get("weeklyOffDays").asInt()
                + body.get("holidayDays").asInt();
        assertThat(accounted).isLessThanOrEqualTo(total);
    }
}
