package com.polar.hrms.emp.service;

import com.polar.hrms.audit.service.AuditService;
import com.polar.hrms.common.audit.AuditActor;
import com.polar.hrms.emp.dto.LetterDtos.GenerateLetterRequest;
import com.polar.hrms.emp.dto.LetterDtos.LetterResponse;
import com.polar.hrms.emp.dto.LetterDtos.LetterTemplateRequest;
import com.polar.hrms.emp.dto.LetterDtos.LetterTemplateResponse;
import com.polar.hrms.emp.entity.Employee;
import com.polar.hrms.emp.repository.EmployeeRepository;
import com.polar.hrms.exception.BusinessException;
import com.polar.hrms.notif.service.WorkflowNotifier;
import com.polar.hrms.org.validation.OrgValidation;
import com.polar.hrms.security.AuthenticatedUser;
import com.polar.hrms.storage.FileStorageService;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * GAP-M4-06: tenant letter templates, PDF generation and internal acknowledgement.
 */
@Service
public class LetterService {

    private static final Set<String> ALLOWED_FIELDS = Set.of(
            "employeeName", "employeeCode", "officialEmail", "designation",
            "department", "dateOfJoining", "companyName", "issueDate");
    private static final Set<String> LETTER_TYPES =
            Set.of("OFFER", "EXPERIENCE", "RELIEVING", "GENERAL");
    private static final Pattern PLACEHOLDER = Pattern.compile("\\{\\{\\s*([a-zA-Z0-9_]+)\\s*\\}\\}");

    private final JdbcTemplate jdbcTemplate;
    private final EmployeeRepository employeeRepository;
    private final EmployeeAccessGuard accessGuard;
    private final TenantAwareTransactionCallback transactionCallback;
    private final AuditActor auditActor;
    private final AuditService auditService;
    private final WorkflowNotifier workflowNotifier;
    private final FileStorageService fileStorageService;

    public LetterService(
            JdbcTemplate jdbcTemplate,
            EmployeeRepository employeeRepository,
            EmployeeAccessGuard accessGuard,
            TenantAwareTransactionCallback transactionCallback,
            AuditActor auditActor,
            AuditService auditService,
            WorkflowNotifier workflowNotifier,
            FileStorageService fileStorageService) {
        this.jdbcTemplate = jdbcTemplate;
        this.employeeRepository = employeeRepository;
        this.accessGuard = accessGuard;
        this.transactionCallback = transactionCallback;
        this.auditActor = auditActor;
        this.auditService = auditService;
        this.workflowNotifier = workflowNotifier;
        this.fileStorageService = fileStorageService;
    }

    public List<LetterTemplateResponse> listTemplates(AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        return transactionCallback.executeInTenant(tenantId, () -> jdbcTemplate.query("""
                SELECT template_id, name, letter_type, subject, body_template, is_active,
                       created_at, updated_at
                FROM polar_emp.emp_letter_templates
                WHERE tenant_id = ? AND is_deleted = FALSE
                ORDER BY name
                """, (rs, rowNum) -> mapTemplate(rs), tenantId));
    }

    public LetterTemplateResponse createTemplate(
            LetterTemplateRequest request, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        String name = request.name().trim();
        String type = normalizeType(request.letterType());
        validateMergeFields(request.bodyTemplate());
        validateMergeFields(request.subject());
        return transactionCallback.executeInTenant(tenantId, () -> {
            Integer duplicate = jdbcTemplate.queryForObject("""
                    SELECT count(*) FROM polar_emp.emp_letter_templates
                    WHERE tenant_id = ? AND lower(name) = lower(?) AND is_deleted = FALSE
                    """, Integer.class, tenantId, name);
            if (duplicate != null && duplicate > 0) {
                throw new BusinessException(HttpStatus.CONFLICT, "LETTER_TEMPLATE_EXISTS",
                        "A letter template with this name already exists");
            }
            UUID templateId = UUID.randomUUID();
            boolean active = request.active() == null || request.active();
            jdbcTemplate.update("""
                    INSERT INTO polar_emp.emp_letter_templates
                        (template_id, tenant_id, name, letter_type, subject, body_template,
                         is_active, status, created_by, updated_by)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """, templateId, tenantId, name, type, request.subject().trim(),
                    request.bodyTemplate(), active, active ? 1 : 0, actorId, actorId);
            auditService.record("LETTER_TEMPLATE_CREATED", "LETTER_TEMPLATE", templateId,
                    Map.of("letterType", type));
            return loadTemplate(tenantId, templateId);
        });
    }

