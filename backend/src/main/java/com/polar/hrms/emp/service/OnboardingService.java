package com.polar.hrms.emp.service;

import com.polar.hrms.audit.service.AuditService;
import com.polar.hrms.common.audit.AuditActor;
import com.polar.hrms.emp.dto.OnboardingDtos.OnboardingResponse;
import com.polar.hrms.emp.dto.OnboardingDtos.TaskCreateRequest;
import com.polar.hrms.emp.dto.OnboardingDtos.TaskResponse;
import com.polar.hrms.emp.dto.OnboardingDtos.TaskUpdateRequest;
import com.polar.hrms.emp.dto.OnboardingDtos.TemplateItemRequest;
import com.polar.hrms.emp.dto.OnboardingDtos.TemplateItemResponse;
import com.polar.hrms.emp.entity.Employee;
import com.polar.hrms.emp.repository.EmployeeRepository;
import com.polar.hrms.exception.BusinessException;
import com.polar.hrms.notif.service.WorkflowNotifier;
import com.polar.hrms.org.validation.OrgValidation;
import com.polar.hrms.security.AuthenticatedUser;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * GAP-M4-04: configurable onboarding checklist template and employee tasks.
 */
@Service
public class OnboardingService {

    private static final Set<String> CATEGORIES =
            Set.of("DOCUMENT", "IT", "INDUCTION", "PROBATION", "HR", "GENERAL");
    private static final Set<String> STATUSES = Set.of("PENDING", "COMPLETED", "WAIVED");
    private static final List<DefaultItem> DEFAULT_ITEMS = List.of(
            new DefaultItem("Submit joining documents", "DOCUMENT", "HR", 0),
            new DefaultItem("Set up IT accounts and equipment", "IT", "IT", 1),
            new DefaultItem("Complete induction and policy acknowledgement", "INDUCTION", "HR", 3),
            new DefaultItem("Schedule probation review", "PROBATION", "MANAGER", 80));

    private final JdbcTemplate jdbcTemplate;
    private final EmployeeRepository employeeRepository;
    private final EmployeeAccessGuard accessGuard;
    private final TenantAwareTransactionCallback transactionCallback;
    private final AuditActor auditActor;
    private final AuditService auditService;
    private final WorkflowNotifier workflowNotifier;

    public OnboardingService(
            JdbcTemplate jdbcTemplate,
            EmployeeRepository employeeRepository,
            EmployeeAccessGuard accessGuard,
            TenantAwareTransactionCallback transactionCallback,
            AuditActor auditActor,
            AuditService auditService,
            WorkflowNotifier workflowNotifier) {
        this.jdbcTemplate = jdbcTemplate;
        this.employeeRepository = employeeRepository;
        this.accessGuard = accessGuard;
        this.transactionCallback = transactionCallback;
        this.auditActor = auditActor;
        this.auditService = auditService;
        this.workflowNotifier = workflowNotifier;
    }

    public List<TemplateItemResponse> listTemplate(AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        return transactionCallback.executeInTenant(tenantId, () -> jdbcTemplate.query("""
                SELECT item_id, title, category, description, owner_name,
                       default_owner_role, due_days_offset, sort_order, is_active
                FROM polar_emp.emp_onboarding_template_items
                WHERE tenant_id = ? AND is_deleted = FALSE
                ORDER BY sort_order, created_at
                """, (rs, rowNum) -> new TemplateItemResponse(
                rs.getObject("item_id", UUID.class),
                rs.getString("title"),
                rs.getString("category"),
                rs.getString("description"),
                rs.getString("owner_name"),
                rs.getString("default_owner_role"),
                rs.getInt("due_days_offset"),
                rs.getInt("sort_order"),
                rs.getBoolean("is_active")), tenantId));
    }

    public TemplateItemResponse createTemplateItem(
            TemplateItemRequest request, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        String title = request.title().trim();
        String category = normalizeCategory(request.category());
        int offset = request.dueDaysOffset() == null ? 0 : request.dueDaysOffset();
        int sortOrder = request.sortOrder() == null ? 0 : request.sortOrder();
        return transactionCallback.executeInTenant(tenantId, () -> {
            UUID itemId = UUID.randomUUID();
            jdbcTemplate.update("""
                    INSERT INTO polar_emp.emp_onboarding_template_items
                        (item_id, tenant_id, title, category, description, owner_name,
                         default_owner_role, due_days_offset, sort_order, is_active,
                         created_by, updated_by)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """, itemId, tenantId, title, category,
                    trimToNull(request.description()), trimToNull(request.ownerName()),
                    trimToNull(request.defaultOwnerRole()), offset, sortOrder,
                    request.active() == null || request.active(), actorId, actorId);
            auditService.record("ONBOARDING_TEMPLATE_ITEM_CREATED", "ONBOARDING_TEMPLATE_ITEM",
                    itemId, Map.of("category", category));
            return loadTemplateItem(tenantId, itemId);
        });
    }

