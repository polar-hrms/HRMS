package com.polar.hrms.org.service;

import com.polar.hrms.org.validation.OrgValidation;
import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * Guards soft deletes of organization master data. A row referenced by an
 * active employee cannot be deleted. The checks run inside the tenant-aware
 * transaction, so RLS also scopes the employee rows being counted.
 */
@Component
public class OrgReferenceGuard {

    private final EntityManager entityManager;

    public OrgReferenceGuard(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    public void assertNoActiveEmployeesForDepartment(UUID tenantId, UUID departmentId) {
        OrgValidation.requireNotInUse(count("""
                SELECT count(*)
                FROM polar_emp.emp_employees e
                WHERE e.tenant_id = ?1
                  AND e.department_id = ?2
                  AND e.is_deleted = FALSE
                  AND e.is_active = TRUE
                """, tenantId, departmentId));
    }

    public void assertNoActiveEmployeesForDesignation(UUID tenantId, UUID designationId) {
        OrgValidation.requireNotInUse(count("""
                SELECT count(*)
                FROM polar_emp.emp_employees e
                WHERE e.tenant_id = ?1
                  AND e.designation_id = ?2
                  AND e.is_deleted = FALSE
                  AND e.is_active = TRUE
                """, tenantId, designationId));
    }

    public void assertNoActiveEmployeesForEmploymentType(UUID tenantId, UUID employmentTypeId) {
        OrgValidation.requireNotInUse(count("""
                SELECT count(*)
                FROM polar_emp.emp_employees e
                WHERE e.tenant_id = ?1
                  AND e.employment_type_id = ?2
                  AND e.is_deleted = FALSE
                  AND e.is_active = TRUE
                """, tenantId, employmentTypeId));
    }

    public void assertNoActiveEmployeesForWorkLocation(UUID tenantId, UUID workLocationId) {
        OrgValidation.requireNotInUse(count("""
                SELECT count(*)
                FROM polar_emp.emp_employees e
                WHERE e.tenant_id = ?1
                  AND e.work_location_id = ?2
                  AND e.is_deleted = FALSE
                  AND e.is_active = TRUE
                """, tenantId, workLocationId));
    }

    public void assertNoActiveEmployeesForBranch(UUID tenantId, UUID branchId) {
        OrgValidation.requireNotInUse(count("""
                SELECT count(*)
                FROM polar_emp.emp_employees e
                JOIN polar_org.org_work_locations w
                  ON w.tenant_id = e.tenant_id
                 AND w.work_location_id = e.work_location_id
                WHERE e.tenant_id = ?1
                  AND w.branch_id = ?2
                  AND e.is_deleted = FALSE
                  AND e.is_active = TRUE
                """, tenantId, branchId));
    }

    public void assertNoActiveWorkLocationsForBranch(UUID tenantId, UUID branchId) {
        OrgValidation.requireNotInUse(count("""
                SELECT count(*)
                FROM polar_org.org_work_locations w
                WHERE w.tenant_id = ?1
                  AND w.branch_id = ?2
                  AND w.is_deleted = FALSE
                  AND w.is_active = TRUE
                """, tenantId, branchId));
    }

    private long count(String sql, UUID tenantId, UUID referenceId) {
        Number result = (Number) entityManager.createNativeQuery(sql)
                .setParameter(1, tenantId)
                .setParameter(2, referenceId)
                .getSingleResult();
        return result.longValue();
    }
}