    public LetterTemplateResponse updateTemplate(
            UUID templateId, LetterTemplateRequest request, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        String name = request.name().trim();
        String type = normalizeType(request.letterType());
        validateMergeFields(request.bodyTemplate());
        validateMergeFields(request.subject());
        boolean active = request.active() == null || request.active();
        return transactionCallback.executeInTenant(tenantId, () -> {
            Integer duplicate = jdbcTemplate.queryForObject("""
                    SELECT count(*) FROM polar_emp.emp_letter_templates
                    WHERE tenant_id = ? AND lower(name) = lower(?) AND is_deleted = FALSE
                      AND template_id <> ?
                    """, Integer.class, tenantId, name, templateId);
            if (duplicate != null && duplicate > 0) {
                throw new BusinessException(HttpStatus.CONFLICT, "LETTER_TEMPLATE_EXISTS",
                        "A letter template with this name already exists");
            }
            int updated = jdbcTemplate.update("""
                    UPDATE polar_emp.emp_letter_templates
                    SET name = ?, letter_type = ?, subject = ?, body_template = ?,
                        is_active = ?, status = ?, updated_by = ?, updated_at = CURRENT_TIMESTAMP,
                        row_version = row_version + 1
                    WHERE tenant_id = ? AND template_id = ? AND is_deleted = FALSE
                    """, name, type, request.subject().trim(), request.bodyTemplate(),
                    active, active ? 1 : 0, actorId, tenantId, templateId);
            if (updated == 0) {
                throw OrgValidation.notFound("Letter template");
            }
            auditService.record("LETTER_TEMPLATE_UPDATED", "LETTER_TEMPLATE", templateId,
                    Map.of("letterType", type));
            return loadTemplate(tenantId, templateId);
        });
    }

    public void deleteTemplate(UUID templateId, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        transactionCallback.executeInTenant(tenantId, () -> {
            int updated = jdbcTemplate.update("""
                    UPDATE polar_emp.emp_letter_templates
                    SET is_deleted = TRUE, is_active = FALSE, status = 0,
                        deleted_by = ?, deleted_at = CURRENT_TIMESTAMP,
                        updated_by = ?, updated_at = CURRENT_TIMESTAMP,
                        row_version = row_version + 1
                    WHERE tenant_id = ? AND template_id = ? AND is_deleted = FALSE
                    """, actorId, actorId, tenantId, templateId);
            if (updated == 0) {
                throw OrgValidation.notFound("Letter template");
            }
            auditService.record("LETTER_TEMPLATE_DELETED", "LETTER_TEMPLATE", templateId, Map.of());
            return null;
        });
    }

    public List<LetterResponse> listForEmployee(
            UUID employeeId, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        return transactionCallback.executeInTenant(tenantId, () -> {
            Employee employee = loadEmployee(employeeId);
            accessGuard.requireReadable(employee, principal);
            return queryLetters(tenantId, employeeId);
        });
    }

