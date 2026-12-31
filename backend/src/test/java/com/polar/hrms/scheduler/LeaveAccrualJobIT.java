package com.polar.hrms.scheduler;

import tools.jackson.databind.JsonNode;
import com.polar.hrms.audit.Phase9ITSupport;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class LeaveAccrualJobIT extends Phase9ITSupport {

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
    void postsOneAccrualPerPeriodAndIsIdempotent() {
        Session admin = registerAndLogin("job-accrual");
        String employeeId = createEmployee(
                admin, "job-accrual-" + admin.slug() + "@example.com", "Ada", "Accrue");
        JsonNode type = createLeaveType(admin, "ANN", "Annual Leave", true);
        String leaveTypeId = type.get("leaveTypeId").asString();

        Map<String, Object> policy = new HashMap<>();
        policy.put("leaveTypeId", leaveTypeId);
        policy.put("annualEntitlementDays", new BigDecimal("12.00"));
        policy.put("accrualFrequency", "MONTHLY");
        policy.put("carryForwardEnabled", false);
        policy.put("halfDayAllowed", true);
        policy.put("allowsNegativeBalance", false);
        policy.put("requiresManagerApproval", true);
        policy.put("requiresHrFinalApproval", false);
        policy.put("effectiveFrom", LocalDate.now().minusYears(1).toString());
        policy.put("active", true);
        assertThat(exchange(HttpMethod.POST, "/api/v1/leave/policies", policy, admin.token())
                .getStatusCode()).isEqualTo(HttpStatus.CREATED);

        JsonNode first = triggerJob(admin, "LEAVE_ACCRUAL");
        assertThat(first.get("status").asString()).isEqualTo("COMPLETED");
        // Two active employees accrue: the created employee and the
        // auto-provisioned administrator profile.
        assertThat(first.get("processedCount").asInt()).isEqualTo(2);

        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        BigDecimal accrued = owner.queryForObject("""
                SELECT accrued_days FROM polar_lev.lev_leave_balances
                WHERE tenant_id = ?::uuid AND employee_id = ?::uuid
                  AND leave_type_id = ?::uuid AND is_active = TRUE
                """, BigDecimal.class,
                admin.tenantId(), employeeId, leaveTypeId);
        assertThat(accrued).isEqualByComparingTo("1.00");

        JsonNode second = triggerJob(admin, "LEAVE_ACCRUAL");
        assertThat(second.get("status").asString()).isEqualTo("COMPLETED");
        assertThat(second.get("processedCount").asInt()).isZero();

        BigDecimal unchanged = owner.queryForObject("""
                SELECT accrued_days FROM polar_lev.lev_leave_balances
                WHERE tenant_id = ?::uuid AND employee_id = ?::uuid
                  AND leave_type_id = ?::uuid AND is_active = TRUE
                """, BigDecimal.class,
                admin.tenantId(), employeeId, leaveTypeId);
        assertThat(unchanged).isEqualByComparingTo("1.00");
        assertThat(auditCount(admin, "LEAVE_ACCRUAL_JOB_RUN")).isEqualTo(2);
    }
}
