package com.polar.hrms.observability;

import tools.jackson.databind.JsonNode;
import com.polar.hrms.audit.Phase9ITSupport;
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

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "app.scheduler.enabled=true",
                "management.endpoint.health.show-details=always"
        })
@Testcontainers
class ScheduledJobsHealthIT extends Phase9ITSupport {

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
    void healthTurnsUpOnceEveryJobHasRun() {
        Session admin = registerAndLogin("health-jobs");
        createEmployee(admin, "health-jobs-" + admin.slug() + "@example.com", "Hugo", "Health");

        ResponseEntity<JsonNode> before = health();
        assertThat(before.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(before.getBody().get("components").get("scheduledJobs")
                .get("status").asString()).isEqualTo("DOWN");

        // WF-SCHED-003: the health component is only UP when every known job
        // has a successful run.
        triggerJob(admin, "AUTO_ABSENT_MARKER");
        triggerJob(admin, "LEAVE_ACCRUAL");
        triggerJob(admin, "AUDIT_RETENTION");
        triggerJob(admin, "DATA_RETENTION");
        triggerJob(admin, "BREACH_DEADLINE_REMINDER");
        triggerJob(admin, "LEAVE_CARRY_FORWARD");
        triggerJob(admin, "OVERTIME_CALCULATION");
        triggerJob(admin, "MISSING_PUNCH_DETECTION");
        triggerJob(admin, "NOTIFICATION_RETRY");
        triggerJob(admin, "DOCUMENT_EXPIRY_ALERTS");
        triggerJob(admin, "LEAVE_ESCALATION_SCAN");
        triggerJob(admin, "REPORT_SCHEDULE_RUN");
        triggerJob(admin, "SUBSCRIPTION_TRIAL_REMINDER");

        ResponseEntity<JsonNode> after = health();
        assertThat(after.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(after.getBody().get("components").get("scheduledJobs")
                .get("status").asString()).isEqualTo("UP");
    }

    private ResponseEntity<JsonNode> health() {
        return restTemplate.exchange(
                "/actuator/health",
                HttpMethod.GET,
                null,
                JsonNode.class);
    }
}