    public TemplateItemResponse updateTemplateItem(
            UUID itemId, TemplateItemRequest request, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        String category = normalizeCategory(request.category());
        int offset = request.dueDaysOffset() == null ? 0 : request.dueDaysOffset();
        int sortOrder = request.sortOrder() == null ? 0 : request.sortOrder();
        boolean active = request.active() == null || request.active();
        return transactionCallback.executeInTenant(tenantId, () -> {
            int updated = jdbcTemplate.update("""
                    UPDATE polar_emp.emp_onboarding_template_items
                    SET title = ?, category = ?, description = ?, owner_name = ?,
                        default_owner_role = ?, due_days_offset = ?, sort_order = ?,
                        is_active = ?, status = ?, updated_by = ?, updated_at = CURRENT_TIMESTAMP,
                        row_version = row_version + 1
                    WHERE tenant_id = ? AND item_id = ? AND is_deleted = FALSE
                    """, request.title().trim(), category, trimToNull(request.description()),
                    trimToNull(request.ownerName()), trimToNull(request.defaultOwnerRole()),
                    offset, sortOrder, active, active ? 1 : 0, actorId, tenantId, itemId);
            if (updated == 0) {
                throw OrgValidation.notFound("Onboarding template item");
            }
            auditService.record("ONBOARDING_TEMPLATE_ITEM_UPDATED", "ONBOARDING_TEMPLATE_ITEM",
                    itemId, Map.of("category", category));
            return loadTemplateItem(tenantId, itemId);
        });
    }

    public void deleteTemplateItem(UUID itemId, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        transactionCallback.executeInTenant(tenantId, () -> {
            int updated = jdbcTemplate.update("""
                    UPDATE polar_emp.emp_onboarding_template_items
                    SET is_deleted = TRUE, is_active = FALSE, status = 0,
                        deleted_by = ?, deleted_at = CURRENT_TIMESTAMP,
                        updated_by = ?, updated_at = CURRENT_TIMESTAMP,
                        row_version = row_version + 1
                    WHERE tenant_id = ? AND item_id = ? AND is_deleted = FALSE
                    """, actorId, actorId, tenantId, itemId);
            if (updated == 0) {
                throw OrgValidation.notFound("Onboarding template item");
            }
            auditService.record("ONBOARDING_TEMPLATE_ITEM_DELETED", "ONBOARDING_TEMPLATE_ITEM",
                    itemId, Map.of());
            return null;
        });
    }

    /** Called inside the employee-create transaction. */
    public void instantiateFor(
            UUID tenantId, UUID employeeId, LocalDate joiningDate, UUID actorId) {
        List<Map<String, Object>> items = jdbcTemplate.queryForList("""
                SELECT item_id, title, category, description, owner_name,
                       default_owner_role, due_days_offset
                FROM polar_emp.emp_onboarding_template_items
                WHERE tenant_id = ? AND is_deleted = FALSE AND is_active = TRUE
                ORDER BY sort_order, created_at
                """, tenantId);
        if (items.isEmpty()) {
            items = new ArrayList<>();
            for (DefaultItem item : DEFAULT_ITEMS) {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("item_id", null);
                row.put("title", item.title());
                row.put("category", item.category());
                row.put("description", null);
                row.put("owner_name", item.ownerRole());
                row.put("default_owner_role", item.ownerRole());
                row.put("due_days_offset", item.dueDaysOffset());
                items.add(row);
            }
        }
        LocalDate start = joiningDate == null ? LocalDate.now() : joiningDate;
        for (Map<String, Object> item : items) {
            UUID taskId = UUID.randomUUID();
            int offset = ((Number) item.get("due_days_offset")).intValue();
            Object templateItemId = item.get("item_id");
            jdbcTemplate.update("""
                    INSERT INTO polar_emp.emp_onboarding_tasks
                        (task_id, tenant_id, employee_id, template_item_id, title, category,
                         description, owner_name, due_date, status, created_by, updated_by)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 'PENDING', ?, ?)
                    """, taskId, tenantId, employeeId,
                    templateItemId == null ? null : (UUID) templateItemId,
                    item.get("title").toString(), item.get("category").toString(),
                    item.get("description"), item.get("owner_name"),
                    Date.valueOf(start.plusDays(offset)), actorId, actorId);
        }
        // Automatic checklist instantiation is covered by the EMPLOYEE_CREATED
        // event; it does not emit per-task audit rows or notifications.
    }

