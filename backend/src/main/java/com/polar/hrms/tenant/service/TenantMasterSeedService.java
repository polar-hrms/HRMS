package com.polar.hrms.tenant.service;

import com.polar.hrms.audit.service.AuditService;
import com.polar.hrms.platform.repository.SysEmploymentTypeRepository;
import com.polar.hrms.platform.repository.SysLeaveCategoryRepository;
import jakarta.persistence.EntityManager;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Copies the platform employment types and leave categories into a tenant so a
 * new organization starts with a usable HR baseline.
 *
 * <p>The caller must already be inside a tenant transaction (registration) or
 * wrap the call in {@code TenantAwareTransactionCallback}. The inserts use
 * native idempotent SQL so a retry, an import or a broadcast can never create a
 * duplicate row.</p>
 */
@Service
public class TenantMasterSeedService {

    public enum MasterKind {
        EMPLOYMENT_TYPES,
        LEAVE_TYPES
    }

    public record SeedResult(
            int employmentTypesInserted,
            int leaveTypesInserted,
            int leavePoliciesInserted,
            boolean skippedExisting) {
    }

    private final EntityManager entityManager;
    private final AuditService auditService;
    private final SysEmploymentTypeRepository sysEmploymentTypeRepository;
    private final SysLeaveCategoryRepository sysLeaveCategoryRepository;
    private final boolean enabled;

    public TenantMasterSeedService(
            EntityManager entityManager,
            AuditService auditService,
            SysEmploymentTypeRepository sysEmploymentTypeRepository,
            SysLeaveCategoryRepository sysLeaveCategoryRepository,
            @Value("${app.master.seed.enabled:true}") boolean enabled) {
        this.entityManager = entityManager;
        this.auditService = auditService;
        this.sysEmploymentTypeRepository = sysEmploymentTypeRepository;
        this.sysLeaveCategoryRepository = sysLeaveCategoryRepository;
        this.enabled = enabled;
    }

    /**
     * Registration path. A tenant whose master table already has any row
     * (including a soft-deleted one) is left untouched.
     */
    public SeedResult seedDefaults(UUID tenantId, UUID actorId) {
        return seed(tenantId, actorId, EnumSet.allOf(MasterKind.class), true);
    }

    /** Import/broadcast path. Inserts only the rows the tenant does not have. */
    public SeedResult seedMissing(UUID tenantId, UUID actorId, Set<MasterKind> kinds) {
        return seed(tenantId, actorId, kinds, false);
    }

    private SeedResult seed(UUID tenantId, UUID actorId, Set<MasterKind> kinds, boolean onlyWhenEmpty) {
        if (!enabled) {
            return new SeedResult(0, 0, 0, true);
        }

        boolean hadEmploymentTypes = countTenantRows(
                "SELECT count(*) FROM polar_org.org_employment_types WHERE tenant_id = ?1", tenantId) > 0;
        boolean hadLeaveTypes = countTenantRows(
                "SELECT count(*) FROM polar_lev.lev_leave_types WHERE tenant_id = ?1", tenantId) > 0;
        boolean skipped = onlyWhenEmpty && (hadEmploymentTypes || hadLeaveTypes);

        insertEmployeeCategoriesAndTypes(tenantId, actorId);

        int employmentTypes = 0;
        if (kinds.contains(MasterKind.EMPLOYMENT_TYPES)
                && !(onlyWhenEmpty && hadEmploymentTypes)) {
            employmentTypes = insertEmploymentTypes(tenantId, actorId);
        }

        int leaveTypes = 0;
        int leavePolicies = 0;
        if (kinds.contains(MasterKind.LEAVE_TYPES)
                && !(onlyWhenEmpty && hadLeaveTypes)) {
            leaveTypes = insertLeaveTypes(tenantId, actorId);
            leavePolicies = insertLeavePolicies(tenantId, actorId);
        }

        if (employmentTypes > 0 || leaveTypes > 0 || leavePolicies > 0) {
            auditService.recordSystem(tenantId, "TENANT_MASTERS_SEEDED", "TENANT", tenantId,
                    Map.of(
                            "employmentTypes", employmentTypes,
                            "leaveTypes", leaveTypes,
                            "leavePolicies", leavePolicies));
        }
        return new SeedResult(employmentTypes, leaveTypes, leavePolicies, skipped);
    }

    private int insertEmploymentTypes(UUID tenantId, UUID actorId) {
        return entityManager.createNativeQuery("""
                        INSERT INTO polar_org.org_employment_types
                            (employment_type_id, tenant_id, employment_type_code,
                             employment_type_name, description, sys_employment_type_id,
                             created_by, updated_by)
                        SELECT gen_random_uuid(), ?1, s.code, s.name, s.description,
                               s.employment_type_id, ?2, ?2
                        FROM polar_sys.sys_employment_types s
                        WHERE s.is_active = TRUE AND s.is_deleted = FALSE
                          AND NOT EXISTS (
                              SELECT 1 FROM polar_org.org_employment_types e
                              WHERE e.tenant_id = ?1
                                AND e.employment_type_code = s.code
                                AND e.is_deleted = FALSE
                          )
                        ON CONFLICT DO NOTHING
                        """)
                .setParameter(1, tenantId)
                .setParameter(2, actorId)
                .executeUpdate();
    }

