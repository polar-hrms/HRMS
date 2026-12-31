package com.polar.hrms.emp.service;

import com.polar.hrms.audit.service.AuditService;
import com.polar.hrms.common.audit.AuditActor;
import com.polar.hrms.emp.dto.EmployeeChangeRequestDtos.ChangeRequestCreate;
import com.polar.hrms.emp.dto.EmployeeChangeRequestDtos.ChangeRequestDecision;
import com.polar.hrms.emp.dto.EmployeeChangeRequestDtos.ChangeRequestResponse;
import com.polar.hrms.emp.entity.Employee;
import com.polar.hrms.emp.entity.EmployeeLifecycleEvent;
import com.polar.hrms.emp.repository.EmployeeLifecycleEventRepository;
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
import java.time.format.DateTimeParseException;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * GAP-M4-05: employee-initiated profile change requests with approval.
 */
@Service
public class EmployeeChangeRequestService {

    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");
    private static final Map<String, String> FIELDS = Map.of(
            "firstName", "first_name",
            "lastName", "last_name",
            "personalEmail", "personal_email",
            "contactNumber", "contact_number",
            "qualification", "qualification",
            "dateOfBirth", "date_of_birth",
            "profilePhotoUrl", "profile_photo_url");

    private final JdbcTemplate jdbcTemplate;
    private final EmployeeRepository employeeRepository;
    private final EmployeeLifecycleEventRepository lifecycleRepository;
    private final EmployeeAccessGuard accessGuard;
    private final TenantAwareTransactionCallback transactionCallback;
    private final AuditActor auditActor;
    private final AuditService auditService;
    private final WorkflowNotifier workflowNotifier;

    public EmployeeChangeRequestService(
            JdbcTemplate jdbcTemplate,
            EmployeeRepository employeeRepository,
            EmployeeLifecycleEventRepository lifecycleRepository,
            EmployeeAccessGuard accessGuard,
            TenantAwareTransactionCallback transactionCallback,
            AuditActor auditActor,
            AuditService auditService,
            WorkflowNotifier workflowNotifier) {
        this.jdbcTemplate = jdbcTemplate;
        this.employeeRepository = employeeRepository;
        this.lifecycleRepository = lifecycleRepository;
        this.accessGuard = accessGuard;
        this.transactionCallback = transactionCallback;
        this.auditActor = auditActor;
        this.auditService = auditService;
        this.workflowNotifier = workflowNotifier;
    }

    public List<ChangeRequestResponse> listForEmployee(
            UUID employeeId, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        return transactionCallback.executeInTenant(tenantId, () -> {
            Employee employee = loadEmployee(employeeId);
            accessGuard.requireReadable(employee, principal);
            return queryResponses("""
                    SELECT r.change_request_id, r.employee_id, e.employee_code, e.first_name, e.last_name,
                           r.requested_by, r.field_name, r.old_value, r.new_value, r.reason,
                           r.supporting_document_id, r.request_status, r.reviewed_by, r.reviewed_at,
                           r.review_remarks, r.created_at, r.updated_at
                    FROM polar_emp.emp_employee_change_requests r
                    JOIN polar_emp.emp_employees e
                      ON e.tenant_id = r.tenant_id AND e.employee_id = r.employee_id
                    WHERE r.tenant_id = ? AND r.employee_id = ? AND r.is_deleted = FALSE
                    ORDER BY r.created_at DESC
                    """, tenantId, employeeId);
        });
    }