    public LetterResponse generate(
            UUID employeeId, GenerateLetterRequest request, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        return transactionCallback.executeInTenant(tenantId, () -> {
            Employee employee = loadEmployee(employeeId);
            Map<String, Object> template = loadTemplateRow(tenantId, request.templateId());
            if (!Boolean.TRUE.equals(template.get("is_active"))) {
                throw invalidState("Letter template is inactive");
            }
            String bodyTemplate = template.get("body_template").toString();
            validateMergeFields(bodyTemplate);
            Map<String, String> mergeValues = mergeValues(tenantId, employee);
            String renderedBody = render(bodyTemplate, mergeValues);
            String title = request.title() == null || request.title().isBlank()
                    ? template.get("name").toString() : request.title().trim();
            if (title.length() > 200) {
                throw OrgValidation.validationError("Letter title must be at most 200 characters");
            }
            String letterType = template.get("letter_type").toString();
            byte[] pdf = SimplePdfGenerator.fromText(title + "\n\n" + renderedBody);
            UUID letterId = UUID.randomUUID();
            UUID documentId = UUID.randomUUID();
            UUID fileId = UUID.randomUUID();
            String storageKey = fileStorageService.store(tenantId, pdf);
            try {
                jdbcTemplate.update("""
                        INSERT INTO polar_emp.emp_employee_documents
                            (employee_document_id, tenant_id, employee_id, document_type,
                             document_name, document_url, created_by, updated_by)
                        VALUES (?, ?, ?, 'LETTER', ?, ?, ?, ?)
                        """, documentId, tenantId, employeeId, title,
                        "/api/v1/employees/" + employeeId + "/letters/" + letterId + "/file",
                        actorId, actorId);
                jdbcTemplate.update("""
                        INSERT INTO polar_sys.sys_files
                            (file_id, tenant_id, owner_type, owner_id, original_filename,
                             content_type, size_bytes, sha256, storage_key, created_by, updated_by)
                        VALUES (?, ?, 'EMPLOYEE_DOCUMENT', ?, ?, 'application/pdf', ?, ?, ?, ?, ?)
                        """, fileId, tenantId, documentId, sanitizeFilename(title),
                        (long) pdf.length, FileStorageService.sha256(pdf), storageKey,
                        actorId, actorId);
                jdbcTemplate.update("""
                        INSERT INTO polar_emp.emp_employee_letters
                            (letter_id, tenant_id, employee_id, template_id, title, letter_type,
                             rendered_body, status, generated_by, generated_at,
                             employee_document_id, file_id, created_by, updated_by)
                        VALUES (?, ?, ?, ?, ?, ?, ?, 'GENERATED', ?, CURRENT_TIMESTAMP, ?, ?, ?, ?)
                        """, letterId, tenantId, employeeId, request.templateId(), title,
                        letterType, renderedBody, actorId, documentId, fileId, actorId, actorId);
            } catch (RuntimeException exception) {
                fileStorageService.deleteQuietly(storageKey);
                throw exception;
            }
            auditService.record("LETTER_GENERATED", "EMPLOYEE_LETTER", letterId,
                    Map.of("employeeId", employeeId.toString(), "letterType", letterType));
            return loadLetter(tenantId, employeeId, letterId);
        });
    }

    public LetterResponse send(UUID employeeId, UUID letterId, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        return transactionCallback.executeInTenant(tenantId, () -> {
            Employee employee = loadEmployee(employeeId);
            Map<String, Object> letter = loadLetterRow(tenantId, employeeId, letterId);
            if (!"GENERATED".equals(letter.get("status"))) {
                throw invalidState("Only a generated letter can be sent");
            }
            jdbcTemplate.update("""
                    UPDATE polar_emp.emp_employee_letters
                    SET status = 'SENT', sent_at = CURRENT_TIMESTAMP, updated_by = ?,
                        updated_at = CURRENT_TIMESTAMP, row_version = row_version + 1
                    WHERE tenant_id = ? AND employee_id = ? AND letter_id = ?
                    """, actorId, tenantId, employeeId, letterId);
            auditService.record("LETTER_SENT", "EMPLOYEE_LETTER", letterId,
                    Map.of("employeeId", employeeId.toString()));
            String title = letter.get("title").toString();
            workflowNotifier.notifyEmployee(tenantId, employeeId,
                    "LETTER_SENT", "EMPLOYEE_LETTER", letterId,
                    "/dashboard/my-profile",
                    Map.of("letterTitle", title, "employeeName", fullName(employee)));
            return loadLetter(tenantId, employeeId, letterId);
        });
    }