    public OnboardingResponse list(UUID employeeId, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        return transactionCallback.executeInTenant(tenantId, () -> {
            Employee employee = loadEmployee(employeeId);
            accessGuard.requireReadable(employee, principal);
            List<TaskResponse> tasks = loadTasks(tenantId, employeeId);
            int pending = (int) tasks.stream().filter(t -> "PENDING".equals(t.status())).count();
            int completed = (int) tasks.stream().filter(t -> "COMPLETED".equals(t.status())).count();
            int waived = (int) tasks.stream().filter(t -> "WAIVED".equals(t.status())).count();
            return new OnboardingResponse(employeeId, tasks.size(), pending, completed, waived, tasks);
        });
    }

    public TaskResponse addTask(
            UUID employeeId, TaskCreateRequest request, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        String category = normalizeCategory(request.category());
        return transactionCallback.executeInTenant(tenantId, () -> {
            Employee employee = loadEmployee(employeeId);
            UUID taskId = UUID.randomUUID();
            jdbcTemplate.update("""
                    INSERT INTO polar_emp.emp_onboarding_tasks
                        (task_id, tenant_id, employee_id, title, category, description,
                         owner_name, assigned_owner_user_id, due_date, status,
                         created_by, updated_by)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 'PENDING', ?, ?)
                    """, taskId, tenantId, employeeId, request.title().trim(), category,
                    trimToNull(request.description()), trimToNull(request.ownerName()),
                    request.ownerUserId(), request.dueDate() == null
                            ? null : Date.valueOf(request.dueDate()), actorId, actorId);
            auditService.record("ONBOARDING_TASK_CREATED", "ONBOARDING_TASK", taskId,
                    Map.of("employeeId", employeeId.toString()));
            workflowNotifier.notifyEmployeeManagerHr(tenantId, employeeId,
                    "ONBOARDING_TASKS_ASSIGNED", "EMPLOYEE", employeeId,
                    "/dashboard/employees/" + employeeId + "?tab=onboarding",
                    Map.of("employeeName", fullName(employee), "taskCount", "1"));
            return loadTask(tenantId, employeeId, taskId);
        });
    }

    public TaskResponse updateTask(
            UUID employeeId, UUID taskId, TaskUpdateRequest request,
            AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        String status = request.status().trim().toUpperCase(Locale.ROOT);
        if (!STATUSES.contains(status)) {
            throw OrgValidation.validationError("Task status must be PENDING, COMPLETED or WAIVED");
        }
        return transactionCallback.executeInTenant(tenantId, () -> {
            Employee employee = loadEmployee(employeeId);
            Map<String, Object> row = jdbcTemplate.queryForMap("""
                    SELECT item.task_id, item.status, item.assigned_owner_user_id
                    FROM polar_emp.emp_onboarding_tasks item
                    WHERE item.tenant_id = ? AND item.employee_id = ? AND item.task_id = ?
                    """, tenantId, employeeId, taskId);
            boolean canManage = hasPermission(principal, "EMPLOYEE_WRITE")
                    || hasPermission(principal, "TENANT_SETTINGS_MANAGE");
            boolean isOwner = actorId.equals(row.get("assigned_owner_user_id"))
                    || actorId.equals(employee.getTenantUserId());
            if (!canManage && !isOwner) {
                throw new BusinessException(HttpStatus.FORBIDDEN, "FORBIDDEN",
                        "You do not have permission to update this onboarding task");
            }
            String current = row.get("status").toString();
            if (status.equals(current)) {
                return loadTask(tenantId, employeeId, taskId);
            }
            if ("PENDING".equals(status)) {
                jdbcTemplate.update("""
                        UPDATE polar_emp.emp_onboarding_tasks
                        SET status = 'PENDING', completed_by = NULL, completed_at = NULL,
                            remarks = ?, updated_by = ?, updated_at = CURRENT_TIMESTAMP,
                            row_version = row_version + 1
                        WHERE tenant_id = ? AND employee_id = ? AND task_id = ?
                        """, trimToNull(request.remarks()), actorId, tenantId, employeeId, taskId);
                auditService.record("ONBOARDING_TASK_REOPENED", "ONBOARDING_TASK", taskId,
                        Map.of("employeeId", employeeId.toString()));
            } else {
                if (!"PENDING".equals(current)) {
                    throw new BusinessException(HttpStatus.CONFLICT, "ONBOARDING_INVALID_STATE",
                            "Only a pending task can be completed or waived");
                }
                jdbcTemplate.update("""
                        UPDATE polar_emp.emp_onboarding_tasks
                        SET status = ?, completed_by = ?, completed_at = CURRENT_TIMESTAMP,
                            remarks = ?, updated_by = ?, updated_at = CURRENT_TIMESTAMP,
                            row_version = row_version + 1
                        WHERE tenant_id = ? AND employee_id = ? AND task_id = ?
                        """, status, actorId, trimToNull(request.remarks()), actorId,
                        tenantId, employeeId, taskId);
                TaskResponse task = loadTask(tenantId, employeeId, taskId);
                auditService.record("ONBOARDING_TASK_COMPLETED", "ONBOARDING_TASK", taskId,
                        Map.of("employeeId", employeeId.toString(), "status", status));
                workflowNotifier.notifyEmployeeManagerHr(tenantId, employeeId,
                        "ONBOARDING_TASK_COMPLETED", "ONBOARDING_TASK", taskId,
                        "/dashboard/employees/" + employeeId + "?tab=onboarding",
                        Map.of("employeeName", fullName(employee), "taskTitle", task.title(),
                                "status", status));
            }
            return loadTask(tenantId, employeeId, taskId);
        });
    }

