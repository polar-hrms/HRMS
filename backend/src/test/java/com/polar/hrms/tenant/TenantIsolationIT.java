package com.polar.hrms.tenant;

import com.polar.hrms.support.AbstractPostgresIT;
import com.polar.hrms.tenant.dto.RegisteredTenantResponse;
import com.polar.hrms.tenant.dto.RegistrationRequest;
import com.polar.hrms.tenant.service.TenantService;
import jakarta.persistence.EntityManager;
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

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class TenantIsolationIT extends AbstractPostgresIT {

    @Container
    protected static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:17"));

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        databaseProperties(registry, POSTGRES);
    }

    private static final String PASSWORD = "StrongPass#2026";

    @Autowired
    private TenantService tenantService;

    @Autowired
    private TenantAwareTransactionCallback transactionCallback;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void runtimeRoleExistsAndIsRestricted() {
        Map<String, Object> role = jdbcTemplate.queryForMap(
                "SELECT rolsuper, rolbypassrls, rolcanlogin FROM pg_roles WHERE rolname = 'polar_runtime'");
        assertThat(role).isNotNull();
        assertThat(role.get("rolsuper")).isEqualTo(false);
        assertThat(role.get("rolbypassrls")).isEqualTo(false);
        assertThat(role.get("rolcanlogin")).isEqualTo(true);
    }

    @Test
    void rlsIsEnabledAndForcedOnTenantOwnedTables() {
        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        assertRlsEnabledAndForced(owner, "polar_tenant", "tenant_users");
        assertRlsEnabledAndForced(owner, "polar_tenant", "tenant_status_history");
        assertRlsEnabledAndForced(owner, "polar_iam", "iam_user_role_assignments");
    }

    @Test
    void tenantUsersAreIsolatedBetweenTenants() {
        RegisteredTenantResponse tenantA = createTenant("isolation-a");
        RegisteredTenantResponse tenantB = createTenant("isolation-b");

        // Insert an additional user for tenantA
        UUID extraUserId = insertTenantUser(tenantA.tenantId(), "extra-user-" + UUID.randomUUID() + "@example.com");

        // Verify the extra user was inserted with tenantA's tenant_id
        JdbcTemplate owner = ownerJdbcTemplate(POSTGRES);
        String actualTenantId = owner.queryForObject(
                "SELECT tenant_id::text FROM polar_tenant.tenant_users WHERE tenant_user_id = ?", String.class, extraUserId);
        assertThat(actualTenantId).isEqualTo(tenantA.tenantId().toString());

        // 1. Without tenant context, SELECT returns 0 rows (RLS blocks all access)
        Integer noContext = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM polar_tenant.tenant_users", Integer.class);
        assertThat(noContext).isZero();

        // 2. With tenantA context, SELECT returns tenantA's rows (admin + extra user = 2)
        Integer fromTenantA = transactionCallback.executeInTenant(
                tenantA.tenantId(),
                () -> count("SELECT COUNT(*) FROM polar_tenant.tenant_users"));
        assertThat(fromTenantA).isEqualTo(2);

        // 3. With tenantB context, SELECT returns tenantB's rows (admin only = 1)
        Integer fromTenantB = transactionCallback.executeInTenant(
                tenantB.tenantId(),
                () -> count("SELECT COUNT(*) FROM polar_tenant.tenant_users"));
        assertThat(fromTenantB).isEqualTo(1);

        // 4. Cross-tenant INSERT with tenant_id = B while context = A is rejected by RLS WITH CHECK
        assertThatThrownBy(() -> transactionCallback.executeInTenant(
                tenantA.tenantId(),
                () -> {
                    insertTenantUserNative(tenantB.tenantId(), "cross-tenant-" + UUID.randomUUID() + "@example.com");
                    return null;
                }))
                .satisfies(this::assertRlsViolation);
    }

    @Test
    void roleAssignmentsAreIsolatedBetweenTenants() {
        RegisteredTenantResponse tenantA = createTenant("isolation-a");
        RegisteredTenantResponse tenantB = createTenant("isolation-b");

        UUID tenantAUserId = insertTenantUser(
                tenantA.tenantId(), "assignment-user-" + UUID.randomUUID() + "@example.com");
        insertRoleAssignment(tenantA.tenantId(), tenantAUserId, "TENANT_ADMIN");

        // 1. Without tenant context, SELECT returns 0 rows
        Integer noContext = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM polar_iam.iam_user_role_assignments", Integer.class);
        assertThat(noContext).isZero();

        // 2. With tenantA context, SELECT returns tenantA's assignments (admin user's TENANT_ADMIN + new user's TENANT_ADMIN = 2)
        Integer fromTenantA = transactionCallback.executeInTenant(
                tenantA.tenantId(),
                () -> count("SELECT COUNT(*) FROM polar_iam.iam_user_role_assignments"));
        assertThat(fromTenantA).isEqualTo(2);

        // 3. With tenantB context, SELECT returns tenantB's assignment (admin user's TENANT_ADMIN = 1)
        Integer fromTenantB = transactionCallback.executeInTenant(
                tenantB.tenantId(),
                () -> count("SELECT COUNT(*) FROM polar_iam.iam_user_role_assignments"));
        assertThat(fromTenantB).isEqualTo(1);

        // 4. Cross-tenant INSERT with tenant_id = A while context = B is rejected by RLS WITH CHECK
        assertThatThrownBy(() -> transactionCallback.executeInTenant(
                tenantB.tenantId(),
                () -> {
                    insertRoleAssignmentNative(tenantA.tenantId(), tenantAUserId, "HR_ADMIN");
                    return null;
                }))
                .satisfies(this::assertRlsViolation);
    }

    private RegisteredTenantResponse createTenant(String prefix) {
        return tenantService.registerTenant(request(prefix));
    }

    private UUID insertTenantUser(UUID tenantId, String email) {
        return transactionCallback.executeInTenant(tenantId, () -> insertTenantUserNative(tenantId, email));
    }

    private UUID insertTenantUserNative(UUID tenantId, String email) {
        UUID userId = UUID.randomUUID();
        entityManager
                .createNativeQuery("""
                        INSERT INTO polar_tenant.tenant_users
                            (tenant_user_id, tenant_id, email, password_hash, display_name,
                             is_tenant_admin, email_verified, created_by, updated_by)
                        VALUES (?1, ?2, ?3, ?4, ?5, FALSE, FALSE, ?2, ?2)
                        """)
                .setParameter(1, userId)
                .setParameter(2, tenantId)
                .setParameter(3, email)
                .setParameter(4, "test-password-hash")
                .setParameter(5, "Isolation Test User")
                .executeUpdate();
        return userId;
    }

    private void insertRoleAssignment(UUID tenantId, UUID tenantUserId, String roleCode) {
        transactionCallback.executeInTenant(tenantId, () -> {
            insertRoleAssignmentNative(tenantId, tenantUserId, roleCode);
            return null;
        });
    }

    private void insertRoleAssignmentNative(UUID tenantId, UUID tenantUserId, String roleCode) {
        UUID roleId = UUID.fromString(entityManager
                .createNativeQuery("SELECT role_id FROM polar_iam.iam_roles WHERE code = ?1 AND tenant_id IS NULL")
                .setParameter(1, roleCode)
                .getSingleResult()
                .toString());
        entityManager
                .createNativeQuery("""
                        INSERT INTO polar_iam.iam_user_role_assignments
                            (user_role_assignment_id, tenant_id, tenant_user_id, role_id, created_by, updated_by)
                        VALUES (?1, ?2, ?3, ?4, ?2, ?2)
                        """)
                .setParameter(1, UUID.randomUUID())
                .setParameter(2, tenantId)
                .setParameter(3, tenantUserId)
                .setParameter(4, roleId)
                .executeUpdate();
    }

    private Integer count(String sql) {
        return jdbcTemplate.queryForObject(sql, Integer.class);
    }

    private void assertRlsEnabledAndForced(JdbcTemplate owner, String schema, String table) {
        Map<String, Object> flags = owner.queryForMap("""
                SELECT c.relrowsecurity, c.relforcerowsecurity
                FROM pg_class c
                JOIN pg_namespace n ON n.oid = c.relnamespace
                WHERE n.nspname = ? AND c.relname = ?
                """, schema, table);
        assertThat(flags.get("relrowsecurity")).isEqualTo(true);
        assertThat(flags.get("relforcerowsecurity")).isEqualTo(true);

        Integer policies = owner.queryForObject("""
                SELECT COUNT(*) FROM pg_policies WHERE schemaname = ? AND tablename = ?
                """, Integer.class, schema, table);
        assertThat(policies).isEqualTo(1);
    }

    private void assertRlsViolation(Throwable thrown) {
        Throwable root = thrown;
        while (root.getCause() != null) {
            root = root.getCause();
        }
        assertThat(root.getMessage()).containsIgnoringCase("row-level security");
    }

    private RegistrationRequest request(String prefix) {
        String slug = prefix + "-" + UUID.randomUUID().toString().substring(0, 8);
        return new RegistrationRequest(
                "Isolation Org " + slug,
                slug,
                "hello-" + slug + "@example.com",
                "Isolation Contact",
                "+91 90000 00000",
                "Isolation Admin",
                "admin-" + slug + "@example.com",
                PASSWORD);
    }
}