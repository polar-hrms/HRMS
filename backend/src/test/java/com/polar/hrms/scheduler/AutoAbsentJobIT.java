package com.polar.hrms.scheduler;

import tools.jackson.databind.JsonNode;
import com.polar.hrms.audit.Phase9ITSupport;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class AutoAbsentJobIT extends Phase9ITSupport {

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
    void marksOverdueUnmarkedWorkingDaysAndIsIdempotent() {
        Session admin = registerAndLogin("job-absent");
        String employeeId = createEmployee(
                admin, "job-absent-" + admin.slug() + "@example.com", "Abe", "Absent");

        JsonNode first = triggerJob(admin, "AUTO_ABSENT_MARKER");
        assertThat(first.get("status").asString()).isEqualTo("COMPLETED");
        assertThat(first.get("processedCount").asInt()).isGreaterThan(0);

        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        long absentRecords = owner.queryForObject("""
                SELECT count(*) FROM polar_att.att_records
                WHERE tenant_id = ?::uuid AND employee_id = ?::uuid
                  AND attendance_status = 'ABSENT' AND is_active = TRUE
                """, Long.class, admin.tenantId(), employeeId);
        assertThat(absentRecords).isGreaterThan(0);

        long todayRecords = owner.queryForObject("""
                SELECT count(*) FROM polar_att.att_records
                WHERE tenant_id = ?::uuid AND employee_id = ?::uuid
                  AND attendance_date = ?::date
                """, Long.class, admin.tenantId(), employeeId, LocalDate.now());
        assertThat(todayRecords).isZero();

        JsonNode second = triggerJob(admin, "AUTO_ABSENT_MARKER");
        assertThat(second.get("status").asString()).isEqualTo("COMPLETED");
        assertThat(second.get("processedCount").asInt()).isZero();

        long jobRuns = owner.queryForObject("""
                SELECT count(*) FROM polar_sys.sys_job_runs
                WHERE tenant_id = ?::uuid AND job_name = 'AUTO_ABSENT_MARKER'
                  AND status = 'COMPLETED'
                """, Long.class, admin.tenantId());
        assertThat(jobRuns).isEqualTo(2);
        assertThat(auditCount(admin, "PERIOD_ABSENT_JOB_RUN")).isEqualTo(2);
    }

    @Test
    void failedTenantJobIsRecordedWithoutAffectingTheNextTenant() {
        Session first = registerAndLogin("job-absent-fail-a");
        Session second = registerAndLogin("job-absent-fail-b");
        String employee = createEmployee(
                first, "job-fail-a-" + first.slug() + "@example.com", "Fay", "Fail");
        createEmployee(second, "job-fail-b-" + second.slug() + "@example.com", "Bea", "Ok");

        // Remove the policy for the first tenant only. Its job must fail while
        // the second tenant's manual trigger still succeeds.
        ownerJdbcTemplate(POSTGRES).update(
                "DELETE FROM polar_att.att_policies WHERE tenant_id = ?::uuid",
                UUID.fromString(first.tenantId().toString()));

        JsonNode failed = triggerJob(first, "AUTO_ABSENT_MARKER");
        assertThat(failed.get("status").asString()).isEqualTo("FAILED");
        assertThat(failed.get("errorMessage").asString()).isNotBlank();

        JsonNode ok = triggerJob(second, "AUTO_ABSENT_MARKER");
        assertThat(ok.get("status").asString()).isEqualTo("COMPLETED");

        assertThat(employee).isNotBlank();
    }
}