    public LetterResponse acknowledge(
            UUID employeeId, UUID letterId, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        return transactionCallback.executeInTenant(tenantId, () -> {
            Employee employee = loadEmployee(employeeId);
            boolean self = actorId.equals(employee.getTenantUserId())
                    || (principal != null && principal.email() != null
                    && principal.email().equalsIgnoreCase(employee.getOfficialEmail()));
            if (!self) {
                throw new BusinessException(HttpStatus.FORBIDDEN, "FORBIDDEN",
                        "You can acknowledge only your own letter");
            }
            Map<String, Object> letter = loadLetterRow(tenantId, employeeId, letterId);
            if (!"SENT".equals(letter.get("status"))) {
                throw invalidState("Only a sent letter can be acknowledged");
            }
            jdbcTemplate.update("""
                    UPDATE polar_emp.emp_employee_letters
                    SET status = 'ACKNOWLEDGED', acknowledged_by = ?,
                        acknowledged_at = CURRENT_TIMESTAMP, updated_by = ?,
                        updated_at = CURRENT_TIMESTAMP, row_version = row_version + 1
                    WHERE tenant_id = ? AND employee_id = ? AND letter_id = ?
                    """, actorId, actorId, tenantId, employeeId, letterId);
            auditService.record("LETTER_ACKNOWLEDGED", "EMPLOYEE_LETTER", letterId,
                    Map.of("employeeId", employeeId.toString()));
            workflowNotifier.notifyHrAndAdmins(tenantId, "LETTER_ACKNOWLEDGED",
                    "EMPLOYEE_LETTER", letterId,
                    "/dashboard/employees/" + employeeId + "?tab=letters",
                    Map.of("employeeName", fullName(employee),
                            "letterTitle", letter.get("title").toString()));
            return loadLetter(tenantId, employeeId, letterId);
        });
    }

    public Download download(UUID employeeId, UUID letterId, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        return transactionCallback.executeInTenant(tenantId, () -> {
            Employee employee = loadEmployee(employeeId);
            accessGuard.requireReadable(employee, principal);
            Map<String, Object> letter = loadLetterRow(tenantId, employeeId, letterId);
            UUID documentId = (UUID) letter.get("employee_document_id");
            List<Map<String, Object>> files = jdbcTemplate.queryForList("""
                    SELECT sf.storage_key, sf.original_filename, sf.content_type
                    FROM polar_sys.sys_files sf
                    WHERE sf.tenant_id = ? AND sf.owner_type = 'EMPLOYEE_DOCUMENT'
                      AND sf.owner_id = ? AND sf.is_deleted = FALSE
                    ORDER BY sf.created_at DESC LIMIT 1
                    """, tenantId, documentId);
            if (files.isEmpty()) {
                throw new BusinessException(HttpStatus.NOT_FOUND, "LETTER_FILE_NOT_FOUND",
                        "The letter file was not found");
            }
            Map<String, Object> file = files.get(0);
            return new Download(
                    file.get("original_filename").toString(),
                    file.get("content_type").toString(),
                    fileStorageService.read(file.get("storage_key").toString()));
        });
    }

    private List<LetterResponse> queryLetters(UUID tenantId, UUID employeeId) {
        return jdbcTemplate.query("""
                SELECT letter_id, employee_id, template_id, title, letter_type, rendered_body,
                       status, generated_by, generated_at, sent_at, acknowledged_by,
                       acknowledged_at, employee_document_id, file_id
                FROM polar_emp.emp_employee_letters
                WHERE tenant_id = ? AND employee_id = ?
                ORDER BY generated_at DESC
                """, (rs, rowNum) -> mapLetter(rs), tenantId, employeeId);
    }