    private int insertLeaveTypes(UUID tenantId, UUID actorId) {
        return entityManager.createNativeQuery("""
                        INSERT INTO polar_lev.lev_leave_types
                            (leave_type_id, tenant_id, leave_type_code, leave_type_name,
                             is_paid, description, sys_leave_category_id,
                             created_by, updated_by)
                        SELECT gen_random_uuid(), ?1, c.code, c.name, c.is_paid,
                               c.description, c.leave_category_id, ?2, ?2
                        FROM polar_sys.sys_leave_categories c
                        WHERE c.is_active = TRUE AND c.is_deleted = FALSE
                          AND NOT EXISTS (
                              SELECT 1 FROM polar_lev.lev_leave_types lt
                              WHERE lt.tenant_id = ?1
                                AND lt.leave_type_code = c.code
                                AND lt.is_deleted = FALSE
                          )
                        ON CONFLICT DO NOTHING
                        """)
                .setParameter(1, tenantId)
                .setParameter(2, actorId)
                .executeUpdate();
    }

    private int insertLeavePolicies(UUID tenantId, UUID actorId) {
        return entityManager.createNativeQuery("""
                        INSERT INTO polar_lev.lev_leave_policies
                            (leave_policy_id, tenant_id, leave_type_id, leave_category_id,
                             annual_entitlement_days, accrual_frequency, effective_from,
                             created_by, updated_by)
                        SELECT gen_random_uuid(), ?1, lt.leave_type_id,
                               lt.sys_leave_category_id, c.default_entitlement_days,
                               'NONE', CURRENT_DATE, ?2, ?2
                        FROM polar_lev.lev_leave_types lt
                        JOIN polar_sys.sys_leave_categories c
                          ON c.leave_category_id = lt.sys_leave_category_id
                        WHERE lt.tenant_id = ?1
                          AND lt.is_deleted = FALSE
                          AND c.seed_default_policy = TRUE
                          AND c.is_deleted = FALSE
                          AND NOT EXISTS (
                              SELECT 1 FROM polar_lev.lev_leave_policies p
                              WHERE p.tenant_id = lt.tenant_id
                                AND p.leave_type_id = lt.leave_type_id
                                AND p.is_deleted = FALSE
                                AND p.is_active = TRUE
                          )
                        ON CONFLICT DO NOTHING
                        """)
                .setParameter(1, tenantId)
                .setParameter(2, actorId)
                .executeUpdate();
    }

    private long countTenantRows(String sql, UUID tenantId) {
        Object value = entityManager.createNativeQuery(sql)
                .setParameter(1, tenantId)
                .getSingleResult();
        return ((Number) value).longValue();
    }

    /** Number of active platform rows a broadcast would consider. */
    public long countActivePlatformMasters(MasterKind kind) {
        if (kind == MasterKind.EMPLOYMENT_TYPES) {
            return sysEmploymentTypeRepository.findAllByIsDeletedFalseOrderBySortOrderAsc().stream()
                    .filter(type -> type.isActive())
                    .count();
        }
        return sysLeaveCategoryRepository.findAllByIsDeletedFalseOrderBySortOrderAsc().stream()
                .filter(category -> category.isActive())
                .count();
    }

    private void insertEmployeeCategoriesAndTypes(UUID tenantId, UUID actorId) {
        entityManager.createNativeQuery("""
                        INSERT INTO polar_org.org_employee_categories
                            (employee_category_id, tenant_id, category_code, category_name,
                             description, is_default, created_by, updated_by)
                        SELECT gen_random_uuid(), ?1, d.code, d.name, d.description, d.is_default,
                               ?2, ?2
                        FROM (VALUES
                            ('PERMANENT', 'Permanent', 'Regular permanent employee', TRUE),
                            ('PROBATION', 'Probation', 'Employee on probation', FALSE),
                            ('CONTRACT', 'Contract', 'Fixed-term or contract employee', FALSE)
                        ) AS d(code, name, description, is_default)
                        WHERE NOT EXISTS (
                            SELECT 1 FROM polar_org.org_employee_categories c
                            WHERE c.tenant_id = ?1 AND c.category_code = d.code
                        )
                        """)
                .setParameter(1, tenantId)
                .setParameter(2, actorId)
                .executeUpdate();
        entityManager.createNativeQuery("""
                        INSERT INTO polar_org.org_establishment_types
                            (establishment_type_id, tenant_id, type_code, type_name,
                             description, created_by, updated_by)
                        SELECT gen_random_uuid(), ?1, d.code, d.name, d.description, ?2, ?2
                        FROM (VALUES
                            ('FACTORY', 'Factory', 'Factory / manufacturing establishment'),
                            ('SHOP', 'Shop', 'Shop or commercial establishment'),
                            ('OFFICE', 'Office', 'Office establishment')
                        ) AS d(code, name, description)
                        WHERE NOT EXISTS (
                            SELECT 1 FROM polar_org.org_establishment_types e
                            WHERE e.tenant_id = ?1 AND e.type_code = d.code
                        )
                        """)
                .setParameter(1, tenantId)
                .setParameter(2, actorId)
                .executeUpdate();
    }
}
