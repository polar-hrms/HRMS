package com.polar.hrms.dashboard.repository;

import com.polar.hrms.emp.entity.Employee;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Read-only native aggregates for the tenant administration dashboard.
 *
 * <p>Each method is one statement so the dashboard keeps a fixed statement
 * count at ten thousand employees (Phase G query-count guard). Every statement
 * repeats the tenant predicate in addition to RLS, matching the other native
 * dashboard queries.</p>
 */
public interface DashboardAggregateRepository extends Repository<Employee, UUID> {

    /**
     * Setup checklist counts in one statement: departments, designations,
     * work locations, active leave types, and shifts.
     */
    @Query(value = """
            SELECT
              (SELECT COUNT(*) FROM polar_org.org_departments d
                WHERE d.is_deleted = FALSE
                  AND d.tenant_id = current_setting('app.tenant_id')::uuid),
              (SELECT COUNT(*) FROM polar_org.org_designations g
                WHERE g.is_deleted = FALSE
                  AND g.tenant_id = current_setting('app.tenant_id')::uuid),
              (SELECT COUNT(*) FROM polar_org.org_work_locations w
                WHERE w.is_deleted = FALSE
                  AND w.tenant_id = current_setting('app.tenant_id')::uuid),
              (SELECT COUNT(*) FROM polar_lev.lev_leave_types l
                WHERE l.is_deleted = FALSE
                  AND l.is_active = TRUE
                  AND l.tenant_id = current_setting('app.tenant_id')::uuid),
              (SELECT COUNT(*) FROM polar_shift.shift_shifts s
                WHERE s.is_deleted = FALSE
                  AND s.tenant_id = current_setting('app.tenant_id')::uuid)
            """, nativeQuery = true)
    List<Object[]> setupProgressCounts();

    /**
     * Top departments by non-deleted employee count. Departments with no
     * employees are still returned with a zero count, so the overview reflects
     * the tenant's organisation structure.
     */
    @Query(value = """
            SELECT d.department_id,
                   d.department_name,
                   COUNT(e.employee_id)
            FROM polar_org.org_departments d
            LEFT JOIN polar_emp.emp_employees e
              ON e.department_id = d.department_id
             AND e.tenant_id = d.tenant_id
             AND e.is_deleted = FALSE
            WHERE d.is_deleted = FALSE
              AND d.tenant_id = current_setting('app.tenant_id')::uuid
            GROUP BY d.department_id, d.department_name
            ORDER BY COUNT(e.employee_id) DESC, d.department_name ASC
            LIMIT 6
            """, nativeQuery = true)
    List<Object[]> departmentOverview();

    /**
     * Upcoming or ongoing leave requests (pending or approved) with a tenant
     * employee and leave type, ordered by start date.
     */
    @Query(value = """
            SELECT r.leave_request_id,
                   r.employee_id,
                   CONCAT_WS(' ', NULLIF(e.first_name, ''), NULLIF(e.middle_name, ''),
                            NULLIF(e.last_name, '')),
                   COALESCE(t.leave_type_name, t.leave_type_code, 'Leave'),
                   r.start_date,
                   r.end_date,
                   r.request_status
            FROM polar_lev.lev_leave_requests r
            JOIN polar_emp.emp_employees e
              ON e.employee_id = r.employee_id
             AND e.tenant_id = r.tenant_id
             AND e.is_deleted = FALSE
            LEFT JOIN polar_lev.lev_leave_types t
              ON t.leave_type_id = r.leave_type_id
             AND t.tenant_id = r.tenant_id
            WHERE r.is_deleted = FALSE
              AND r.tenant_id = current_setting('app.tenant_id')::uuid
              AND r.request_status IN ('PENDING', 'APPROVED')
              AND r.end_date >= :today
            ORDER BY r.start_date ASC, r.end_date ASC, r.applied_at ASC
            LIMIT 5
            """, nativeQuery = true)
    List<Object[]> upcomingLeaves(@Param("today") LocalDate today);
}