    private Map<String, Object> loadLetterRow(UUID tenantId, UUID employeeId, UUID letterId) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList("""
                SELECT letter_id, title, status, employee_document_id, file_id
                FROM polar_emp.emp_employee_letters
                WHERE tenant_id = ? AND employee_id = ? AND letter_id = ?
                """, tenantId, employeeId, letterId);
        if (rows.isEmpty()) {
            throw OrgValidation.notFound("Employee letter");
        }
        return rows.get(0);
    }

    private LetterResponse loadLetter(UUID tenantId, UUID employeeId, UUID letterId) {
        return jdbcTemplate.queryForObject("""
                SELECT letter_id, employee_id, template_id, title, letter_type, rendered_body,
                       status, generated_by, generated_at, sent_at, acknowledged_by,
                       acknowledged_at, employee_document_id, file_id
                FROM polar_emp.emp_employee_letters
                WHERE tenant_id = ? AND employee_id = ? AND letter_id = ?
                """, (rs, rowNum) -> mapLetter(rs), tenantId, employeeId, letterId);
    }

    private LetterResponse mapLetter(java.sql.ResultSet rs) throws java.sql.SQLException {
        UUID letterId = rs.getObject("letter_id", UUID.class);
        UUID employeeId = rs.getObject("employee_id", UUID.class);
        Timestamp generatedAt = rs.getTimestamp("generated_at");
        Timestamp sentAt = rs.getTimestamp("sent_at");
        Timestamp acknowledgedAt = rs.getTimestamp("acknowledged_at");
        return new LetterResponse(
                letterId,
                employeeId,
                rs.getObject("template_id", UUID.class),
                rs.getString("title"),
                rs.getString("letter_type"),
                rs.getString("rendered_body"),
                rs.getString("status"),
                rs.getObject("generated_by", UUID.class),
                generatedAt == null ? null : generatedAt.toInstant(),
                sentAt == null ? null : sentAt.toInstant(),
                rs.getObject("acknowledged_by", UUID.class),
                acknowledgedAt == null ? null : acknowledgedAt.toInstant(),
                rs.getObject("employee_document_id", UUID.class),
                rs.getObject("file_id", UUID.class),
                "/api/v1/employees/" + employeeId + "/letters/" + letterId + "/file");
    }

    private Map<String, Object> loadTemplateRow(UUID tenantId, UUID templateId) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList("""
                SELECT template_id, name, letter_type, subject, body_template, is_active
                FROM polar_emp.emp_letter_templates
                WHERE tenant_id = ? AND template_id = ? AND is_deleted = FALSE
                """, tenantId, templateId);
        if (rows.isEmpty()) {
            throw OrgValidation.notFound("Letter template");
        }
        return rows.get(0);
    }

    private LetterTemplateResponse loadTemplate(UUID tenantId, UUID templateId) {
        return jdbcTemplate.queryForObject("""
                SELECT template_id, name, letter_type, subject, body_template, is_active,
                       created_at, updated_at
                FROM polar_emp.emp_letter_templates
                WHERE tenant_id = ? AND template_id = ?
                """, (rs, rowNum) -> mapTemplate(rs), tenantId, templateId);
    }

    private LetterTemplateResponse mapTemplate(java.sql.ResultSet rs) throws java.sql.SQLException {
        Timestamp created = rs.getTimestamp("created_at");
        Timestamp updated = rs.getTimestamp("updated_at");
        return new LetterTemplateResponse(
                rs.getObject("template_id", UUID.class),
                rs.getString("name"),
                rs.getString("letter_type"),
                rs.getString("subject"),
                rs.getString("body_template"),
                rs.getBoolean("is_active"),
                created == null ? null : created.toInstant(),
                updated == null ? null : updated.toInstant());
    }

    private Map<String, String> mergeValues(UUID tenantId, Employee employee) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList("""
                SELECT e.first_name, e.middle_name, e.last_name, e.employee_code,
                       e.official_email, e.date_of_joining,
                       d.designation_name, dep.department_name, op.legal_name
                FROM polar_emp.emp_employees e
                LEFT JOIN polar_org.org_designations d
                  ON d.designation_id = e.designation_id AND d.tenant_id = e.tenant_id
                LEFT JOIN polar_org.org_departments dep
                  ON dep.department_id = e.department_id AND dep.tenant_id = e.tenant_id
                LEFT JOIN polar_org.org_organization_profiles op
                  ON op.tenant_id = e.tenant_id AND op.is_deleted = FALSE
                WHERE e.tenant_id = ? AND e.employee_id = ? AND e.is_deleted = FALSE
                """, tenantId, employee.getEmployeeId());
        Map<String, Object> row = rows.isEmpty() ? Map.of() : rows.get(0);
        Map<String, String> values = new LinkedHashMap<>();
        values.put("employeeName", fullName(employee));
        values.put("employeeCode", nullable(row.get("employee_code")));
        values.put("officialEmail", nullable(row.get("official_email")));
        values.put("designation", nullable(row.get("designation_name")));
        values.put("department", nullable(row.get("department_name")));
        values.put("dateOfJoining", nullable(row.get("date_of_joining")));
        values.put("companyName", row.get("legal_name") == null ? "" : row.get("legal_name").toString());
        values.put("issueDate", LocalDate.now().toString());
        return values;
    }

    private String render(String template, Map<String, String> values) {
        Matcher matcher = PLACEHOLDER.matcher(template);
        StringBuilder output = new StringBuilder();
        while (matcher.find()) {
            String replacement = values.getOrDefault(matcher.group(1), "");
            matcher.appendReplacement(output, Matcher.quoteReplacement(replacement));
        }
        matcher.appendTail(output);
        return output.toString();
    }

    private void validateMergeFields(String template) {
        if (template == null) {
            return;
        }
        Matcher matcher = PLACEHOLDER.matcher(template);
        while (matcher.find()) {
            if (!ALLOWED_FIELDS.contains(matcher.group(1))) {
                throw new BusinessException(HttpStatus.BAD_REQUEST, "LETTER_MERGE_FIELD_UNKNOWN",
                        "Unknown letter merge field: " + matcher.group(1));
            }
        }
    }

    private String normalizeType(String value) {
        String type = value == null ? "" : value.trim().toUpperCase(Locale.ROOT);
        if (!LETTER_TYPES.contains(type)) {
            throw OrgValidation.validationError("Letter type must be OFFER, EXPERIENCE, RELIEVING or GENERAL");
        }
        return type;
    }

    private BusinessException invalidState(String message) {
        return new BusinessException(HttpStatus.CONFLICT, "LETTER_INVALID_STATE", message);
    }

    private Employee loadEmployee(UUID employeeId) {
        return employeeRepository.findActiveById(employeeId)
                .orElseThrow(() -> OrgValidation.notFound("Employee"));
    }

    private String fullName(Employee employee) {
        StringBuilder name = new StringBuilder();
        for (String part : new String[]{employee.getFirstName(), employee.getMiddleName(),
                employee.getLastName()}) {
            if (part != null && !part.isBlank()) {
                if (!name.isEmpty()) {
                    name.append(' ');
                }
                name.append(part);
            }
        }
        return name.toString();
    }

    private String nullable(Object value) {
        return value == null ? "" : value.toString();
    }

    private String sanitizeFilename(String title) {
        String name = title.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", " ").trim();
        if (name.isEmpty()) {
            name = "letter";
        }
        return (name.length() > 180 ? name.substring(0, 180) : name) + ".pdf";
    }

    public record Download(String filename, String contentType, byte[] bytes) {
    }
}
