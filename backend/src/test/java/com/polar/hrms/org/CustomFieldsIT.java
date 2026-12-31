package com.polar.hrms.org;

import com.polar.hrms.lev.LeaveITSupport;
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
import tools.jackson.databind.JsonNode;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * GAP-M3-03: custom field definitions, validation, values, deactivation and
 * headcount report columns.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class CustomFieldsIT extends LeaveITSupport {

    @Container
    protected static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:17"));

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        databaseProperties(registry, POSTGRES);
    }

    @Test
    void managesDefinitionsAndValidatesEmployeeCustomValues() {
        Session admin = registerAndLogin("custom-fields");

        ResponseEntity<JsonNode> text = exchange(HttpMethod.POST,
                "/api/v1/org/custom-fields",
                Map.of("fieldKey", "pf_number", "label", "PF number",
                        "fieldType", "TEXT", "required", true, "sortOrder", 1),
                admin.token());
        assertThat(text.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(text.getBody().get("fieldKey").asString()).isEqualTo("PF_NUMBER");
        String textId = text.getBody().get("customFieldId").asString();

        ResponseEntity<JsonNode> select = exchange(HttpMethod.POST,
                "/api/v1/org/custom-fields",
                Map.of("fieldKey", "SHIRT_SIZE", "label", "Shirt size",
                        "fieldType", "SELECT", "options", List.of("S", "M", "L"),
                        "required", false, "sortOrder", 2),
                admin.token());
        assertThat(select.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(select.getBody().get("options").size()).isEqualTo(3);

        ResponseEntity<JsonNode> duplicate = exchange(HttpMethod.POST,
                "/api/v1/org/custom-fields",
                Map.of("fieldKey", "PF_NUMBER", "label", "Duplicate",
                        "fieldType", "TEXT"),
                admin.token());
        assertThat(duplicate.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);

        ResponseEntity<JsonNode> list = exchange(HttpMethod.GET,
                "/api/v1/org/custom-fields", null, admin.token());
        assertThat(list.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(list.getBody().size()).isEqualTo(2);

        String email = "custom-" + admin.slug() + "@example.com";
        Map<String, Object> missingRequired = employeeBody(email);
        ResponseEntity<JsonNode> invalidRequired = exchange(HttpMethod.POST,
                "/api/v1/employees", missingRequired, admin.token());
        assertThat(invalidRequired.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(invalidRequired.getBody().get("code").asString())
                .isEqualTo("CUSTOM_FIELD_REQUIRED");

        Map<String, Object> badSelect = employeeBody(email);
        badSelect.put("customFields", Map.of("PF_NUMBER", "PF-100", "SHIRT_SIZE", "XL"));
        ResponseEntity<JsonNode> invalidSelect = exchange(HttpMethod.POST,
                "/api/v1/employees", badSelect, admin.token());
        assertThat(invalidSelect.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(invalidSelect.getBody().get("code").asString())
                .isEqualTo("CUSTOM_FIELD_INVALID");

        Map<String, Object> valid = employeeBody(email);
        valid.put("customFields", Map.of("PF_NUMBER", "PF-100", "SHIRT_SIZE", "M"));
        ResponseEntity<JsonNode> created = exchange(HttpMethod.POST,
                "/api/v1/employees", valid, admin.token());
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String employeeId = created.getBody().get("employeeId").asString();
        assertThat(created.getBody().get("customFields").get("PF_NUMBER").asString())
                .isEqualTo("PF-100");
        assertThat(created.getBody().get("customFields").get("SHIRT_SIZE").asString())
                .isEqualTo("M");

        ResponseEntity<JsonNode> detail = exchange(HttpMethod.GET,
                "/api/v1/employees/" + employeeId, null, admin.token());
        assertThat(detail.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(detail.getBody().get("customFields").get("PF_NUMBER").asString())
                .isEqualTo("PF-100");

        Map<String, Object> update = employeeBody(email);
        update.put("customFields", Map.of("PF_NUMBER", "PF-200"));
        ResponseEntity<JsonNode> updated = exchange(HttpMethod.PUT,
                "/api/v1/employees/" + employeeId, update, admin.token());
        assertThat(updated.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(updated.getBody().get("customFields").get("PF_NUMBER").asString())
                .isEqualTo("PF-200");
        assertThat(updated.getBody().get("customFields").has("SHIRT_SIZE")).isFalse();

        ResponseEntity<JsonNode> report = exchange(HttpMethod.GET,
                "/api/v1/reports/HEADCOUNT", null, admin.token());
        assertThat(report.getStatusCode()).isEqualTo(HttpStatus.OK);
        List<String> columnKeys = report.getBody().get("columns").valueStream()
                .map(column -> column.get("key").asString()).toList();
        assertThat(columnKeys).contains("cf_PF_NUMBER", "cf_SHIRT_SIZE");
        JsonNode matchingRow = null;
        for (JsonNode candidate : report.getBody().get("content")) {
            if (employeeId.equals(candidate.get("employeeId").asString())) {
                matchingRow = candidate;
            }
        }
        assertThat(matchingRow).isNotNull();
        assertThat(matchingRow.get("cf_PF_NUMBER").asString()).isEqualTo("PF-200");

        ResponseEntity<JsonNode> renamed = exchange(HttpMethod.PUT,
                "/api/v1/org/custom-fields/" + textId,
                Map.of("fieldKey", "PF_NUMBER", "label", "Provident fund number",
                        "fieldType", "TEXT", "required", true, "sortOrder", 1,
                        "active", true),
                admin.token());
        assertThat(renamed.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(renamed.getBody().get("label").asString())
                .isEqualTo("Provident fund number");

        ResponseEntity<JsonNode> deactivated = exchange(HttpMethod.DELETE,
                "/api/v1/org/custom-fields/" + textId, null, admin.token());
        assertThat(deactivated.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        ResponseEntity<JsonNode> afterDeactivate = exchange(HttpMethod.GET,
                "/api/v1/employees/" + employeeId, null, admin.token());
        assertThat(afterDeactivate.getBody().get("customFields").get("PF_NUMBER").asString())
                .isEqualTo("PF-200");
        ResponseEntity<JsonNode> reportAfter = exchange(HttpMethod.GET,
                "/api/v1/reports/HEADCOUNT", null, admin.token());
        List<String> keysAfter = reportAfter.getBody().get("columns").valueStream()
                .map(column -> column.get("key").asString()).toList();
        assertThat(keysAfter).doesNotContain("cf_PF_NUMBER").contains("cf_SHIRT_SIZE");
    }

    @Test
    void isolatesTenantsAndRequiresManagePermissions() {
        Session admin = registerAndLogin("cf-perm");
        ResponseEntity<JsonNode> field = exchange(HttpMethod.POST,
                "/api/v1/org/custom-fields",
                Map.of("fieldKey", "PF_NUMBER", "label", "PF number",
                        "fieldType", "TEXT", "required", false),
                admin.token());
        assertThat(field.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String fieldId = field.getBody().get("customFieldId").asString();
        String email = "cf-perm-" + admin.slug() + "@example.com";
        Map<String, Object> body = employeeBody(email);
        body.put("customFields", Map.of("PF_NUMBER", "PF-1"));
        ResponseEntity<JsonNode> created = exchange(HttpMethod.POST,
                "/api/v1/employees", body, admin.token());
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String employeeId = created.getBody().get("employeeId").asString();

        // Another tenant sees no definitions and cannot change or use tenant A's field.
        Session other = registerAndLogin("cf-other");
        ResponseEntity<JsonNode> otherList = exchange(HttpMethod.GET,
                "/api/v1/org/custom-fields", null, other.token());
        assertThat(otherList.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(otherList.getBody().size()).isZero();
        ResponseEntity<JsonNode> crossUpdate = exchange(HttpMethod.PUT,
                "/api/v1/org/custom-fields/" + fieldId,
                Map.of("fieldKey", "PF_NUMBER", "label", "Hijack", "fieldType", "TEXT"),
                other.token());
        assertThat(crossUpdate.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        ResponseEntity<JsonNode> crossDelete = exchange(HttpMethod.DELETE,
                "/api/v1/org/custom-fields/" + fieldId, null, other.token());
        assertThat(crossDelete.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        Map<String, Object> otherBody = employeeBody("cf-other-" + other.slug() + "@example.com");
        otherBody.put("customFields", Map.of("PF_NUMBER", "PF-2"));
        ResponseEntity<JsonNode> unknownField = exchange(HttpMethod.POST,
                "/api/v1/employees", otherBody, other.token());
        assertThat(unknownField.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(unknownField.getBody().get("code").asString())
                .isEqualTo("CUSTOM_FIELD_UNKNOWN");
        ResponseEntity<JsonNode> crossEmployee = exchange(HttpMethod.GET,
                "/api/v1/employees/" + employeeId, null, other.token());
        assertThat(crossEmployee.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);

        // A regular employee can read definitions but cannot manage them.
        String employeeEmail = "cf-emp-" + admin.slug() + "@example.com";
        Session employee = createTenantUserWithRole(
                POSTGRES, admin, employeeEmail, "EMPLOYEE", "Cara", "Employee");
        ResponseEntity<JsonNode> employeeList = exchange(HttpMethod.GET,
                "/api/v1/org/custom-fields", null, employee.token());
        assertThat(employeeList.getStatusCode()).isEqualTo(HttpStatus.OK);
        ResponseEntity<JsonNode> employeeCreate = exchange(HttpMethod.POST,
                "/api/v1/org/custom-fields",
                Map.of("fieldKey", "OTHER", "label", "Other", "fieldType", "TEXT"),
                employee.token());
        assertThat(employeeCreate.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        ResponseEntity<JsonNode> employeeUpdate = exchange(HttpMethod.PUT,
                "/api/v1/org/custom-fields/" + fieldId,
                Map.of("fieldKey", "PF_NUMBER", "label", "Self edit", "fieldType", "TEXT"),
                employee.token());
        assertThat(employeeUpdate.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        ResponseEntity<JsonNode> employeeDelete = exchange(HttpMethod.DELETE,
                "/api/v1/org/custom-fields/" + fieldId, null, employee.token());
        assertThat(employeeDelete.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        // Another tenant cannot update the employee or its custom values.
        Map<String, Object> crossEmployeeUpdate = employeeBody("cross-update-" + other.slug() + "@example.com");
        crossEmployeeUpdate.put("customFields", Map.of("PF_NUMBER", "HIJACK"));
        ResponseEntity<JsonNode> crossEmployeeWrite = exchange(HttpMethod.PUT,
                "/api/v1/employees/" + employeeId, crossEmployeeUpdate, other.token());
        assertThat(crossEmployeeWrite.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    private Map<String, Object> employeeBody(String email) {
        Map<String, Object> body = new HashMap<>();
        body.put("firstName", "Field");
        body.put("lastName", "Tester");
        body.put("officialEmail", email);
        body.put("dateOfJoining", LocalDate.now().toString());
        body.put("contactNumber", "+91 90000 00000");
        return body;
    }
}
