package com.polar.hrms.emp;

import com.polar.hrms.lev.LeaveITSupport;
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
import tools.jackson.databind.JsonNode;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * GAP-M4-04: onboarding template, task creation on employee create,
 * completion audit and cross-tenant denial.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class OnboardingChecklistIT extends LeaveITSupport {

    @Container
    protected static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:17"));

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        databaseProperties(registry, POSTGRES);
    }

    @Test
    void configuresTemplateInstantiatesTasksTracksCompletionAndIsolatesTenants() {
        JdbcTemplate jdbcTemplate = ownerJdbcTemplate(POSTGRES);
        Session admin = registerAndLogin("onboarding");
        ResponseEntity<JsonNode> item = exchange(HttpMethod.POST,
                "/api/v1/org/onboarding-template/items",
                Map.of("title", "Submit ID proof", "category", "DOCUMENT",
                        "description", "Upload a government ID", "ownerName", "HR",
                        "dueDaysOffset", 2, "sortOrder", 1),
                admin.token());
        assertThat(item.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String itemId = item.getBody().get("itemId").asString();

        ResponseEntity<JsonNode> updatedItem = exchange(HttpMethod.PUT,
                "/api/v1/org/onboarding-template/items/" + itemId,
                Map.of("title", "Submit ID proof", "category", "DOCUMENT",
                        "ownerName", "HR", "dueDaysOffset", 3, "sortOrder", 1),
                admin.token());
        assertThat(updatedItem.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(updatedItem.getBody().get("dueDaysOffset").asInt()).isEqualTo(3);

        ResponseEntity<JsonNode> template = exchange(HttpMethod.GET,
                "/api/v1/org/onboarding-template", null, admin.token());
        assertThat(template.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(template.getBody().size()).isEqualTo(1);

        String email = "onboard-" + admin.slug() + "@example.com";
        String employeeId = createEmployee(admin, email, "New", "Joiner");
        ResponseEntity<JsonNode> checklist = exchange(HttpMethod.GET,
                "/api/v1/employees/" + employeeId + "/onboarding", null, admin.token());
        assertThat(checklist.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(checklist.getBody().get("total").asInt()).isEqualTo(1);
        assertThat(checklist.getBody().get("pending").asInt()).isEqualTo(1);
        JsonNode task = checklist.getBody().get("tasks").get(0);
        String taskId = task.get("taskId").asString();
        assertThat(task.get("title").asString()).isEqualTo("Submit ID proof");
        assertThat(task.get("dueDate").asString())
                .isEqualTo(LocalDate.now().minusDays(30).plusDays(3).toString());

        ResponseEntity<JsonNode> completed = exchange(HttpMethod.PUT,
                "/api/v1/employees/" + employeeId + "/onboarding/tasks/" + taskId,
                Map.of("status", "COMPLETED", "remarks", "Verified"),
                admin.token());
        assertThat(completed.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(completed.getBody().get("status").asString()).isEqualTo("COMPLETED");
        assertThat(completed.getBody().get("completedBy").asString()).isNotBlank();

        JsonNode after = exchange(HttpMethod.GET,
                "/api/v1/employees/" + employeeId + "/onboarding", null, admin.token()).getBody();
        assertThat(after.get("completed").asInt()).isEqualTo(1);
        assertThat(after.get("pending").asInt()).isZero();

        // A task owner can complete their own task.
        String employeeEmail = "onboard-emp-" + admin.slug() + "@example.com";
        Session employee = createTenantUserWithRole(
                POSTGRES, admin, employeeEmail, "EMPLOYEE", "Owner", "Task");
        String employeeSelfId = findEmployeeId(admin, employeeEmail);
        UUID ownerUserId = jdbcTemplate.queryForObject("""
                SELECT tenant_user_id FROM polar_tenant.tenant_users
                WHERE tenant_id = ? AND email = ?
                """, UUID.class, admin.tenantId(), employeeEmail);
        ResponseEntity<JsonNode> ownTask = exchange(HttpMethod.POST,
                "/api/v1/employees/" + employeeSelfId + "/onboarding/tasks",
                Map.of("title", "Sign policy", "category", "HR",
                        "ownerUserId", ownerUserId.toString()),
                admin.token());
        assertThat(ownTask.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String ownTaskId = ownTask.getBody().get("taskId").asString();
        ResponseEntity<JsonNode> ownDone = exchange(HttpMethod.PUT,
                "/api/v1/employees/" + employeeSelfId + "/onboarding/tasks/" + ownTaskId,
                Map.of("status", "COMPLETED"), employee.token());
        assertThat(ownDone.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(ownDone.getBody().get("status").asString()).isEqualTo("COMPLETED");

        // Audit rows and notification are recorded.
        Integer createdAudit = jdbcTemplate.queryForObject("""
                SELECT count(*) FROM polar_audit.audit_events
                WHERE tenant_id = ? AND action = 'ONBOARDING_TASK_CREATED' AND entity_id = ?
                """, Integer.class, admin.tenantId(), UUID.fromString(ownTaskId));
        Boolean completedAudit = jdbcTemplate.queryForObject("""
                SELECT count(*) > 0 FROM polar_audit.audit_events
                WHERE tenant_id = ? AND action = 'ONBOARDING_TASK_COMPLETED' AND entity_id = ?
                """, Boolean.class, admin.tenantId(), UUID.fromString(taskId));
        Boolean notified = jdbcTemplate.queryForObject("""
                SELECT count(*) > 0 FROM polar_notif.notif_notifications
                WHERE tenant_id = ? AND template_code = 'ONBOARDING_TASK_COMPLETED'
                  AND entity_id = ?
                """, Boolean.class, admin.tenantId(), UUID.fromString(taskId));
        assertThat(createdAudit).isEqualTo(1);
        assertThat(completedAudit).isTrue();
        assertThat(notified).isTrue();

        // Templates and tasks are tenant-scoped and management needs permission.
        Session other = registerAndLogin("onboarding-other");
        assertThat(exchange(HttpMethod.GET, "/api/v1/org/onboarding-template",
                null, other.token()).getBody().size()).isZero();
        assertThat(exchange(HttpMethod.PUT,
                "/api/v1/org/onboarding-template/items/" + itemId,
                Map.of("title", "Hijack", "category", "HR"), other.token()).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(exchange(HttpMethod.GET,
                "/api/v1/employees/" + employeeId + "/onboarding", null, other.token())
                .getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(exchange(HttpMethod.POST, "/api/v1/org/onboarding-template/items",
                Map.of("title", "Nope", "category", "HR"), employee.token()).getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(exchange(HttpMethod.GET,
                "/api/v1/employees/" + employeeSelfId + "/onboarding", null, employee.token())
                .getStatusCode()).isEqualTo(HttpStatus.OK);
    }
}
