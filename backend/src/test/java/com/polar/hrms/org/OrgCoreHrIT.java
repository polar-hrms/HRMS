package com.polar.hrms.org;

import tools.jackson.databind.JsonNode;
import com.polar.hrms.auth.dto.LoginResponse;
import com.polar.hrms.auth.dto.TenantRegistrationRequest;
import com.polar.hrms.auth.dto.TenantRegistrationResponse;
import com.polar.hrms.support.AbstractPostgresIT;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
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

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class OrgCoreHrIT extends AbstractPostgresIT {

    @Container
    protected static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:17"));

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        databaseProperties(registry, POSTGRES);
    }

    private static final String PASSWORD = "StrongPass#2026";

    @Value("${APP_PLATFORM_ADMIN_PASSWORD}")
    private String platformAdminPassword;

    @Test
    void branchCreationHonorsPlanLimit() {
        Session session = registerAndLogin("limit");
        String first = createMaster(
                session, "/api/v1/org/branches", "branchId",
                Map.of("branchCode", "HYD", "branchName", "Hyderabad Branch"));
        assertThat(first).isNotBlank();

        ResponseEntity<JsonNode> second = exchange(
                HttpMethod.POST, "/api/v1/org/branches",
                Map.of("branchCode", "BLR", "branchName", "Bengaluru Branch"),
                session.token());
        assertThat(second.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(second.getBody().get("code").asString()).isEqualTo("PLAN_LIMIT_REACHED");
    }

    @Test
    void organizationProfileAndMasterDataLifecycle() {
        Session session = registerAndLogin("org");

        ResponseEntity<JsonNode> profile = exchange(
                HttpMethod.GET, "/api/v1/org/profile", null, session.token());
        assertThat(profile.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(profile.getBody().get("employeeCodePrefix").asString()).isEqualTo("POL");
        assertThat(profile.getBody().get("timezone").asString()).isEqualTo("Asia/Kolkata");

        ResponseEntity<JsonNode> updatedProfile = exchange(
                HttpMethod.PUT,
                "/api/v1/org/profile",
                Map.ofEntries(
                        Map.entry("legalName", session.organizationName()),
                        Map.entry("businessEmail", "hq-" + session.slug() + "@example.com"),
                        Map.entry("country", "IN"),
                        Map.entry("timezone", "Asia/Kolkata"),
                        Map.entry("dateFormat", "DD-MM-YYYY"),
                        Map.entry("weekStart", 1),
                        Map.entry("financialYearStartMonth", 4),
                        Map.entry("defaultWorkingDays", 5),
                        Map.entry("employeeCodePrefix", "ACME")),
                session.token());
        assertThat(updatedProfile.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(updatedProfile.getBody().get("employeeCodePrefix").asString()).isEqualTo("ACME");

        String departmentId = createDepartment(session, "ENG", "Engineering", null);
        ResponseEntity<JsonNode> departments = exchange(
                HttpMethod.GET, "/api/v1/org/departments?q=engineering", null, session.token());
        assertThat(departments.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(departments.getBody().get("totalElements").asInt()).isEqualTo(1);
        assertThat(departments.getBody().get("content").get(0).get("departmentName").asString())
                .isEqualTo("Engineering");

        String designationId = createMaster(
                session, "/api/v1/org/designations", "designationId",
                Map.of("designationCode", "SE", "designationName", "Software Engineer"));
        String branchId = createMaster(
                session, "/api/v1/org/branches", "branchId",
                Map.of("branchCode", "HYD", "branchName", "Hyderabad Branch"));
        String locationId = createMaster(
                session, "/api/v1/org/work-locations", "workLocationId",
                Map.of(
                        "branchId", branchId,
                        "workLocationCode", "HYD-HQ",
                        "workLocationName", "Hyderabad HQ"));
        String employmentTypeId = createMaster(
                session, "/api/v1/org/employment-types", "employmentTypeId",
                Map.of("employmentTypeCode", "FULL", "employmentTypeName", "Full Time"));

        assertThat(departmentId).isNotBlank();
        assertThat(designationId).isNotBlank();
        assertThat(locationId).isNotBlank();
        assertThat(employmentTypeId).isNotBlank();

        ResponseEntity<JsonNode> location = exchange(
                HttpMethod.GET,
                "/api/v1/org/work-locations/" + locationId,
                null,
                session.token());
        assertThat(location.getBody().get("branchName").asString()).isEqualTo("Hyderabad Branch");

        ResponseEntity<JsonNode> deactivated = exchange(
                HttpMethod.PATCH,
                "/api/v1/org/departments/" + departmentId + "/status",
                Map.of("status", "INACTIVE"),
                session.token());
        assertThat(deactivated.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(deactivated.getBody().get("active").asBoolean()).isFalse();
    }

    @Test
    void employeeLifecycleEnforcesCodesVisibilityAndStatusTransitions() {
        Session session = registerAndLogin("emp");
        String departmentId = createDepartment(session, "ENG", "Engineering", null);
        String designationId = createMaster(
                session, "/api/v1/org/designations", "designationId",
                Map.of("designationCode", "SE", "designationName", "Software Engineer"));
        String branchId = createMaster(
                session, "/api/v1/org/branches", "branchId",
                Map.of("branchCode", "HYD", "branchName", "Hyderabad Branch"));
        String locationId = createMaster(
                session, "/api/v1/org/work-locations", "workLocationId",
                Map.of("branchId", branchId, "workLocationCode", "HYD-HQ",
                        "workLocationName", "Hyderabad HQ"));
        String employmentTypeId = createMaster(
                session, "/api/v1/org/employment-types", "employmentTypeId",
                Map.of("employmentTypeCode", "FULL", "employmentTypeName", "Full Time"));

        Map<String, Object> request = employeeRequest(
                "lifecycle-" + session.slug() + "@example.com",
                "personal-" + session.slug() + "@example.com",
                LocalDate.now().minusYears(28),
                LocalDate.now(),
                departmentId,
                designationId,
                null,
                locationId,
                employmentTypeId);
        ResponseEntity<JsonNode> created = exchange(
                HttpMethod.POST, "/api/v1/employees", request, session.token());
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String employeeId = created.getBody().get("employeeId").asString();
        // POL-0001 belongs to the auto-provisioned administrator profile.
        assertThat(created.getBody().get("employeeCode").asString()).isEqualTo("POL-0002");
        assertThat(created.getBody().get("personalEmail").asString())
                .isEqualTo("personal-" + session.slug() + "@example.com");
        assertThat(created.getBody().get("dateOfBirth").asString())
                .isEqualTo(LocalDate.now().minusYears(28).toString());

        ResponseEntity<JsonNode> list = exchange(
                HttpMethod.GET, "/api/v1/employees", null, session.token());
        assertThat(list.getStatusCode()).isEqualTo(HttpStatus.OK);
        // The registered administrator now always has a profile of their own.
        assertThat(list.getBody().get("totalElements").asInt()).isEqualTo(2);
        JsonNode summary = null;
        for (JsonNode row : list.getBody().get("content")) {
            if (employeeId.equals(row.get("employeeId").asString())) {
                summary = row;
            }
        }
        assertThat(summary).isNotNull();
        assertThat(summary.has("personalEmail")).isFalse();
        assertThat(summary.has("contactNumber")).isFalse();
        assertThat(summary.has("dateOfBirth")).isFalse();
        assertThat(summary.has("emergencyContacts")).isFalse();
        assertThat(summary.get("departmentName").asString()).isEqualTo("Engineering");

        ResponseEntity<JsonNode> me = exchange(
                HttpMethod.GET, "/api/v1/employees/me", null, session.token());
        assertThat(me.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(me.getBody().get("officialEmail").asString()).isEqualTo(session.email());
        assertThat(me.getBody().get("employeeCode").asString()).isEqualTo("POL-0001");

        ResponseEntity<JsonNode> address = exchange(
                HttpMethod.POST,
                "/api/v1/employees/" + employeeId + "/addresses",
                Map.of(
                        "addressType", "CURRENT",
                        "addressLine1", "12 MG Road",
                        "city", "Hyderabad",
                        "state", "Telangana",
                        "pinCode", "500001",
                        "country", "IN"),
                session.token());
        assertThat(address.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        ResponseEntity<JsonNode> contact = exchange(
                HttpMethod.POST,
                "/api/v1/employees/" + employeeId + "/contacts",
                Map.of(
                        "contactType", "EMERGENCY",
                        "contactValue", "+91 90000 11111",
                        "contactName", "Emergency Contact",
                        "relationship", "Sibling"),
                session.token());
        assertThat(contact.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        ResponseEntity<JsonNode> document = exchange(
                HttpMethod.POST,
                "/api/v1/employees/" + employeeId + "/documents",
                Map.of(
                        "documentType", "CONTRACT",
                        "documentName", "Employment Contract",
                        "documentUrl", "https://files.example.com/contract.pdf",
                        "issuedDate", LocalDate.now().toString()),
                session.token());
        assertThat(document.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        ResponseEntity<JsonNode> addresses = exchange(
                HttpMethod.GET,
                "/api/v1/employees/" + employeeId + "/addresses",
                null,
                session.token());
        assertThat(addresses.getBody()).hasSize(1);
        ResponseEntity<JsonNode> contacts = exchange(
                HttpMethod.GET,
                "/api/v1/employees/" + employeeId + "/contacts",
                null,
                session.token());
        assertThat(contacts.getBody().get(0).get("contactType").asString()).isEqualTo("EMERGENCY");
        ResponseEntity<JsonNode> documents = exchange(
                HttpMethod.GET,
                "/api/v1/employees/" + employeeId + "/documents",
                null,
                session.token());
        assertThat(documents.getBody()).hasSize(1);

        ResponseEntity<JsonNode> onNotice = exchange(
                HttpMethod.PATCH,
                "/api/v1/employees/" + employeeId + "/status",
                Map.of("employmentStatus", "ON_NOTICE"),
                session.token());
        assertThat(onNotice.getBody().get("employmentStatus").asString()).isEqualTo("ON_NOTICE");

        ResponseEntity<JsonNode> terminated = exchange(
                HttpMethod.PATCH,
                "/api/v1/employees/" + employeeId + "/status",
                Map.of("employmentStatus", "TERMINATED"),
                session.token());
        assertThat(terminated.getBody().get("employmentStatus").asString()).isEqualTo("TERMINATED");

        ResponseEntity<JsonNode> invalidTransition = exchange(
                HttpMethod.PATCH,
                "/api/v1/employees/" + employeeId + "/status",
                Map.of("employmentStatus", "ACTIVE"),
                session.token());
        assertThat(invalidTransition.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(invalidTransition.getBody().get("code").asString())
                .isEqualTo("INVALID_STATUS_TRANSITION");

        ResponseEntity<JsonNode> duplicateCode = exchange(
                HttpMethod.POST,
                "/api/v1/employees",
                employeeRequest(
                        "second-" + session.slug() + "@example.com",
                        "second-personal-" + session.slug() + "@example.com",
                        LocalDate.now().minusYears(30),
                        LocalDate.now(),
                        departmentId,
                        designationId,
                        null,
                        locationId,
                        employmentTypeId,
                        "POL-0001"),
                session.token());
        assertThat(duplicateCode.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(duplicateCode.getBody().get("code").asString()).isEqualTo("CODE_ALREADY_EXISTS");

        ResponseEntity<JsonNode> farFutureJoining = exchange(
                HttpMethod.POST,
                "/api/v1/employees",
                employeeRequest(
                        "future-" + session.slug() + "@example.com",
                        "future-personal-" + session.slug() + "@example.com",
                        LocalDate.now().minusYears(30),
                        LocalDate.now().plusDays(31),
                        departmentId,
                        designationId,
                        null,
                        locationId,
                        employmentTypeId),
                session.token());
        assertThat(farFutureJoining.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(farFutureJoining.getBody().get("code").asString()).isEqualTo("VALIDATION_ERROR");

        ResponseEntity<JsonNode> second = exchange(
                HttpMethod.POST,
                "/api/v1/employees",
                employeeRequest(
                        "second-" + session.slug() + "@example.com",
                        null,
                        null,
                        LocalDate.now(),
                        departmentId,
                        designationId,
                        null,
                        locationId,
                        employmentTypeId),
                session.token());
        assertThat(second.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(second.getBody().get("employeeCode").asString()).isEqualTo("POL-0003");

        ResponseEntity<JsonNode> deleted = exchange(
                HttpMethod.DELETE, "/api/v1/employees/" + employeeId, null, session.token());
        assertThat(deleted.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        ResponseEntity<JsonNode> afterDelete = exchange(
                HttpMethod.GET, "/api/v1/employees/" + employeeId, null, session.token());
        assertThat(afterDelete.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);

        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        Boolean softDeleted = owner.queryForObject(
                "SELECT is_deleted FROM polar_emp.emp_employees WHERE employee_id = ?",
                Boolean.class,
                UUID.fromString(employeeId));
        assertThat(softDeleted).isTrue();
    }

    @Test
    void managerSeesDirectReportsThroughTeamEndpoint() {
        Session session = registerAndLogin("team");
        String managerId = createEmployeeFor(session, session.email(), null);
        String reportId = createEmployeeFor(
                session, "report-" + session.slug() + "@example.com", managerId);

        ResponseEntity<JsonNode> team = exchange(
                HttpMethod.GET, "/api/v1/employees/me/team", null, session.token());
        assertThat(team.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(team.getBody()).hasSize(1);
        assertThat(team.getBody().get(0).get("employeeId").asString()).isEqualTo(reportId);
        assertThat(team.getBody().get(0).get("reportingManagerId").asString())
                .isEqualTo(managerId);
    }

    @Test
    void organizationReferencesProtectActiveEmployeesAndHierarchy() {
        Session session = registerAndLogin("guard");
        String parentId = createDepartment(session, "PARENT", "Parent", null);
        String childId = createDepartment(session, "CHILD", "Child", parentId);

        ResponseEntity<JsonNode> parentDelete = exchange(
                HttpMethod.DELETE,
                "/api/v1/org/departments/" + parentId,
                null,
                session.token());
        assertThat(parentDelete.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(parentDelete.getBody().get("code").asString()).isEqualTo("VALIDATION_ERROR");

        String employeeId = createEmployeeFor(session, "guard-" + session.slug() + "@example.com",
                null, childId);

        ResponseEntity<JsonNode> childDelete = exchange(
                HttpMethod.DELETE,
                "/api/v1/org/departments/" + childId,
                null,
                session.token());
        assertThat(childDelete.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(childDelete.getBody().get("code").asString()).isEqualTo("IN_USE_BY_EMPLOYEES");

        assertThat(exchange(
                HttpMethod.PATCH,
                "/api/v1/employees/" + employeeId + "/status",
                Map.of("employmentStatus", "INACTIVE"),
                session.token()).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(exchange(
                HttpMethod.DELETE,
                "/api/v1/employees/" + employeeId,
                null,
                session.token()).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        ResponseEntity<JsonNode> childDeleteAfterEmployeeRemoval = exchange(
                HttpMethod.DELETE,
                "/api/v1/org/departments/" + childId,
                null,
                session.token());
        assertThat(childDeleteAfterEmployeeRemoval.getStatusCode())
                .isEqualTo(HttpStatus.NO_CONTENT);

        ResponseEntity<JsonNode> parentDeleteAfterChildRemoval = exchange(
                HttpMethod.DELETE,
                "/api/v1/org/departments/" + parentId,
                null,
                session.token());
        assertThat(parentDeleteAfterChildRemoval.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        String reusedCode = createDepartment(session, "CHILD", "Child Reused", null);
        assertThat(reusedCode).isNotBlank();

        ResponseEntity<JsonNode> duplicate = exchange(
                HttpMethod.POST,
                "/api/v1/org/departments",
                Map.of("departmentCode", "CHILD", "departmentName", "Duplicate"),
                session.token());
        assertThat(duplicate.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(duplicate.getBody().get("code").asString()).isEqualTo("CODE_ALREADY_EXISTS");

        ResponseEntity<JsonNode> cycle = exchange(
                HttpMethod.PUT,
                "/api/v1/org/departments/" + reusedCode,
                Map.of(
                        "departmentCode", "CHILD",
                        "departmentName", "Child Reused",
                        "parentDepartmentId", reusedCode),
                session.token());
        assertThat(cycle.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(cycle.getBody().get("code").asString()).isEqualTo("VALIDATION_ERROR");

        ResponseEntity<JsonNode> invalidPin = exchange(
                HttpMethod.POST,
                "/api/v1/org/branches",
                Map.of(
                        "branchCode", "BAD",
                        "branchName", "Bad PIN",
                        "pinCode", "012345"),
                session.token());
        assertThat(invalidPin.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void platformAdministratorIsRejectedFromEmployeeApis() {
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

        ResponseEntity<JsonNode> list = exchange(
                HttpMethod.GET, "/api/v1/employees", null, login.getBody().accessToken());
        assertThat(list.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        ResponseEntity<JsonNode> me = exchange(
                HttpMethod.GET, "/api/v1/employees/me", null, login.getBody().accessToken());
        assertThat(me.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void tenantBoundaryHidesOrganizationDataAndEmployeeReferences() {
        Session tenantA = registerAndLogin("iso-a");
        Session tenantB = registerAndLogin("iso-b");
        String departmentA = createDepartment(tenantA, "SECRET", "Secret Department", null);
        String employeeA = createEmployeeFor(
                tenantA, "iso-a-" + tenantA.slug() + "@example.com", null, departmentA);

        ResponseEntity<JsonNode> hidden = exchange(
                HttpMethod.GET,
                "/api/v1/org/departments/" + departmentA,
                null,
                tenantB.token());
        assertThat(hidden.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);

        ResponseEntity<JsonNode> tenantBEmployees = exchange(
                HttpMethod.GET, "/api/v1/employees", null, tenantB.token());
        assertThat(tenantBEmployees.getStatusCode()).isEqualTo(HttpStatus.OK);
        // Tenant B sees only its own auto-provisioned administrator profile.
        assertThat(tenantBEmployees.getBody().get("totalElements").asInt()).isEqualTo(1);
        assertThat(tenantBEmployees.getBody().get("content").get(0).get("employeeId").asString())
                .isNotEqualTo(employeeA);

        ResponseEntity<JsonNode> crossTenantReference = exchange(
                HttpMethod.POST,
                "/api/v1/employees",
                employeeRequest(
                        "iso-b-" + tenantB.slug() + "@example.com",
                        null,
                        null,
                        LocalDate.now(),
                        departmentA,
                        null,
                        null,
                        null,
                        null),
                tenantB.token());
        assertThat(crossTenantReference.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(crossTenantReference.getBody().get("code").asString())
                .isEqualTo("VALIDATION_ERROR");
    }

    private Session registerAndLogin(String prefix) {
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
        ownerJdbcTemplate(POSTGRES).update(
                "UPDATE polar_tenant.tenant_users SET email_verified = TRUE "
                        + "WHERE tenant_id = ? AND lower(email) = lower(?)",
                registered.getBody().tenantId(), email);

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

    private String createDepartment(
            Session session, String code, String name, String parentId) {
        Map<String, Object> body = new HashMap<>();
        body.put("departmentCode", code);
        body.put("departmentName", name);
        if (parentId != null) {
            body.put("parentDepartmentId", parentId);
        }
        return createMaster(session, "/api/v1/org/departments", "departmentId", body);
    }

    private String createMaster(
            Session session, String path, String idField, Map<String, Object> body) {
        ResponseEntity<JsonNode> response = exchange(
                HttpMethod.POST, path, body, session.token());
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return response.getBody().get(idField).asString();
    }

    private String createEmployeeFor(Session session, String officialEmail, String managerId) {
        return createEmployeeFor(session, officialEmail, managerId, null);
    }

    private String createEmployeeFor(
            Session session, String officialEmail, String managerId, String departmentId) {
        // A new tenant already owns the administrator's employee profile, so the
        // session address resolves to that record instead of a duplicate create.
        if (officialEmail != null && officialEmail.equalsIgnoreCase(session.email())) {
            ResponseEntity<JsonNode> me = exchange(
                    HttpMethod.GET, "/api/v1/employees/me", null, session.token());
            assertThat(me.getStatusCode()).isEqualTo(HttpStatus.OK);
            return me.getBody().get("employeeId").asString();
        }
        ResponseEntity<JsonNode> created = exchange(
                HttpMethod.POST,
                "/api/v1/employees",
                employeeRequest(
                        officialEmail,
                        null,
                        LocalDate.now().minusYears(30),
                        LocalDate.now(),
                        departmentId,
                        null,
                        managerId,
                        null,
                        null),
                session.token());
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return created.getBody().get("employeeId").asString();
    }

    private Map<String, Object> employeeRequest(
            String officialEmail,
            String personalEmail,
            LocalDate dateOfBirth,
            LocalDate dateOfJoining,
            String departmentId,
            String designationId,
            String managerId,
            String workLocationId,
            String employmentTypeId) {
        return employeeRequest(
                officialEmail,
                personalEmail,
                dateOfBirth,
                dateOfJoining,
                departmentId,
                designationId,
                managerId,
                workLocationId,
                employmentTypeId,
                null);
    }

    private Map<String, Object> employeeRequest(
            String officialEmail,
            String personalEmail,
            LocalDate dateOfBirth,
            LocalDate dateOfJoining,
            String departmentId,
            String designationId,
            String managerId,
            String workLocationId,
            String employmentTypeId,
            String employeeCode) {
        Map<String, Object> body = new HashMap<>();
        if (employeeCode != null) {
            body.put("employeeCode", employeeCode);
        }
        body.put("firstName", "Test");
        body.put("lastName", "Employee");
        body.put("officialEmail", officialEmail);
        body.put("dateOfJoining", dateOfJoining.toString());
        if (personalEmail != null) {
            body.put("personalEmail", personalEmail);
        }
        if (dateOfBirth != null) {
            body.put("dateOfBirth", dateOfBirth.toString());
        }
        if (departmentId != null) {
            body.put("departmentId", departmentId);
        }
        if (designationId != null) {
            body.put("designationId", designationId);
        }
        if (managerId != null) {
            body.put("reportingManagerId", managerId);
        }
        if (workLocationId != null) {
            body.put("workLocationId", workLocationId);
        }
        if (employmentTypeId != null) {
            body.put("employmentTypeId", employmentTypeId);
        }
        body.put("contactNumber", "+91 90000 00000");
        return body;
    }

    private ResponseEntity<JsonNode> exchange(
            HttpMethod method, String path, Object body, String accessToken) {
        return restTemplate.exchange(
                path,
                method,
                new HttpEntity<>(body, jsonHeaders(accessToken)),
                JsonNode.class);
    }

    private HttpHeaders jsonHeaders(String accessToken) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        if (accessToken != null) {
            headers.setBearerAuth(accessToken);
        }
        return headers;
    }

    private record Session(
            String token,
            UUID tenantId,
            String email,
            String slug,
            String organizationName) {
    }
}
