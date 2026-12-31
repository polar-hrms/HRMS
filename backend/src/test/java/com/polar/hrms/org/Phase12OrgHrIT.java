package com.polar.hrms.org;

import tools.jackson.databind.JsonNode;
import com.polar.hrms.audit.Phase9ITSupport;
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

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Phase 12 end-to-end coverage: organization depth, org chart, employee 360°
 * subresources, field-level security for statutory identifiers and bank
 * accounts, and tenant isolation of every new subresource.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class Phase12OrgHrIT extends Phase9ITSupport {

    @Container
    protected static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:17"));

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        databaseProperties(registry, POSTGRES);
    }

    @Override
    protected PostgreSQLContainer<?> postgresContainer() {
        return POSTGRES;
    }

    @Test
    void teamLeadIsAddedAsTeamMemberInTheSameTransaction() {
        Session admin = registerAndLogin("p12-team-lead");
        String leadId = createEmployee(
                admin, "lead-" + admin.slug() + "@example.com", "Leah", "Lead");
        ResponseEntity<JsonNode> team = exchange(HttpMethod.POST, "/api/v1/org/teams",
                Map.of("teamCode", "LEADTEAM", "teamName", "Lead Team",
                        "leadEmployeeId", leadId),
                admin.token());
        assertThat(team.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String teamId = team.getBody().get("teamId").asString();

        ResponseEntity<JsonNode> members = exchange(HttpMethod.GET,
                "/api/v1/org/teams/" + teamId + "/members", null, admin.token());
        assertThat(members.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(members.getBody()).hasSize(1);
        assertThat(members.getBody().get(0).get("employeeId").asString()).isEqualTo(leadId);
        assertThat(members.getBody().get(0).get("role").asString()).isEqualTo("LEAD");
    }

    @Test
    void organizationDepthResourcesAndChart() {
        Session admin = registerAndLogin("p12-org");

        String divisionId = createMaster(admin, "/api/v1/org/divisions", "divisionId",
                Map.of("divisionCode", "ENG", "divisionName", "Engineering"));
        String gradeId = createMaster(admin, "/api/v1/org/job-grades", "jobGradeId",
                Map.of("gradeCode", "L1", "gradeName", "Level 1", "level", 1,
                        "salaryBandMin", 100000, "salaryBandMax", 200000));
        String costCenterId = createMaster(admin, "/api/v1/org/cost-centers",
                "costCenterId",
                Map.of("costCenterCode", "CC-ENG", "costCenterName", "Engineering Cost"));
        String teamId = createMaster(admin, "/api/v1/org/teams", "teamId",
                Map.of("teamCode", "CORE", "teamName", "Core Platform",
                        "divisionId", divisionId));

        assertThat(divisionId).isNotBlank();
        assertThat(gradeId).isNotBlank();
        assertThat(costCenterId).isNotBlank();

        String managerId = createEmployee(
                admin, "mgr-" + admin.slug() + "@example.com", "Maya", "Manager");
        String reportId = createEmployeeReportingTo(
                admin, managerId, "rep-" + admin.slug() + "@example.com", "Ravi", "Report");

        ResponseEntity<JsonNode> member = exchange(HttpMethod.POST,
                "/api/v1/org/teams/" + teamId + "/members",
                Map.of("employeeId", reportId, "role", "MEMBER"), admin.token());
        assertThat(member.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(member.getBody().get("employeeId").asString()).isEqualTo(reportId);

        ResponseEntity<JsonNode> members = exchange(HttpMethod.GET,
                "/api/v1/org/teams/" + teamId + "/members", null, admin.token());
        assertThat(members.getBody()).hasSize(1);

        String positionId = createMaster(admin, "/api/v1/org/positions", "positionId",
                Map.of("positionCode", "SE-1", "positionTitle", "Software Engineer",
                        "jobGradeId", gradeId, "fteBudget", 1.0, "status", "OPEN"));
        ResponseEntity<JsonNode> filled = exchange(HttpMethod.PUT,
                "/api/v1/org/positions/" + positionId + "/incumbent",
                Map.of("employeeId", reportId), admin.token());
        assertThat(filled.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(filled.getBody().get("status").asString()).isEqualTo("FILLED");
        assertThat(filled.getBody().get("incumbentEmployeeId").asString()).isEqualTo(reportId);

        // One employee cannot fill two positions at the same time.
        String secondPositionId = createMaster(admin, "/api/v1/org/positions",
                "positionId",
                Map.of("positionCode", "SE-2", "positionTitle", "Engineer II",
                        "fteBudget", 1.0, "status", "OPEN"));
        ResponseEntity<JsonNode> conflict = exchange(HttpMethod.PUT,
                "/api/v1/org/positions/" + secondPositionId + "/incumbent",
                Map.of("employeeId", reportId), admin.token());
        assertThat(conflict.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);

        ResponseEntity<JsonNode> chart = exchange(
                HttpMethod.GET, "/api/v1/org/chart", null, admin.token());
        assertThat(chart.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(chart.getBody()).isNotEmpty();
        JsonNode managerNode = findByEmployeeId(chart.getBody(), managerId);
        assertThat(managerNode).isNotNull();
        assertThat(managerNode.get("children")).hasSize(1);
        assertThat(managerNode.get("children").get(0).get("employeeId").asString())
                .isEqualTo(reportId);

        ResponseEntity<JsonNode> hierarchy = exchange(HttpMethod.GET,
                "/api/v1/employees/" + managerId + "/hierarchy?depth=2", null, admin.token());
        assertThat(hierarchy.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(hierarchy.getBody().get("descendants")).hasSize(1);
        assertThat(hierarchy.getBody().get("descendants").get(0)
                .get("employeeId").asString()).isEqualTo(reportId);

        ResponseEntity<JsonNode> divisions = exchange(
                HttpMethod.GET, "/api/v1/org/divisions", null, admin.token());
        assertThat(divisions.getBody().get("totalElements").asInt()).isEqualTo(1);
    }

    @Test
    void statutoryIdentifiersAreNeverReturnedInPlaintext() {
        Session admin = registerAndLogin("p12-stat");
        String employeeEmail = "stat-" + admin.slug() + "@example.com";
        Session employee = createTenantUserWithRole(
                POSTGRES, admin, employeeEmail, "EMPLOYEE", "Sara", "Statutory");
        String employeeId = findEmployeeId(admin, employeeEmail);

        ResponseEntity<JsonNode> created = exchange(HttpMethod.POST,
                "/api/v1/employees/" + employeeId + "/statutory-ids",
                Map.of("idType", "PAN", "idValue", "ABCDE1234F"), admin.token());
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(created.getBody().get("maskedValue").asString())
                .isEqualTo("ABCD****234F");
        assertThat(created.getBody().get("idValue").isNull()).isTrue();

        // Tenant admin holds EMPLOYEE_STATUTORY_READ: still masked, but audited.
        ResponseEntity<JsonNode> privileged = exchange(HttpMethod.GET,
                "/api/v1/employees/" + employeeId + "/statutory-ids", null, admin.token());
        assertThat(privileged.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(privileged.getBody().get(0).get("idValue").isNull()).isTrue();
        assertThat(privileged.getBody().get(0).get("revealed").asBoolean()).isFalse();
        assertThat(privileged.getBody().get(0).get("maskedValue").asString())
                .isEqualTo("ABCD****234F");

        JsonNode audit = auditEvents(admin, "action=STATUTORY_ID_VIEWED&size=20");
        assertThat(audit.get("totalElements").asLong()).isGreaterThanOrEqualTo(1);
        assertThat(audit.get("content").get(0).get("safeMetadata").get("employeeId").asString())
                .isEqualTo(employeeId);

        // The employee has only EMPLOYEE_READ_SELF: masked response, no audit entry.
        ResponseEntity<JsonNode> masked = exchange(HttpMethod.GET,
                "/api/v1/employees/" + employeeId + "/statutory-ids", null, employee.token());
        assertThat(masked.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(masked.getBody().get(0).get("idValue").isNull()).isTrue();
        assertThat(masked.getBody().get(0).get("revealed").asBoolean()).isFalse();
        assertThat(masked.getBody().get(0).get("maskedValue").asString())
                .isEqualTo("ABCD****234F");

        // Plaintext is never stored: the owner connection sees ciphertext only.
        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        byte[] stored = owner.queryForObject("""
                SELECT id_value_encrypted FROM polar_emp.emp_employee_statutory_ids
                WHERE employee_id = ? AND id_type = 'PAN'
                """, byte[].class, UUID.fromString(employeeId));
        assertThat(stored).isNotNull();
        String ciphertext = new String(stored, StandardCharsets.ISO_8859_1);
        assertThat(ciphertext).doesNotContain("ABCDE1234F");

        // Cross-tenant reads resolve to 404 before any field is considered.
        Session other = registerAndLogin("p12-stat-other");
        ResponseEntity<JsonNode> hidden = exchange(HttpMethod.GET,
                "/api/v1/employees/" + employeeId + "/statutory-ids", null, other.token());
        assertThat(hidden.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void bankAccountsAreEncryptedAndNeverReturnedInPlaintext() {
        Session admin = registerAndLogin("p12-bank");
        String employeeEmail = "bank-" + admin.slug() + "@example.com";
        Session employee = createTenantUserWithRole(
                POSTGRES, admin, employeeEmail, "EMPLOYEE", "Bela", "Bank");
        String employeeId = findEmployeeId(admin, employeeEmail);

        ResponseEntity<JsonNode> created = exchange(HttpMethod.POST,
                "/api/v1/employees/" + employeeId + "/bank-accounts",
                Map.of("accountHolderName", "Bela Bank",
                        "accountNumber", "123456789012",
                        "ifsc", "HDFC0001234",
                        "bankName", "HDFC Bank",
                        "accountType", "SAVINGS",
                        "primary", true), admin.token());
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(created.getBody().get("maskedAccountNumber").asString())
                .isEqualTo("****9012");

        String bankAccountId = created.getBody().get("bankAccountId").asString();

        // EMPLOYEE_BANK_READ still only receives the mask, and the view is audited.
        ResponseEntity<JsonNode> privileged = exchange(HttpMethod.GET,
                "/api/v1/employees/" + employeeId + "/bank-accounts", null, admin.token());
        assertThat(privileged.getBody().get(0).get("accountNumber").isNull()).isTrue();
        assertThat(privileged.getBody().get(0).get("maskedAccountNumber").asString())
                .isEqualTo("****9012");
        JsonNode bankAudit = auditEvents(admin, "action=BANK_ACCOUNT_VIEWED&size=20");
        assertThat(bankAudit.get("totalElements").asLong()).isGreaterThanOrEqualTo(1);

        ResponseEntity<JsonNode> masked = exchange(HttpMethod.GET,
                "/api/v1/employees/" + employeeId + "/bank-accounts", null, employee.token());
        assertThat(masked.getBody().get(0).get("accountNumber").isNull()).isTrue();
        assertThat(masked.getBody().get(0).get("maskedAccountNumber").asString())
                .isEqualTo("****9012");

        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        byte[] stored = owner.queryForObject("""
                SELECT account_number_encrypted FROM polar_emp.emp_employee_bank_accounts
                WHERE employee_id = ?
                """, byte[].class, UUID.fromString(employeeId));
        assertThat(new String(stored, StandardCharsets.ISO_8859_1))
                .doesNotContain("123456789012");

        // A blank account number on update keeps the existing ciphertext/mask.
        ResponseEntity<JsonNode> kept = exchange(HttpMethod.PUT,
                "/api/v1/employees/" + employeeId + "/bank-accounts/" + bankAccountId,
                Map.of("accountHolderName", "Bela Bank",
                        "accountNumber", "",
                        "ifsc", "HDFC0001234",
                        "bankName", "HDFC Bank",
                        "accountType", "SAVINGS",
                        "primary", true), admin.token());
        assertThat(kept.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(kept.getBody().get("maskedAccountNumber").asString()).isEqualTo("****9012");
        assertThat(kept.getBody().get("accountNumber").isNull()).isTrue();

        // Supplying a new number replaces the mask and encrypts the new value.
        ResponseEntity<JsonNode> replaced = exchange(HttpMethod.PUT,
                "/api/v1/employees/" + employeeId + "/bank-accounts/" + bankAccountId,
                Map.of("accountHolderName", "Bela Bank",
                        "accountNumber", "987654321098",
                        "ifsc", "HDFC0001234",
                        "bankName", "HDFC Bank",
                        "accountType", "SAVINGS",
                        "primary", true), admin.token());
        assertThat(replaced.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(replaced.getBody().get("maskedAccountNumber").asString()).isEqualTo("****1098");
        assertThat(replaced.getBody().get("accountNumber").isNull()).isTrue();
        byte[] replacedStored = owner.queryForObject("""
                SELECT account_number_encrypted FROM polar_emp.emp_employee_bank_accounts
                WHERE employee_id = ?
                """, byte[].class, UUID.fromString(employeeId));
        assertThat(new String(replacedStored, StandardCharsets.ISO_8859_1))
                .doesNotContain("987654321098");

        Session other = registerAndLogin("p12-bank-other");
        assertThat(exchange(HttpMethod.GET,
                "/api/v1/employees/" + employeeId + "/bank-accounts", null, other.token())
                .getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void educationFamilyAndExitWorkflow() {
        Session admin = registerAndLogin("p12-life");
        String employeeId = createEmployee(
                admin, "life-" + admin.slug() + "@example.com", "Lina", "Lifecycle");

        ResponseEntity<JsonNode> firstEducation = exchange(HttpMethod.POST,
                "/api/v1/employees/" + employeeId + "/education",
                Map.of("degree", "B.E. Computer Science",
                        "institution", "Hyderabad University",
                        "startDate", "2016-06-01",
                        "endDate", "2020-05-30",
                        "highest", true), admin.token());
        assertThat(firstEducation.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        ResponseEntity<JsonNode> secondEducation = exchange(HttpMethod.POST,
                "/api/v1/employees/" + employeeId + "/education",
                Map.of("degree", "M.Tech Software Engineering",
                        "institution", "IIT Bombay",
                        "highest", true), admin.token());
        assertThat(secondEducation.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        ResponseEntity<JsonNode> education = exchange(HttpMethod.GET,
                "/api/v1/employees/" + employeeId + "/education", null, admin.token());
        assertThat(education.getBody()).hasSize(2);
        long highestCount = 0;
        for (JsonNode record : education.getBody()) {
            if (record.get("highest").asBoolean()) {
                highestCount++;
            }
        }
        assertThat(highestCount).isEqualTo(1);

        ResponseEntity<JsonNode> family = exchange(HttpMethod.POST,
                "/api/v1/employees/" + employeeId + "/family",
                Map.of("relation", "SPOUSE",
                        "fullName", "Nina Lifecycle",
                        "nominee", true,
                        "dependent", true,
                        "idType", "PAN",
                        "idValue", "PQRSX9876L",
                        "nominationDetails", Map.of("pf", 50, "gratuity", 50)), admin.token());
        assertThat(family.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(family.getBody().get("maskedIdValue").asString())
                .isEqualTo("PQRS****876L");

        ResponseEntity<JsonNode> exit = exchange(HttpMethod.POST,
                "/api/v1/employees/" + employeeId + "/exit",
                Map.of("resignationDate", LocalDate.now().toString(),
                        "lastWorkingDay", LocalDate.now().plusDays(30).toString(),
                        "exitType", "RESIGNATION",
                        "noticePeriodDays", 30), admin.token());
        assertThat(exit.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(exit.getBody().get("clearanceItems")).hasSize(6);
        assertThat(exit.getBody().get("pendingClearanceCount").asLong()).isEqualTo(6);
        assertThat(exit.getBody().get("clearanceStatus").asString()).isEqualTo("PENDING");

        JsonNode employeeAfter = employeeDetail(admin, employeeId);
        assertThat(employeeAfter.get("employmentStatus").asString()).isEqualTo("ON_NOTICE");

        String firstItemId = exit.getBody().get("clearanceItems").get(0)
                .get("clearanceItemId").asString();
        ResponseEntity<JsonNode> cleared = exchange(HttpMethod.PUT,
                "/api/v1/employees/" + employeeId + "/exit/clearance/" + firstItemId,
                Map.of("status", "CLEARED", "remarks", "Laptop returned"), admin.token());
        assertThat(cleared.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(cleared.getBody().get("status").asString()).isEqualTo("CLEARED");

        ResponseEntity<JsonNode> afterOne = exchange(HttpMethod.GET,
                "/api/v1/employees/" + employeeId + "/exit", null, admin.token());
        assertThat(afterOne.getBody().get("pendingClearanceCount").asLong()).isEqualTo(5);
        assertThat(afterOne.getBody().get("clearanceStatus").asString())
                .isEqualTo("IN_PROGRESS");

        ResponseEntity<JsonNode> duplicate = exchange(HttpMethod.POST,
                "/api/v1/employees/" + employeeId + "/exit",
                Map.of("resignationDate", LocalDate.now().toString(),
                        "lastWorkingDay", LocalDate.now().plusDays(10).toString(),
                        "exitType", "RESIGNATION"), admin.token());
        assertThat(duplicate.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(duplicate.getBody().get("code").asString())
                .isEqualTo("EXIT_ALREADY_INITIATED");
    }

    @Test
    void probationDatesAreStoredOnEmployee() {
        Session admin = registerAndLogin("p12-probation");
        String typeId = createMaster(admin, "/api/v1/org/employment-types", "employmentTypeId",
                Map.of("employmentTypeCode", "PROB", "employmentTypeName", "Probationary",
                        "probationPeriodMonths", 3));
        LocalDate joining = LocalDate.now().minusMonths(1);
        String email = "prob-" + admin.slug() + "@example.com";
        ResponseEntity<JsonNode> created = exchange(HttpMethod.POST, "/api/v1/employees",
                Map.of("firstName", "Pia", "lastName", "Probation",
                        "officialEmail", email, "dateOfJoining", joining.toString(),
                        "contactNumber", "+91 90000 00000", "employmentTypeId", typeId),
                admin.token());
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String employeeId = created.getBody().get("employeeId").asString();
        assertThat(employeeDetail(admin, employeeId).get("probationEndDate").asString())
                .isEqualTo(joining.plusMonths(3).toString());

        ResponseEntity<JsonNode> review = exchange(HttpMethod.POST,
                "/api/v1/employees/" + employeeId + "/probation-review",
                Map.of("effectiveDate", LocalDate.now().toString(), "remarks", "Confirmed"),
                admin.token());
        assertThat(review.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode confirmed = employeeDetail(admin, employeeId);
        assertThat(confirmed.get("confirmationDate").asString())
                .isEqualTo(LocalDate.now().toString());
    }

    @Test
    void lifecycleEventsAreAppendOnlyAndCrossTenantEducationIsHidden() {
        Session admin = registerAndLogin("p12-events");
        String employeeId = createEmployee(
                admin, "events-" + admin.slug() + "@example.com", "Eli", "Events");

        ResponseEntity<JsonNode> promotion = exchange(HttpMethod.POST,
                "/api/v1/employees/" + employeeId + "/lifecycle-events",
                Map.of("eventType", "PROMOTION",
                        "effectiveDate", LocalDate.now().toString(),
                        "newValues", Map.of("designation", "Senior Engineer")),
                admin.token());
        assertThat(promotion.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        ResponseEntity<JsonNode> review = exchange(HttpMethod.POST,
                "/api/v1/employees/" + employeeId + "/probation-review",
                Map.of("remarks", "Confirmed after six months"), admin.token());
        assertThat(review.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(review.getBody().get("eventType").asString()).isEqualTo("CONFIRMATION");

        ResponseEntity<JsonNode> events = exchange(HttpMethod.GET,
                "/api/v1/employees/" + employeeId + "/lifecycle-events", null, admin.token());
        assertThat(events.getBody()).hasSize(2);

        exchange(HttpMethod.POST, "/api/v1/employees/" + employeeId + "/education",
                Map.of("degree", "B.Com", "highest", false), admin.token());

        Session other = registerAndLogin("p12-events-other");
        assertThat(exchange(HttpMethod.GET,
                "/api/v1/employees/" + employeeId + "/education", null, other.token())
                .getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(exchange(HttpMethod.GET,
                "/api/v1/employees/" + employeeId + "/lifecycle-events", null, other.token())
                .getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void lifecycleEventsApplyEmployeeMasterChanges() {
        Session admin = registerAndLogin("p12-lifecycle-effects");
        String departmentId = createMaster(admin, "/api/v1/org/departments", "departmentId",
                Map.of("departmentCode", "OPS", "departmentName", "Operations"));
        String designationId = createMaster(admin, "/api/v1/org/designations", "designationId",
                Map.of("designationCode", "SE2", "designationName", "Senior Engineer"));
        String managerId = createEmployee(
                admin, "mgr-lc-" + admin.slug() + "@example.com", "Maya", "Manager");
        String employeeId = createEmployee(
                admin, "emp-lc-" + admin.slug() + "@example.com", "Eli", "Employee");

        // WF-EMP-002: transfer updates department and reporting manager.
        ResponseEntity<JsonNode> transfer = exchange(HttpMethod.POST,
                "/api/v1/employees/" + employeeId + "/lifecycle-events",
                Map.of("eventType", "TRANSFER",
                        "effectiveDate", LocalDate.now().toString(),
                        "newValues", Map.of(
                                "departmentId", departmentId,
                                "reportingManagerId", managerId)),
                admin.token());
        assertThat(transfer.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        JsonNode afterTransfer = employeeDetail(admin, employeeId);
        assertThat(afterTransfer.get("departmentId").asString()).isEqualTo(departmentId);
        assertThat(afterTransfer.get("reportingManagerId").asString()).isEqualTo(managerId);

        // Promotion updates the designation.
        ResponseEntity<JsonNode> promotion = exchange(HttpMethod.POST,
                "/api/v1/employees/" + employeeId + "/lifecycle-events",
                Map.of("eventType", "PROMOTION",
                        "effectiveDate", LocalDate.now().toString(),
                        "newValues", Map.of("designationId", designationId)),
                admin.token());
        assertThat(promotion.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(employeeDetail(admin, employeeId).get("designationId").asString())
                .isEqualTo(designationId);

        // Self-reporting manager is rejected and leaves the record unchanged.
        ResponseEntity<JsonNode> invalid = exchange(HttpMethod.POST,
                "/api/v1/employees/" + employeeId + "/lifecycle-events",
                Map.of("eventType", "DEMOTION",
                        "effectiveDate", LocalDate.now().toString(),
                        "newValues", Map.of("reportingManagerId", employeeId)),
                admin.token());
        assertThat(invalid.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(employeeDetail(admin, employeeId).get("reportingManagerId").asString())
                .isEqualTo(managerId);

        // Rehire: only a terminated employee can be rehired; the status returns to ACTIVE.
        ResponseEntity<JsonNode> terminate = exchange(HttpMethod.PATCH,
                "/api/v1/employees/" + employeeId + "/status",
                Map.of("employmentStatus", "TERMINATED"), admin.token());
        assertThat(terminate.getStatusCode()).isEqualTo(HttpStatus.OK);
        ResponseEntity<JsonNode> rehire = exchange(HttpMethod.POST,
                "/api/v1/employees/" + employeeId + "/lifecycle-events",
                Map.of("eventType", "REHIRE",
                        "effectiveDate", LocalDate.now().toString()),
                admin.token());
        assertThat(rehire.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(employeeDetail(admin, employeeId).get("employmentStatus").asString())
                .isEqualTo("ACTIVE");
        ResponseEntity<JsonNode> rehireAgain = exchange(HttpMethod.POST,
                "/api/v1/employees/" + employeeId + "/lifecycle-events",
                Map.of("eventType", "REHIRE",
                        "effectiveDate", LocalDate.now().plusDays(1).toString()),
                admin.token());
        assertThat(rehireAgain.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    private String createMaster(Session session, String path, String idField,
                                Map<String, Object> body) {
        ResponseEntity<JsonNode> response = exchange(HttpMethod.POST, path, body, session.token());
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return response.getBody().get(idField).asString();
    }

    private JsonNode findByEmployeeId(JsonNode nodes, String employeeId) {
        for (JsonNode node : nodes) {
            if (employeeId.equals(node.get("employeeId").asString())) {
                return node;
            }
            JsonNode match = findByEmployeeId(node.get("children"), employeeId);
            if (match != null) {
                return match;
            }
        }
        return null;
    }

}
