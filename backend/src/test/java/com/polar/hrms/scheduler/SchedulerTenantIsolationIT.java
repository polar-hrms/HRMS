package com.polar.hrms.scheduler;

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

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class SchedulerTenantIsolationIT extends Phase9ITSupport {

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
    void operationsReadModelReturnsEveryJobAndTheLatestRun() {
        Session admin = registerAndLogin("job-read-model");
        createEmployee(
                admin, "job-read-" + admin.slug() + "@example.com", "Op", "Runner");

        JsonNode completed = triggerJob(admin, "AUTO_ABSENT_MARKER");
        assertThat(completed.get("status").asString()).isEqualTo("COMPLETED");

        ResponseEntity<JsonNode> response = exchange(
                HttpMethod.GET, "/api/v1/scheduler/jobs", null, admin.token());
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode jobs = response.getBody();
        assertThat(jobs.size()).isEqualTo(15);

        JsonNode autoAbsent = null;
        JsonNode accrual = null;
        JsonNode retention = null;
        JsonNode breachReminder = null;
        for (JsonNode job : jobs) {
            if ("AUTO_ABSENT_MARKER".equals(job.get("jobName").asString())) {
                autoAbsent = job;
            } else if ("LEAVE_ACCRUAL".equals(job.get("jobName").asString())) {
                accrual = job;
            } else if ("AUDIT_RETENTION".equals(job.get("jobName").asString())) {
                retention = job;
            } else if ("BREACH_DEADLINE_REMINDER".equals(job.get("jobName").asString())) {
                breachReminder = job;
            }
        }
        assertThat(autoAbsent).isNotNull();
        assertThat(accrual).isNotNull();
        assertThat(retention).isNotNull();
        assertThat(breachReminder).isNotNull();
        assertThat(autoAbsent.get("lastRun").get("status").asString()).isEqualTo("COMPLETED");
        assertThat(autoAbsent.get("lastRun").get("processedCount").asInt()).isGreaterThan(0);
        assertThat(accrual.get("lastRun").isNull()).isTrue();
        assertThat(retention.get("lastRun").isNull()).isTrue();
    }

    @Test
    void manualTriggerRunsOnlyForTheCallersTenant() {
        Session first = registerAndLogin("job-isolation-a");
        Session second = registerAndLogin("job-isolation-b");
        String firstEmployee = createEmployee(
                first, "job-iso-a-" + first.slug() + "@example.com", "Ann", "Iso");
        String secondEmployee = createEmployee(
                second, "job-iso-b-" + second.slug() + "@example.com", "Bob", "Iso");

        JsonNode result = triggerJob(first, "AUTO_ABSENT_MARKER");
        assertThat(result.get("tenantId").asString()).isEqualTo(first.tenantId().toString());
        assertThat(result.get("status").asString()).isEqualTo("COMPLETED");

        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        long firstAbsent = absentCount(owner, first.tenantId(), firstEmployee);
        long secondAbsent = absentCount(owner, second.tenantId(), secondEmployee);
        assertThat(firstAbsent).isGreaterThan(0);
        assertThat(secondAbsent).isZero();

        long firstRuns = jobRunCount(owner, first.tenantId());
        long secondRuns = jobRunCount(owner, second.tenantId());
        assertThat(firstRuns).isEqualTo(1);
        assertThat(secondRuns).isZero();
    }

    @Test
    void manualTriggerCommitsTheRunningRowWithItsAuditEvent() {
        Session admin = registerAndLogin("job-run-row");
        createEmployee(
                admin, "job-run-row-" + admin.slug() + "@example.com", "Row", "Writer");

        triggerJob(admin, "AUTO_ABSENT_MARKER");

        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        var runs = owner.queryForList("""
                SELECT job_run_id, status, finished_at
                FROM polar_sys.sys_job_runs
                WHERE tenant_id = ?::uuid
                """, admin.tenantId());
        // The trigger creates the row before dispatch and the runner completes
        // that same row; a second row would mean the id was not reused.
        assertThat(runs).hasSize(1);
        assertThat(runs.get(0).get("status")).isEqualTo("COMPLETED");
        assertThat(runs.get(0).get("finished_at")).isNotNull();
        String jobRunId = runs.get(0).get("job_run_id").toString();

        JsonNode event = findEvent(
                auditEvents(admin, "action=SCHEDULER_JOB_TRIGGERED&size=10"),
                "SCHEDULER_JOB_TRIGGERED",
                jobRunId);
        assertThat(event).isNotNull();
    }

    @Test
    void manualTriggerRejectsAJobThatIsAlreadyRunning() {
        Session admin = registerAndLogin("job-running-guard");
        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        owner.update("""
                INSERT INTO polar_sys.sys_job_runs
                    (tenant_id, job_name, status, created_by)
                VALUES (?::uuid, 'AUTO_ABSENT_MARKER', 'RUNNING',
                        '00000000-0000-0000-0000-000000000000')
                """, admin.tenantId());

        ResponseEntity<JsonNode> conflict = exchange(
                HttpMethod.POST,
                "/api/v1/scheduler/jobs/AUTO_ABSENT_MARKER/run",
                null,
                admin.token());
        assertThat(conflict.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(conflict.getBody().get("code").asString())
                .isEqualTo("JOB_ALREADY_RUNNING");
        // No second RUNNING row and no new audit event were created.
        JobRunCounts counts = owner.queryForObject("""
                SELECT count(*) FILTER (WHERE status = 'RUNNING') AS running,
                       count(*) AS total
                FROM polar_sys.sys_job_runs WHERE tenant_id = ?::uuid
                """, (rs, rowNum) -> new JobRunCounts(rs.getLong("running"), rs.getLong("total")),
                admin.tenantId());
        assertThat(counts.running()).isEqualTo(1);
        assertThat(counts.total()).isEqualTo(1);
        ResponseEntity<JsonNode> events = exchange(HttpMethod.GET,
                "/api/v1/audit/events?action=SCHEDULER_JOB_TRIGGERED&size=10",
                null, admin.token());
        assertThat(events.getBody().get("totalElements").asInt()).isZero();

        // Another tenant is not blocked by this tenant's RUNNING row.
        Session other = registerAndLogin("job-running-guard-b");
        createEmployee(other, "job-run-b-" + other.slug() + "@example.com", "Bo", "Runner");
        ResponseEntity<JsonNode> otherRun = exchange(HttpMethod.POST,
                "/api/v1/scheduler/jobs/AUTO_ABSENT_MARKER/run", null, other.token());
        assertThat(otherRun.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(otherRun.getBody().get("status").asString()).isEqualTo("COMPLETED");
    }

    @Test
    void destructiveRetentionJobRequiresDedicatedPermission() {
        Session admin = registerAndLogin("job-retention-admin");
        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        String roleCode = "OPS_RUNNER_" + admin.slug().toUpperCase();
        UUID roleId = UUID.randomUUID();
        owner.update("""
                INSERT INTO polar_iam.iam_roles
                    (role_id, tenant_id, code, name, created_by, updated_by)
                VALUES (?, NULL, ?, 'Ops Runner', ?, ?)
                """, roleId, roleCode, SYSTEM_ACTOR, SYSTEM_ACTOR);
        owner.update("""
                INSERT INTO polar_iam.iam_role_permissions
                    (role_permission_id, role_id, permission_id, created_by, updated_by)
                SELECT gen_random_uuid(), ?, permission_id, ?, ?
                FROM polar_iam.iam_permissions
                WHERE code = 'SCHEDULER_JOB_RUN'
                """, roleId, SYSTEM_ACTOR, SYSTEM_ACTOR);
        Session ops = createTenantUserWithRole(
                POSTGRES,
                admin,
                "ops-runner-" + admin.slug() + "@example.com",
                roleCode,
                "Oli",
                "Ops");

        ResponseEntity<JsonNode> denied = exchange(
                HttpMethod.POST,
                "/api/v1/scheduler/jobs/AUDIT_RETENTION/run",
                null,
                ops.token());
        assertThat(denied.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(denied.getBody().get("code").asString()).isEqualTo("FORBIDDEN");

        Long retentionRuns = owner.queryForObject("""
                SELECT count(*) FROM polar_sys.sys_job_runs
                WHERE tenant_id = ?::uuid AND job_name = 'AUDIT_RETENTION'
                """, Long.class, admin.tenantId());
        assertThat(retentionRuns).isZero();

        // Non-destructive jobs are unaffected for the same operator.
        ResponseEntity<JsonNode> absentRun = exchange(
                HttpMethod.POST,
                "/api/v1/scheduler/jobs/AUTO_ABSENT_MARKER/run",
                null,
                ops.token());
        assertThat(absentRun.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(absentRun.getBody().get("status").asString()).isEqualTo("COMPLETED");

        // TENANT_ADMIN receives AUDIT_RETENTION_RUN from V98 and can run it.
        ResponseEntity<JsonNode> adminRun = exchange(
                HttpMethod.POST,
                "/api/v1/scheduler/jobs/AUDIT_RETENTION/run",
                null,
                admin.token());
        assertThat(adminRun.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(adminRun.getBody().get("status").asString()).isEqualTo("COMPLETED");
    }

    private record JobRunCounts(long running, long total) {
    }

    private long absentCount(JdbcTemplate owner, Object tenantId, String employeeId) {
        return owner.queryForObject("""
                SELECT count(*) FROM polar_att.att_records
                WHERE tenant_id = ?::uuid AND employee_id = ?::uuid
                  AND attendance_status = 'ABSENT' AND is_active = TRUE
                """, Long.class, tenantId, employeeId);
    }

    private long jobRunCount(JdbcTemplate owner, Object tenantId) {
        return owner.queryForObject(
                "SELECT count(*) FROM polar_sys.sys_job_runs WHERE tenant_id = ?::uuid",
                Long.class, tenantId);
    }
}