    public List<ChangeRequestResponse> listQueue(
            String statusFilter, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        String status = normalizeStatusFilter(statusFilter);
        return transactionCallback.executeInTenant(tenantId, () -> {
            List<ChangeRequestResponse> rows = queryResponses("""
                    SELECT r.change_request_id, r.employee_id, e.employee_code, e.first_name, e.last_name,
                           r.requested_by, r.field_name, r.old_value, r.new_value, r.reason,
                           r.supporting_document_id, r.request_status, r.reviewed_by, r.reviewed_at,
                           r.review_remarks, r.created_at, r.updated_at
                    FROM polar_emp.emp_employee_change_requests r
                    JOIN polar_emp.emp_employees e
                      ON e.tenant_id = r.tenant_id AND e.employee_id = r.employee_id
                    WHERE r.tenant_id = ? AND r.is_deleted = FALSE
                      AND (CAST(? AS VARCHAR) IS NULL OR r.request_status = CAST(? AS VARCHAR))
                    ORDER BY r.created_at DESC
                    """, tenantId, status, status);
            if (hasPermission(principal, "EMPLOYEE_WRITE") || hasPermission(principal, "EMPLOYEE_READ")) {
                return rows;
            }
            // Managers only see requests for employees they can read (team scope).
            return rows.stream().filter(row -> {
                Employee employee = employeeRepository.findActiveById(row.employeeId()).orElse(null);
                if (employee == null) {
                    return false;
                }
                try {
                    accessGuard.requireReadable(employee, principal);
                    return true;
                } catch (BusinessException exception) {
                    return false;
                }
            }).toList();
        });
    }

    public ChangeRequestResponse create(
            UUID employeeId, ChangeRequestCreate request, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        String field = normalizeField(request.fieldName());
        String newValue = validateValue(field, request.newValue());
        String reason = trimToNull(request.reason());
        if (reason != null && reason.length() > 1000) {
            throw OrgValidation.validationError("Reason must be at most 1000 characters");
        }
        return transactionCallback.executeInTenant(tenantId, () -> {
            Employee employee = loadEmployee(employeeId);
            boolean employeeWrite = hasPermission(principal, "EMPLOYEE_WRITE");
            boolean self = actorId.equals(employee.getTenantUserId())
                    || (principal != null && principal.email() != null
                    && principal.email().equalsIgnoreCase(employee.getOfficialEmail()));
            if (!employeeWrite && !self) {
                throw new BusinessException(HttpStatus.FORBIDDEN, "FORBIDDEN",
                        "You can submit change requests only for your own profile");
            }
            if (request.supportingDocumentId() != null) {
                Integer count = jdbcTemplate.queryForObject("""
                        SELECT count(*) FROM polar_emp.emp_employee_documents
                        WHERE tenant_id = ? AND employee_id = ? AND employee_document_id = ?
                          AND is_deleted = FALSE
                        """, Integer.class, tenantId, employeeId, request.supportingDocumentId());
                if (count == null || count == 0) {
                    throw OrgValidation.validationError(
                            "Supporting document does not belong to this employee");
                }
            }
            String oldValue = currentValue(employee, field);
            UUID requestId = UUID.randomUUID();
            jdbcTemplate.update("""
                    INSERT INTO polar_emp.emp_employee_change_requests
                        (change_request_id, tenant_id, employee_id, requested_by, field_name,
                         old_value, new_value, reason, supporting_document_id, request_status,
                         created_by, updated_by)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 'PENDING', ?, ?)
                    """, requestId, tenantId, employeeId, actorId, field, oldValue, newValue,
                    reason, request.supportingDocumentId(), actorId, actorId);
            auditService.record("EMPLOYEE_CHANGE_REQUEST_CREATED", "EMPLOYEE_CHANGE_REQUEST",
                    requestId, Map.of("employeeId", employeeId.toString(), "fieldName", field));
            workflowNotifier.notifyReviewers(tenantId, employeeId,
                    "EMPLOYEE_CHANGE_REQUEST_SUBMITTED", "EMPLOYEE_CHANGE_REQUEST", requestId,
                    "/dashboard/employee-change-requests",
                    Map.of("employeeName", fullName(employee), "fieldName", field));
            return loadResponse(tenantId, requestId);
        });
    }

