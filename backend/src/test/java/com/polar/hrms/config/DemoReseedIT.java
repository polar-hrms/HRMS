package com.polar.hrms.config;

import com.polar.hrms.support.AbstractPostgresIT;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import com.polar.hrms.tenant.entity.Tenant;
import com.polar.hrms.tenant.repository.TenantRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class DemoReseedIT extends AbstractPostgresIT {

    @Container
    protected static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:17"));

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        AbstractPostgresIT.databaseProperties(registry, POSTGRES);
        registry.add("app.demo.seed-enabled", () -> "true");
        registry.add("app.demo.admin-password", () -> "DemoSeed#2026");
    }

    @Autowired
    private DemoTenantSeeder seeder;

    @Autowired
    private TenantRepository tenantRepository;

    @Autowired
    private TenantAwareTransactionCallback transactionCallback;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void reseedingPreservesExistingAttendanceCorrection() {
        Tenant tenant = tenantRepository.findBySlugIgnoreCase(DemoTenantSeeder.DEMO_SLUG)
                .orElseThrow();
        UUID tenantId = tenant.getTenantId();
        Instant correctedCheckIn = Instant.parse("2026-01-05T04:15:00Z");

        UUID attendanceId = transactionCallback.executeInTenant(tenantId, () ->
                jdbcTemplate.queryForObject("""
                        SELECT attendance_id FROM polar_att.att_records
                        WHERE is_deleted = FALSE AND check_in_at IS NOT NULL
                        ORDER BY attendance_date DESC
                        LIMIT 1
                        """, UUID.class));
        assertThat(attendanceId).isNotNull();
        transactionCallback.executeInTenant(tenantId, () -> jdbcTemplate.update("""
                UPDATE polar_att.att_records
                SET remarks = ?, check_in_at = ?
                WHERE attendance_id = ?
                """, "HR correction preserved", Timestamp.from(correctedCheckIn), attendanceId));

        seeder.run(null);

        String remarks = transactionCallback.executeInTenant(tenantId, () ->
                jdbcTemplate.queryForObject("""
                        SELECT remarks FROM polar_att.att_records
                        WHERE attendance_id = ?
                        """, String.class, attendanceId));
        Timestamp checkIn = transactionCallback.executeInTenant(tenantId, () ->
                jdbcTemplate.queryForObject("""
                        SELECT check_in_at FROM polar_att.att_records
                        WHERE attendance_id = ?
                        """, Timestamp.class, attendanceId));
        assertThat(remarks).isEqualTo("HR correction preserved");
        assertThat(checkIn.toInstant()).isEqualTo(correctedCheckIn);
    }
}