    private List<TaskResponse> loadTasks(UUID tenantId, UUID employeeId) {
        return jdbcTemplate.query("""
                SELECT task_id, employee_id, template_item_id, title, category, description,
                       owner_name, assigned_owner_user_id, due_date, status, completed_by,
                       completed_at, remarks
                FROM polar_emp.emp_onboarding_tasks
                WHERE tenant_id = ? AND employee_id = ?
                ORDER BY due_date NULLS LAST, created_at
                """, (rs, rowNum) -> mapTask(rs), tenantId, employeeId);
    }

    private TaskResponse loadTask(UUID tenantId, UUID employeeId, UUID taskId) {
        return jdbcTemplate.queryForObject("""
                SELECT task_id, employee_id, template_item_id, title, category, description,
                       owner_name, assigned_owner_user_id, due_date, status, completed_by,
                       completed_at, remarks
                FROM polar_emp.emp_onboarding_tasks
                WHERE tenant_id = ? AND employee_id = ? AND task_id = ?
                """, (rs, rowNum) -> mapTask(rs), tenantId, employeeId, taskId);
    }

    private TaskResponse mapTask(java.sql.ResultSet rs) throws java.sql.SQLException {
        Date due = rs.getDate("due_date");
        Timestamp completedAt = rs.getTimestamp("completed_at");
        return new TaskResponse(
                rs.getObject("task_id", UUID.class),
                rs.getObject("employee_id", UUID.class),
                rs.getObject("template_item_id", UUID.class),
                rs.getString("title"),
                rs.getString("category"),
                rs.getString("description"),
                rs.getString("owner_name"),
                rs.getObject("assigned_owner_user_id", UUID.class),
                due == null ? null : due.toLocalDate(),
                rs.getString("status"),
                rs.getObject("completed_by", UUID.class),
                completedAt == null ? null : completedAt.toInstant(),
                rs.getString("remarks"));
    }

    private TemplateItemResponse loadTemplateItem(UUID tenantId, UUID itemId) {
        return jdbcTemplate.queryForObject("""
                SELECT item_id, title, category, description, owner_name,
                       default_owner_role, due_days_offset, sort_order, is_active
                FROM polar_emp.emp_onboarding_template_items
                WHERE tenant_id = ? AND item_id = ?
                """, (rs, rowNum) -> new TemplateItemResponse(
                rs.getObject("item_id", UUID.class),
                rs.getString("title"),
                rs.getString("category"),
                rs.getString("description"),
                rs.getString("owner_name"),
                rs.getString("default_owner_role"),
                rs.getInt("due_days_offset"),
                rs.getInt("sort_order"),
                rs.getBoolean("is_active")), tenantId, itemId);
    }

    private Employee loadEmployee(UUID employeeId) {
        return employeeRepository.findActiveById(employeeId)
                .orElseThrow(() -> OrgValidation.notFound("Employee"));
    }

    private String employeeName(UUID employeeId) {
        Employee employee = employeeRepository.findActiveById(employeeId).orElse(null);
        return employee == null ? "" : fullName(employee);
    }

    private String fullName(Employee employee) {
        return ((employee.getFirstName() == null ? "" : employee.getFirstName()) + " "
                + (employee.getLastName() == null ? "" : employee.getLastName())).trim();
    }

    private String normalizeCategory(String value) {
        String category = value == null || value.isBlank()
                ? "GENERAL" : value.trim().toUpperCase(Locale.ROOT);
        if (!CATEGORIES.contains(category)) {
            throw OrgValidation.validationError("Unknown onboarding category");
        }
        return category;
    }

    private boolean hasPermission(AuthenticatedUser principal, String permission) {
        return principal != null && principal.permissions() != null
                && principal.permissions().contains(permission);
    }

    private String trimToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private record DefaultItem(String title, String category, String ownerRole, int dueDaysOffset) {
    }
}