    public ChangeRequestResponse approve(
            UUID requestId, ChangeRequestDecision decision, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        String remarks = trimToNull(decision == null ? null : decision.remarks());
        if (remarks != null && remarks.length() > 1000) {
            throw OrgValidation.validationError("Remarks must be at most 1000 characters");
        }
        return transactionCallback.executeInTenant(tenantId, () -> {
            Map<String, Object> row = loadRow(tenantId, requestId);
            if (!"PENDING".equals(row.get("request_status"))) {
                throw invalidState("Only a pending change request can be approved");
            }
            ensureNotSelf(row, actorId);
            UUID employeeId = (UUID) row.get("employee_id");
            Employee employee = loadEmployee(employeeId);
            accessGuard.requireReadable(employee, principal);
            String field = row.get("field_name").toString();
            String column = FIELDS.get(field);
            if (column == null) {
                throw OrgValidation.validationError("Unknown change request field");
            }
            String newValue = validateValue(field, row.get("new_value").toString());
            Object jdbcValue = field.equals("dateOfBirth")
                    ? Date.valueOf(LocalDate.parse(newValue)) : newValue;
            String oldValue = currentValue(employee, field);
            jdbcTemplate.update("UPDATE polar_emp.emp_employees SET " + column
                            + " = ?, updated_by = ?, updated_at = CURRENT_TIMESTAMP,"
                            + " row_version = row_version + 1"
                            + " WHERE tenant_id = ? AND employee_id = ? AND is_deleted = FALSE",
                    jdbcValue, actorId, tenantId, employeeId);
            Map<String, Object> oldValues = new HashMap<>();
            oldValues.put(field, oldValue);
            Map<String, Object> newValues = new HashMap<>();
            newValues.put(field, newValue);
            lifecycleRepository.saveAndFlush(new EmployeeLifecycleEvent(
                    tenantId, employeeId, "PERSONAL_DETAILS", LocalDate.now(),
                    oldValues, newValues, actorId, actorId, null,
                    "Profile change request " + requestId + " approved"));
            jdbcTemplate.update("""
                    UPDATE polar_emp.emp_employee_change_requests
                    SET request_status = 'APPROVED', reviewed_by = ?, reviewed_at = CURRENT_TIMESTAMP,
                        review_remarks = ?, updated_by = ?, updated_at = CURRENT_TIMESTAMP,
                        row_version = row_version + 1
                    WHERE tenant_id = ? AND change_request_id = ?
                    """, actorId, remarks, actorId, tenantId, requestId);
            auditService.record("EMPLOYEE_CHANGE_REQUEST_APPROVED", "EMPLOYEE_CHANGE_REQUEST",
                    requestId, Map.of("employeeId", employeeId.toString(), "fieldName", field));
            workflowNotifier.notifyEmployeeManagerHr(tenantId, employeeId,
                    "EMPLOYEE_CHANGE_REQUEST_APPROVED", "EMPLOYEE_CHANGE_REQUEST", requestId,
                    "/dashboard/my-profile",
                    Map.of("employeeName", fullName(employee), "fieldName", field));
            return loadResponse(tenantId, requestId);
        });
    }

    public ChangeRequestResponse reject(
            UUID requestId, ChangeRequestDecision decision, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        String remarks = trimToNull(decision == null ? null : decision.remarks());
        if (remarks != null && remarks.length() > 1000) {
            throw OrgValidation.validationError("Remarks must be at most 1000 characters");
        }
        return transactionCallback.executeInTenant(tenantId, () -> {
            Map<String, Object> row = loadRow(tenantId, requestId);
            if (!"PENDING".equals(row.get("request_status"))) {
                throw invalidState("Only a pending change request can be rejected");
            }
            ensureNotSelf(row, actorId);
            UUID employeeId = (UUID) row.get("employee_id");
            Employee employee = loadEmployee(employeeId);
            accessGuard.requireReadable(employee, principal);
            jdbcTemplate.update("""
                    UPDATE polar_emp.emp_employee_change_requests
                    SET request_status = 'REJECTED', reviewed_by = ?, reviewed_at = CURRENT_TIMESTAMP,
                        review_remarks = ?, updated_by = ?, updated_at = CURRENT_TIMESTAMP,
                        row_version = row_version + 1
                    WHERE tenant_id = ? AND change_request_id = ?
                    """, actorId, remarks, actorId, tenantId, requestId);
            String field = row.get("field_name").toString();
            auditService.record("EMPLOYEE_CHANGE_REQUEST_REJECTED", "EMPLOYEE_CHANGE_REQUEST",
                    requestId, Map.of("employeeId", employeeId.toString(), "fieldName", field));
            workflowNotifier.notifyEmployeeManagerHr(tenantId, employeeId,
                    "EMPLOYEE_CHANGE_REQUEST_REJECTED", "EMPLOYEE_CHANGE_REQUEST", requestId,
                    "/dashboard/my-profile",
                    Map.of("employeeName", fullName(employee), "fieldName", field,
                            "reason", remarks == null ? "" : remarks));
            return loadResponse(tenantId, requestId);
        });
    }

