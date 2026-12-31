package com.polar.hrms.dashboard;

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
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Phase G performance IT: the admin and manager dashboards execute a fixed
 * number of statements at 10,000 employees, so no section degenerates into a
 * per-employee (N+1) query.
 *
 * <p>Rows are inserted directly because creating 10,000 employees through the
 * API would measure HTTP and auditing throughput, not query shape. The
 * dashboard request itself is the only thing inside the Hibernate statistics
 * window.</p>
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class DashboardQueryCountAtScaleIT extends Phase9ITSupport {

    private static final int TEN_THOUSAND = 10_000;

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
    void adminDashboardQueryCountIsConstantAtTenThousandEmployees() {
        Session admin = registerAndLogin("scale-admin");
        createEmployee(
                admin,
                "scale-admin-first-" + admin.slug() + "@example.com",
                "Ada",
                "Admin");

        long withOneEmployee = dashboardQueryCount(admin, "admin");
        bulkInsertEmployees(admin, 0, TEN_THOUSAND, null);
        long withTenThousand = dashboardQueryCount(admin, "admin");
        System.out.printf("admin dashboard statements: 1 employee=%d, 10,000 employees=%d%n",
                withOneEmployee, withTenThousand);

        assertThat(withTenThousand).isEqualTo(withOneEmployee);
        // Phase 10-D's constant sections keep the absolute total bounded; a
        // regression to per-employee work would blow past this immediately.
        // WF-DASH-004 adds four constant work-queue counts. Task 2 adds two
        // constant queries per tenant request for subscription enforcement
        // (the live subscription row and its plan); neither scales with the roster.
        assertThat(withTenThousand).isLessThan(26);
    }

    @Test
    void managerDashboardQueryCountIsConstantForATenThousandPersonTeam() {
        Session admin = registerAndLogin("scale-manager");
        Session manager = createTenantUserWithRole(
                POSTGRES,
                admin,
                "scale-manager-" + admin.slug() + "@example.com",
                "MANAGER",
                "Mona",
                "Manager");
        String managerId = findEmployeeId(admin, manager.email());
        createEmployeeReportingTo(
                admin,
                managerId,
                "scale-manager-first-" + admin.slug() + "@example.com",
                "Rae",
                "Report");

        long withOneReport = dashboardQueryCount(manager, "manager");
        bulkInsertEmployees(admin, 0, TEN_THOUSAND, managerId);
        long withTenThousandReports = dashboardQueryCount(manager, "manager");
        System.out.printf("manager dashboard statements: 1 report=%d, 10,000 reports=%d%n",
                withOneReport, withTenThousandReports);

        assertThat(withTenThousandReports).isEqualTo(withOneReport);
        assertThat(withTenThousandReports).isLessThan(15);
    }

    private void bulkInsertEmployees(
            Session admin, int startIndex, int count, String reportingManagerId) {
        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        List<Object[]> rows = new ArrayList<>(count);
        for (int index = startIndex; index < startIndex + count; index++) {
            rows.add(new Object[]{
                    UUID.randomUUID().toString(),
                    admin.tenantId().toString(),
                    "SCALE-" + String.format("%05d", index),
                    "Scale",
                    "Employee" + index,
                    "scale-" + index + "-" + admin.slug() + "@example.com",
                    LocalDate.now().minusYears(1),
                    reportingManagerId,
                    SYSTEM_ACTOR.toString(),
                    SYSTEM_ACTOR.toString()
            });
        }
        owner.batchUpdate("""
                INSERT INTO polar_emp.emp_employees
                    (employee_id, tenant_id, employee_code, first_name, last_name,
                     official_email, date_of_joining, reporting_manager_id,
                     created_by, updated_by)
                VALUES
                    (?::uuid, ?::uuid, ?, ?, ?, ?, ?, ?::uuid, ?::uuid, ?::uuid)
                """,
                rows);
    }
}
