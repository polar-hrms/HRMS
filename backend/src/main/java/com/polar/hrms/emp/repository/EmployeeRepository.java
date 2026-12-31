package com.polar.hrms.emp.repository;

import com.polar.hrms.emp.entity.Employee;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface EmployeeRepository extends JpaRepository<Employee, UUID> {

    @Query("select e from Employee e where e.employeeId = :id and e.isDeleted = false")
    Optional<Employee> findActiveById(@Param("id") UUID id);

    @Query("""
            select e from Employee e
            where e.isDeleted = false and lower(e.officialEmail) = lower(:email)
            """)
    Optional<Employee> findActiveByOfficialEmail(@Param("email") String email);

    @Query("""
            select e from Employee e
            where e.isDeleted = false and e.tenantUserId = :tenantUserId
            """)
    Optional<Employee> findActiveByTenantUserId(
            @Param("tenantUserId") UUID tenantUserId);

    @Query("""
            select count(e) > 0 from Employee e
            where e.isDeleted = false and lower(e.employeeCode) = lower(:code)
            """)
    boolean existsActiveCode(@Param("code") String code);

    @Query("""
            select count(e) > 0 from Employee e
            where e.isDeleted = false
              and lower(e.employeeCode) = lower(:code)
              and e.employeeId <> :excludedId
            """)
    boolean existsActiveCodeExcluding(
            @Param("code") String code,
            @Param("excludedId") UUID excludedId);

    @Query("""
            select count(e) > 0 from Employee e
            where e.isDeleted = false and lower(e.officialEmail) = lower(:email)
            """)
    boolean existsActiveOfficialEmail(@Param("email") String email);

    @Query("""
            select count(e) > 0 from Employee e
            where e.isDeleted = false
              and lower(e.officialEmail) = lower(:email)
              and e.employeeId <> :excludedId
            """)
    boolean existsActiveOfficialEmailExcluding(
            @Param("email") String email,
            @Param("excludedId") UUID excludedId);

    @Query("""
            select e from Employee e
            where e.isDeleted = false
              and (cast(:q as string) is null
                   or lower(e.firstName) like :q
                   or lower(e.middleName) like :q
                   or lower(e.lastName) like :q
                   or lower(e.employeeCode) like :q
                   or lower(e.officialEmail) like :q)
              and (cast(:departmentId as uuid) is null or e.departmentId = :departmentId)
              and (cast(:designationId as uuid) is null or e.designationId = :designationId)
              and (cast(:branchId as uuid) is null
                   or e.workLocationId in (
                       select w.workLocationId from WorkLocation w
                       where w.branchId = :branchId and w.isDeleted = false))
              and (cast(:employmentStatus as string) is null
                   or e.employmentStatus = :employmentStatus)
              and (cast(:reportingManagerId as uuid) is null
                   or e.reportingManagerId = :reportingManagerId)
            """)
    Page<Employee> search(
            @Param("q") String q,
            @Param("departmentId") UUID departmentId,
            @Param("designationId") UUID designationId,
            @Param("branchId") UUID branchId,
            @Param("employmentStatus") String employmentStatus,
            @Param("reportingManagerId") UUID reportingManagerId,
            Pageable pageable);

    @Query("""
            select e from Employee e
            where e.isDeleted = false and e.reportingManagerId = :managerId
            order by e.firstName asc, e.lastName asc
            """)
    List<Employee> findDirectReports(@Param("managerId") UUID managerId);

    @Query("select e from Employee e where e.isDeleted = false and e.employeeId in :ids")
    List<Employee> findActiveByIds(@Param("ids") Collection<UUID> ids);

    @Query("""
            select e from Employee e
            where e.isDeleted = false
              and e.isActive = true
              and e.employmentStatus = 'ACTIVE'
            order by e.employeeCode asc
            """)
    List<Employee> findActiveEmployees();

    /**
     * Employees that may have expected working days in a summary ending at
     * {@code to}. Joining and exit dates are applied by the caller (PA-06).
     */
    @Query("""
            select e from Employee e
            where e.isDeleted = false
              and e.isActive = true
              and (e.dateOfJoining is null or e.dateOfJoining <= :to)
            order by e.employeeCode asc
            """)
    List<Employee> findAttendanceWorkforce(@Param("to") LocalDate to);

    @Query("""
            select e.employmentStatus, count(e) from Employee e
            where e.isDeleted = false
            group by e.employmentStatus
            """)
    List<Object[]> countByEmploymentStatus();

    /**
     * Workforce trend source: non-deleted employees grouped by joining month
     * and current employment status. One grouped query for the dashboard.
     */
    @Query("""
            select year(e.dateOfJoining), month(e.dateOfJoining),
                   e.employmentStatus, count(e)
            from Employee e
            where e.isDeleted = false
            group by year(e.dateOfJoining), month(e.dateOfJoining), e.employmentStatus
            """)
    List<Object[]> countByJoiningMonthAndStatus();

    long countByReportingManagerIdAndIsDeletedFalse(UUID reportingManagerId);

    /**
     * Expected working headcount for the tenant (dashboard BE-001). The
     * dashboard derives "not marked yet" as this number minus the statuses
     * explicitly recorded for the day, instead of trusting a stored NOT_MARKED
     * row that only the auto-absent job ever writes.
     */
    @Query("""
            select count(e) from Employee e
            where e.isDeleted = false
              and e.isActive = true
              and e.employmentStatus = 'ACTIVE'
            """)
    long countActiveWorkforce();

    @Query("""
            select count(e) from Employee e
            where e.isDeleted = false
              and e.employmentStatus = 'ACTIVE'
              and e.confirmationDate is null
              and e.probationEndDate is not null
              and e.probationEndDate <= :through
            """)
    long countProbationDueBy(@Param("through") java.time.LocalDate through);

    /**
     * Resolves the full reporting chain below a manager with one recursive CTE
     * (Phase 8 dashboard). The depth cap of 50 matches the object-level access
     * guard so a corrupt cycle cannot run forever. The tenant predicate is
     * redundant with RLS but keeps the native statement explicitly scoped.
     */
    @Query(value = """
            WITH RECURSIVE reports AS (
                SELECT e.employee_id, 1 AS depth
                FROM polar_emp.emp_employees e
                WHERE e.tenant_id = current_setting('app.tenant_id')::uuid
                  AND e.is_deleted = FALSE
                  AND e.reporting_manager_id = :managerId
                UNION ALL
                SELECT e.employee_id, r.depth + 1
                FROM polar_emp.emp_employees e
                JOIN reports r ON e.reporting_manager_id = r.employee_id
                WHERE e.tenant_id = current_setting('app.tenant_id')::uuid
                  AND e.is_deleted = FALSE
                  AND r.depth < 50
            )
            SELECT DISTINCT employee_id FROM reports
            """, nativeQuery = true)
    List<UUID> findReportIdsRecursive(@Param("managerId") UUID managerId);
}