    public ChangeRequestResponse cancel(UUID requestId, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        return transactionCallback.executeInTenant(tenantId, () -> {
            Map<String, Object> row = loadRow(tenantId, requestId);
            if (!"PENDING".equals(row.get("request_status"))) {
                throw invalidState("Only a pending change request can be cancelled");
            }
            if (!actorId.equals(row.get("requested_by"))
                    && !hasPermission(principal, "EMPLOYEE_WRITE")) {
                throw new BusinessException(HttpStatus.FORBIDDEN, "FORBIDDEN",
                        "Only the requester can cancel this change request");
            }
            jdbcTemplate.update("""
                    UPDATE polar_emp.emp_employee_change_requests
                    SET request_status = 'CANCELLED', updated_by = ?,
                        updated_at = CURRENT_TIMESTAMP, row_version = row_version + 1
                    WHERE tenant_id = ? AND change_request_id = ?
                    """, actorId, tenantId, requestId);
            auditService.record("EMPLOYEE_CHANGE_REQUEST_CANCELLED", "EMPLOYEE_CHANGE_REQUEST",
                    requestId, Map.of("employeeId", row.get("employee_id").toString()));
            return loadResponse(tenantId, requestId);
        });
    }

    private void ensureNotSelf(Map<String, Object> row, UUID actorId) {
        if (actorId.equals(row.get("requested_by"))) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "SELF_APPROVAL_FORBIDDEN",
                    "You cannot review your own change request");
        }
    }

    private Map<String, Object> loadRow(UUID tenantId, UUID requestId) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList("""
                SELECT change_request_id, employee_id, requested_by, field_name, new_value,
                       request_status
                FROM polar_emp.emp_employee_change_requests
                WHERE tenant_id = ? AND change_request_id = ? AND is_deleted = FALSE
                """, tenantId, requestId);
        if (rows.isEmpty()) {
            throw OrgValidation.notFound("Employee change request");
        }
        return rows.get(0);
    }

    private ChangeRequestResponse loadResponse(UUID tenantId, UUID requestId) {
        List<ChangeRequestResponse> rows = queryResponses("""
                SELECT r.change_request_id, r.employee_id, e.employee_code, e.first_name, e.last_name,
                       r.requested_by, r.field_name, r.old_value, r.new_value, r.reason,
                       r.supporting_document_id, r.request_status, r.reviewed_by, r.reviewed_at,
                       r.review_remarks, r.created_at, r.updated_at
                FROM polar_emp.emp_employee_change_requests r
                JOIN polar_emp.emp_employees e
                  ON e.tenant_id = r.tenant_id AND e.employee_id = r.employee_id
                WHERE r.tenant_id = ? AND r.change_request_id = ?
                """, tenantId, requestId);
        return rows.get(0);
    }

    private List<ChangeRequestResponse> queryResponses(String sql, Object... args) {
        return jdbcTemplate.query(sql, (rs, rowNum) -> {
            Timestamp reviewedAt = rs.getTimestamp("reviewed_at");
            Timestamp createdAt = rs.getTimestamp("created_at");
            Timestamp updatedAt = rs.getTimestamp("updated_at");
            return new ChangeRequestResponse(
                    rs.getObject("change_request_id", UUID.class),
                    rs.getObject("employee_id", UUID.class),
                    rs.getString("employee_code"),
                    (rs.getString("first_name") + " " + rs.getString("last_name")).trim(),
                    rs.getObject("requested_by", UUID.class),
                    rs.getString("field_name"),
                    rs.getString("old_value"),
                    rs.getString("new_value"),
                    rs.getString("reason"),
                    rs.getObject("supporting_document_id", UUID.class),
                    rs.getString("request_status"),
                    rs.getObject("reviewed_by", UUID.class),
                    reviewedAt == null ? null : reviewedAt.toInstant(),
                    rs.getString("review_remarks"),
                    createdAt == null ? null : createdAt.toInstant(),
                    updatedAt == null ? null : updatedAt.toInstant());
        }, args);
    }

    private String currentValue(Employee employee, String field) {
        Object value = switch (field) {
            case "firstName" -> employee.getFirstName();
            case "lastName" -> employee.getLastName();
            case "personalEmail" -> employee.getPersonalEmail();
            case "contactNumber" -> employee.getContactNumber();
            case "qualification" -> employee.getQualification();
            case "dateOfBirth" -> employee.getDateOfBirth();
            case "profilePhotoUrl" -> employee.getProfilePhotoUrl();
            default -> null;
        };
        return value == null ? null : value.toString();
    }

    private String normalizeField(String value) {
        String field = value == null ? "" : value.trim();
        String matched = FIELDS.keySet().stream()
                .filter(key -> key.equalsIgnoreCase(field))
                .findFirst()
                .orElse(null);
        if (matched == null) {
            throw OrgValidation.validationError("Unsupported change request field");
        }
        return matched;
    }

    private String validateValue(String field, String raw) {
        String value = raw == null ? "" : raw.trim();
        if (value.isEmpty()) {
            throw OrgValidation.validationError("New value is required");
        }
        switch (field) {
            case "firstName", "lastName" -> {
                if (value.length() > 100) {
                    throw OrgValidation.validationError("Name must be at most 100 characters");
                }
            }
            case "personalEmail" -> {
                value = value.toLowerCase(Locale.ROOT);
                if (value.length() > 255 || !EMAIL.matcher(value).matches()) {
                    throw OrgValidation.validationError("Personal email is invalid");
                }
            }
            case "contactNumber" -> {
                if (value.length() > 30) {
                    throw OrgValidation.validationError("Contact number is too long");
                }
            }
            case "qualification" -> {
                if (value.length() > 200) {
                    throw OrgValidation.validationError("Qualification must be at most 200 characters");
                }
            }
            case "dateOfBirth" -> {
                try {
                    LocalDate date = LocalDate.parse(value);
                    if (date.isAfter(LocalDate.now())) {
                        throw OrgValidation.validationError("Date of birth cannot be in the future");
                    }
                } catch (DateTimeParseException exception) {
                    throw OrgValidation.validationError("Date of birth must use YYYY-MM-DD");
                }
            }
            case "profilePhotoUrl" -> {
                if (value.length() > 500) {
                    throw OrgValidation.validationError("Profile photo URL is too long");
                }
            }
            default -> throw OrgValidation.validationError("Unsupported change request field");
        }
        return value;
    }

    private String normalizeStatusFilter(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String status = value.trim().toUpperCase(Locale.ROOT);
        if (!List.of("PENDING", "APPROVED", "REJECTED", "CANCELLED").contains(status)) {
            throw OrgValidation.validationError("Unknown change request status filter");
        }
        return status;
    }

    private BusinessException invalidState(String message) {
        return new BusinessException(HttpStatus.CONFLICT, "CHANGE_REQUEST_INVALID_STATE", message);
    }

    private Employee loadEmployee(UUID employeeId) {
        return employeeRepository.findActiveById(employeeId)
                .orElseThrow(() -> OrgValidation.notFound("Employee"));
    }

    private boolean hasPermission(AuthenticatedUser principal, String permission) {
        return principal != null && principal.permissions() != null
                && principal.permissions().contains(permission);
    }

    private String fullName(Employee employee) {
        return ((employee.getFirstName() == null ? "" : employee.getFirstName()) + " "
                + (employee.getLastName() == null ? "" : employee.getLastName())).trim();
    }

    private String trimToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
