package com.polar.hrms.privacy.service;

import com.polar.hrms.audit.service.AuditService;
import com.polar.hrms.common.audit.AuditActor;
import com.polar.hrms.emp.entity.Employee;
import com.polar.hrms.emp.repository.EmployeeRepository;
import com.polar.hrms.exception.BusinessException;
import com.polar.hrms.privacy.dto.PersonalDataExportDtos.PersonalDataExportDownload;
import com.polar.hrms.privacy.dto.PersonalDataExportDtos.PersonalDataExportListResponse;
import com.polar.hrms.privacy.dto.PersonalDataExportDtos.PersonalDataExportResponse;
import com.polar.hrms.privacy.entity.PersonalDataExport;
import com.polar.hrms.privacy.repository.PersonalDataExportRepository;
import com.polar.hrms.security.AuthenticatedUser;
import com.polar.hrms.security.AuthorityChecker;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * GAP-M10-02: personal-data access/export package for an employee.
 *
 * <p>Builds one read-only snapshot inside the tenant transaction with per-section
 * row caps. Sensitive bank/statutory sections carry only masked values and are
 * omitted for HR callers without the matching read permission; the employee
 * (self) always receives their own masked sections. Every requested, completed
 * and downloaded export is audited, and the artefact expires after 24 hours.</p>
 */
@Service
public class PersonalDataExportService {

    public static final int ROW_CAP = 500;
    public static final int AUDIT_ROW_CAP = 200;
    public static final long EXPIRY_HOURS = 24;

    private final JdbcTemplate jdbcTemplate;
    private final TenantAwareTransactionCallback transactionCallback;
    private final EmployeeRepository employeeRepository;
    private final PersonalDataExportRepository exportRepository;
    private final AuditActor auditActor;
    private final AuditService auditService;
    private final AuthorityChecker authorityChecker;
    private final JsonMapper objectMapper;

    public PersonalDataExportService(
            JdbcTemplate jdbcTemplate,
            TenantAwareTransactionCallback transactionCallback,
            EmployeeRepository employeeRepository,
            PersonalDataExportRepository exportRepository,
            AuditActor auditActor,
            AuditService auditService,
            AuthorityChecker authorityChecker,
            JsonMapper objectMapper) {
        this.jdbcTemplate = jdbcTemplate;
        this.transactionCallback = transactionCallback;
        this.employeeRepository = employeeRepository;
        this.exportRepository = exportRepository;
        this.auditActor = auditActor;
        this.auditService = auditService;
        this.authorityChecker = authorityChecker;
        this.objectMapper = objectMapper;
    }

    public PersonalDataExportResponse createSelfExport(
            AuthenticatedUser principal, String requestedFormat) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        String format = normalizeFormat(requestedFormat);
        return transactionCallback.executeInTenant(tenantId, () -> {
            UUID employeeId = employeeRepository.findActiveByTenantUserId(actorId)
                    .map(Employee::getEmployeeId)
                    .orElseThrow(() -> new BusinessException(
                            HttpStatus.NOT_FOUND,
                            "EMPLOYEE_NOT_FOUND",
                            "No employee profile is linked to your account"));
            return createExport(tenantId, employeeId, actorId, true, format);
        });
    }

    public PersonalDataExportResponse createEmployeeExport(
            UUID employeeId, AuthenticatedUser principal, String requestedFormat) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        String format = normalizeFormat(requestedFormat);
        return transactionCallback.executeInTenant(tenantId, () -> {
            employeeRepository.findActiveById(employeeId)
                    .orElseThrow(() -> new BusinessException(
                            HttpStatus.NOT_FOUND,
                            "EMPLOYEE_NOT_FOUND",
                            "Employee not found"));
            return createExport(tenantId, employeeId, actorId, false, format);
        });
    }

    public PersonalDataExportListResponse listSelfExports(AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        Instant now = Instant.now();
        return transactionCallback.executeInTenant(tenantId, () ->
                new PersonalDataExportListResponse(exportRepository
                        .findByTenantIdAndRequestedByAndRequestedForSelfTrueAndIsDeletedFalseOrderByCreatedAtDesc(
                                tenantId, actorId)
                        .stream()
                        .map(export -> toResponse(export, now, true))
                        .toList()));
    }

    public PersonalDataExportListResponse listEmployeeExports(
            UUID employeeId, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        Instant now = Instant.now();
        return transactionCallback.executeInTenant(tenantId, () -> {
            employeeRepository.findActiveById(employeeId)
                    .orElseThrow(() -> new BusinessException(
                            HttpStatus.NOT_FOUND,
                            "EMPLOYEE_NOT_FOUND",
                            "Employee not found"));
            return new PersonalDataExportListResponse(exportRepository
                    .findByTenantIdAndEmployeeIdAndIsDeletedFalseOrderByCreatedAtDesc(
                            tenantId, employeeId)
                    .stream()
                    .map(export -> toResponse(export, now, false))
                    .toList());
        });
    }

    public PersonalDataExportResponse getSelfExport(
            UUID requestId, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        Instant now = Instant.now();
        return transactionCallback.executeInTenant(tenantId, () -> {
            PersonalDataExport export = loadExport(requestId, tenantId);
            if (!export.isRequestedForSelf() || !export.getRequestedBy().equals(actorId)) {
                throw exportNotFound();
            }
            return toResponse(export, now, true);
        });
    }

    public PersonalDataExportResponse getEmployeeExport(
            UUID employeeId, UUID requestId, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        Instant now = Instant.now();
        return transactionCallback.executeInTenant(tenantId, () -> {
            PersonalDataExport export = loadExport(requestId, tenantId);
            if (!export.getEmployeeId().equals(employeeId)) {
                throw exportNotFound();
            }
            return toResponse(export, now, false);
        });
    }

    public PersonalDataExportDownload downloadSelfExport(
            UUID requestId, String requestedFormat, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        return transactionCallback.executeInTenant(tenantId, () -> {
            PersonalDataExport export = loadExport(requestId, tenantId);
            if (!export.isRequestedForSelf() || !export.getRequestedBy().equals(actorId)) {
                throw exportNotFound();
            }
            return buildDownload(export, requestedFormat, actorId);
        });
    }

    public PersonalDataExportDownload downloadEmployeeExport(
            UUID employeeId, UUID requestId, String requestedFormat,
            AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        return transactionCallback.executeInTenant(tenantId, () -> {
            PersonalDataExport export = loadExport(requestId, tenantId);
            if (!export.getEmployeeId().equals(employeeId)) {
                throw exportNotFound();
            }
            return buildDownload(export, requestedFormat, actorId);
        });
    }

    private PersonalDataExportResponse createExport(
            UUID tenantId,
            UUID employeeId,
            UUID requestedBy,
            boolean self,
            String format) {
        Employee employee = employeeRepository.findActiveById(employeeId)
                .orElseThrow(() -> new BusinessException(
                        HttpStatus.NOT_FOUND, "EMPLOYEE_NOT_FOUND", "Employee not found"));
        UUID targetUserId = self ? requestedBy : employee.getTenantUserId();
        boolean includeBank = self || authorityChecker.has("EMPLOYEE_BANK_READ");
        boolean includeStatutory = self || authorityChecker.has("EMPLOYEE_STATUTORY_READ");

        Map<String, Object> packageData = new LinkedHashMap<>();
        Map<String, Object> metadata = new LinkedHashMap<>();
        Instant now = Instant.now();
        metadata.put("generatedAt", now.toString());
        metadata.put("tenantId", tenantId.toString());
        metadata.put("employeeId", employeeId.toString());
        metadata.put("requestedBy", requestedBy.toString());
        metadata.put("requestedForSelf", self);
        metadata.put("format", format);
        metadata.put("rowCap", ROW_CAP);
        metadata.put("auditRowCap", AUDIT_ROW_CAP);
        metadata.put("privacyNotice", currentNoticeMetadata(tenantId));
        metadata.put("sources", List.of(
                Map.of("section", "profile", "source", "polar_emp.emp_employees", "purpose", "CORE_HR"),
                Map.of("section", "addresses", "source", "polar_emp.emp_employee_addresses", "purpose", "CORE_HR"),
                Map.of("section", "contacts", "source", "polar_emp.emp_employee_contacts", "purpose", "CORE_HR"),
                Map.of("section", "education", "source", "polar_emp.emp_employee_education", "purpose", "CORE_HR"),
                Map.of("section", "family", "source", "polar_emp.emp_employee_family", "purpose", "OPTIONAL_SENSITIVE_DATA"),
                Map.of("section", "customFields", "source", "polar_emp.emp_employee_custom_values", "purpose", "CORE_HR"),
                Map.of("section", "documents", "source", "polar_emp.emp_employee_documents", "purpose", "CORE_HR"),
                Map.of("section", "documentFiles", "source", "polar_sys.sys_files", "purpose", "CORE_HR"),
                Map.of("section", "onboardingTasks", "source", "polar_emp.emp_onboarding_tasks", "purpose", "CORE_HR"),
                Map.of("section", "changeRequests", "source", "polar_emp.emp_employee_change_requests", "purpose", "CORE_HR"),
                Map.of("section", "letters", "source", "polar_emp.emp_employee_letters", "purpose", "CORE_HR"),
                Map.of("section", "attendance", "source", "polar_att.att_records", "purpose", "CORE_HR"),
                Map.of("section", "leaveRequests", "source", "polar_lev.lev_leave_requests", "purpose", "CORE_HR"),
                Map.of("section", "shifts", "source", "polar_shift.shift_assignments", "purpose", "CORE_HR"),
                Map.of("section", "bankAccounts", "source", "polar_emp.emp_employee_bank_accounts", "purpose", "OPTIONAL_SENSITIVE_DATA"),
                Map.of("section", "statutoryIds", "source", "polar_emp.emp_employee_statutory_ids", "purpose", "OPTIONAL_SENSITIVE_DATA"),
                Map.of("section", "leaveLedger", "source", "polar_lev.lev_leave_ledger", "purpose", "CORE_HR"),
                Map.of("section", "optionalHolidaySelections", "source", "polar_att.att_optional_holiday_selections", "purpose", "CORE_HR"),
                Map.of("section", "photoFiles", "source", "polar_sys.sys_files", "purpose", "CORE_HR"),
                Map.of("section", "notificationPreferences", "source", "polar_notif.notif_preferences", "purpose", "PREFERENCES"),
                Map.of("section", "sessions", "source", "polar_auth.auth_refresh_tokens", "purpose", "SECURITY"),
                Map.of("section", "reportSchedules", "source", "polar_sys.sys_report_schedules", "purpose", "CORE_HR"),
                Map.of("section", "consentRecords", "source", "polar_priv.priv_consent_records", "purpose", "CONSENT_EVIDENCE"),
                Map.of("section", "auditTrailReferences", "source", "polar_audit.audit_events", "purpose", "AUDIT")));

        Map<String, Object> sections = new LinkedHashMap<>();
        Map<String, Integer> counts = new LinkedHashMap<>();
        List<String> restrictedSections = new ArrayList<>();

        sections.put("profile", queryRows("""
                SELECT employee_id AS "employeeId", employee_code AS "employeeCode",
                       first_name AS "firstName", middle_name AS "middleName",
                       last_name AS "lastName", date_of_birth AS "dateOfBirth",
                       gender, personal_email AS "personalEmail",
                       official_email AS "officialEmail", contact_number AS "contactNumber",
                       date_of_joining AS "dateOfJoining", department_id AS "departmentId",
                       designation_id AS "designationId",
                       reporting_manager_id AS "reportingManagerId",
                       employment_type_id AS "employmentTypeId",
                       work_location_id AS "workLocationId",
                       employment_status AS "employmentStatus", qualification,
                       work_experience_years AS "workExperienceYears",
                       profile_photo_url AS "profilePhotoUrl"
                FROM polar_emp.emp_employees
                WHERE tenant_id = ? AND employee_id = ? AND is_deleted = FALSE
                LIMIT %d
                """.formatted(ROW_CAP), tenantId, employeeId));
        sections.put("addresses", queryRows("""
                SELECT address_type AS "addressType", address_line1 AS "addressLine1",
                       address_line2 AS "addressLine2", city, state,
                       pin_code AS "pinCode", country
                FROM polar_emp.emp_employee_addresses
                WHERE tenant_id = ? AND employee_id = ? AND is_deleted = FALSE
                ORDER BY created_at LIMIT %d
                """.formatted(ROW_CAP), tenantId, employeeId));
        sections.put("contacts", queryRows("""
                SELECT contact_type AS "contactType", contact_value AS "contactValue",
                       contact_name AS "contactName", relationship
                FROM polar_emp.emp_employee_contacts
                WHERE tenant_id = ? AND employee_id = ? AND is_deleted = FALSE
                ORDER BY created_at LIMIT %d
                """.formatted(ROW_CAP), tenantId, employeeId));
        sections.put("education", queryRows("""
                SELECT degree, institution, field_of_study AS "fieldOfStudy",
                       start_date AS "startDate", end_date AS "endDate",
                       grade_or_cgpa AS "gradeOrCgpa", is_highest AS "isHighest"
                FROM polar_emp.emp_employee_education
                WHERE tenant_id = ? AND employee_id = ? AND is_deleted = FALSE
                ORDER BY start_date DESC LIMIT %d
                """.formatted(ROW_CAP), tenantId, employeeId));
        sections.put("family", queryRows("""
                SELECT relation, full_name AS "fullName", date_of_birth AS "dateOfBirth",
                       is_nominee AS "isNominee", is_dependent AS "isDependent",
                       contact_number AS "contactNumber", id_type AS "idType",
                       masked_value AS "maskedIdValue", verification_status AS "verificationStatus"
                FROM polar_emp.emp_employee_family
                WHERE tenant_id = ? AND employee_id = ? AND is_deleted = FALSE
                ORDER BY created_at LIMIT %d
                """.formatted(ROW_CAP), tenantId, employeeId));
        sections.put("customFields", queryRows("""
                SELECT d.field_key AS "fieldKey", d.label, d.field_type AS "fieldType",
                       v.value
                FROM polar_emp.emp_employee_custom_values v
                JOIN polar_org.org_custom_field_definitions d
                  ON d.tenant_id = v.tenant_id
                 AND d.custom_field_id = v.custom_field_id
                WHERE v.tenant_id = ? AND v.employee_id = ? AND v.is_deleted = FALSE
                ORDER BY d.sort_order, d.field_key LIMIT %d
                """.formatted(ROW_CAP), tenantId, employeeId));
        sections.put("documents", queryRows("""
                SELECT d.employee_document_id AS "documentId", d.document_type AS "documentType",
                       d.document_name AS "documentName", d.document_url AS "documentUrl",
                       d.issued_date AS "issuedDate", d.expiry_date AS "expiryDate",
                       f.file_id AS "fileId", f.original_filename AS "fileName",
                       f.content_type AS "fileContentType", f.size_bytes AS "fileSizeBytes",
                       f.sha256 AS "fileSha256", f.created_at AS "fileUploadedAt"
                FROM polar_emp.emp_employee_documents d
                LEFT JOIN LATERAL (
                    SELECT file_id, original_filename, content_type, size_bytes, sha256, created_at
                    FROM polar_sys.sys_files sf
                    WHERE sf.tenant_id = d.tenant_id
                      AND sf.owner_type = 'EMPLOYEE_DOCUMENT'
                      AND sf.owner_id = d.employee_document_id
                      AND sf.is_deleted = FALSE
                    ORDER BY sf.created_at DESC LIMIT 1
                ) f ON TRUE
                WHERE d.tenant_id = ? AND d.employee_id = ? AND d.is_deleted = FALSE
                ORDER BY d.created_at DESC LIMIT %d
                """.formatted(ROW_CAP), tenantId, employeeId));
        sections.put("onboardingTasks", queryRows("""
                SELECT task_id AS "taskId", title, category, description,
                       owner_name AS "ownerName", due_date AS "dueDate", status,
                       completed_at AS "completedAt", remarks,
                       created_at AS "createdAt"
                FROM polar_emp.emp_onboarding_tasks
                WHERE tenant_id = ? AND employee_id = ?
                ORDER BY created_at LIMIT %d
                """.formatted(ROW_CAP), tenantId, employeeId));
        sections.put("changeRequests", queryRows("""
                SELECT change_request_id AS "changeRequestId", field_name AS "fieldName",
                       old_value AS "oldValue", new_value AS "newValue", reason,
                       request_status AS "requestStatus", reviewed_at AS "reviewedAt",
                       review_remarks AS "reviewRemarks", created_at AS "createdAt"
                FROM polar_emp.emp_employee_change_requests
                WHERE tenant_id = ? AND employee_id = ? AND is_deleted = FALSE
                ORDER BY created_at DESC LIMIT %d
                """.formatted(ROW_CAP), tenantId, employeeId));
        sections.put("letters", queryRows("""
                SELECT letter_id AS "letterId", title, letter_type AS "letterType",
                       rendered_body AS "renderedBody", status,
                       generated_at AS "generatedAt", sent_at AS "sentAt",
                       acknowledged_at AS "acknowledgedAt"
                FROM polar_emp.emp_employee_letters
                WHERE tenant_id = ? AND employee_id = ?
                ORDER BY generated_at DESC LIMIT %d
                """.formatted(ROW_CAP), tenantId, employeeId));
        sections.put("attendance", queryRows("""
                SELECT attendance_id AS "attendanceId", attendance_date AS "attendanceDate",
                       attendance_status AS "attendanceStatus", shift_code AS "shiftCode",
                       shift_name AS "shiftName", check_in_at AS "checkInAt",
                       check_out_at AS "checkOutAt", worked_minutes AS "workedMinutes",
                       late_minutes AS "lateMinutes",
                       early_departure_minutes AS "earlyDepartureMinutes", remarks
                FROM polar_att.att_records
                WHERE tenant_id = ? AND employee_id = ? AND is_deleted = FALSE
                ORDER BY attendance_date DESC LIMIT %d
                """.formatted(ROW_CAP), tenantId, employeeId));
        sections.put("leaveRequests", queryRows("""
                SELECT leave_request_id AS "leaveRequestId", leave_type_id AS "leaveTypeId",
                       start_date AS "startDate", end_date AS "endDate",
                       half_day AS "halfDay", total_days AS "totalDays", reason,
                       request_status AS "requestStatus", applied_at AS "appliedAt",
                       reviewed_at AS "reviewedAt", review_remarks AS "reviewRemarks",
                       cancelled_at AS "cancelledAt", cancellation_reason AS "cancellationReason"
                FROM polar_lev.lev_leave_requests
                WHERE tenant_id = ? AND employee_id = ? AND is_deleted = FALSE
                ORDER BY applied_at DESC LIMIT %d
                """.formatted(ROW_CAP), tenantId, employeeId));
        sections.put("shifts", queryRows("""
                SELECT a.shift_assignment_id AS "shiftAssignmentId",
                       a.effective_from AS "effectiveFrom", a.effective_to AS "effectiveTo",
                       s.shift_code AS "shiftCode", s.shift_name AS "shiftName"
                FROM polar_shift.shift_assignments a
                LEFT JOIN polar_shift.shift_shifts s
                       ON s.shift_id = a.shift_id AND s.tenant_id = a.tenant_id
                WHERE a.tenant_id = ? AND a.employee_id = ? AND a.is_deleted = FALSE
                ORDER BY a.effective_from DESC LIMIT %d
                """.formatted(ROW_CAP), tenantId, employeeId));
        sections.put("leaveLedger", queryRows("""
                SELECT leave_ledger_id AS "leaveLedgerId", leave_type_id AS "leaveTypeId",
                       balance_year AS "balanceYear", entry_type AS "entryType",
                       amount_days AS "amountDays", reference_type AS "referenceType",
                       reference_id AS "referenceId", effective_date AS "effectiveDate",
                       notes, remarks, created_at AS "createdAt"
                FROM polar_lev.lev_leave_ledger
                WHERE tenant_id = ? AND employee_id = ?
                ORDER BY effective_date DESC LIMIT %d
                """.formatted(ROW_CAP), tenantId, employeeId));
        sections.put("optionalHolidaySelections", queryRows("""
                SELECT s.selection_id AS "selectionId", s.holiday_id AS "holidayId",
                       h.holiday_name AS "holidayName", h.holiday_date AS "holidayDate",
                       h.holiday_type AS "holidayType", s.created_at AS "selectedAt"
                FROM polar_att.att_optional_holiday_selections s
                JOIN polar_att.att_holidays h
                  ON h.tenant_id = s.tenant_id AND h.holiday_id = s.holiday_id
                WHERE s.tenant_id = ? AND s.employee_id = ?
                ORDER BY h.holiday_date DESC LIMIT %d
                """.formatted(ROW_CAP), tenantId, employeeId));
        sections.put("photoFiles", queryRows("""
                SELECT file_id AS "fileId", original_filename AS "fileName",
                       content_type AS "fileContentType", size_bytes AS "fileSizeBytes",
                       sha256 AS "fileSha256", created_at AS "fileUploadedAt"
                FROM polar_sys.sys_files
                WHERE tenant_id = ? AND owner_type = 'EMPLOYEE_PHOTO'
                  AND owner_id = ? AND is_deleted = FALSE
                ORDER BY created_at DESC LIMIT %d
                """.formatted(ROW_CAP), tenantId, employeeId));

        if (includeBank) {
            sections.put("bankAccounts", queryRows("""
                    SELECT bank_account_id AS "bankAccountId",
                           account_holder_name AS "accountHolderName",
                           account_number_masked AS "maskedAccountNumber",
                           ifsc, bank_name AS "bankName", branch,
                           account_type AS "accountType", is_primary AS "primary",
                           is_verified AS "verified"
                    FROM polar_emp.emp_employee_bank_accounts
                    WHERE tenant_id = ? AND employee_id = ? AND is_deleted = FALSE
                    ORDER BY created_at LIMIT %d
                    """.formatted(ROW_CAP), tenantId, employeeId));
        } else {
            restrictedSections.add("bankAccounts");
        }
        if (includeStatutory) {
            sections.put("statutoryIds", queryRows("""
                    SELECT statutory_id_id AS "statutoryIdId", id_type AS "idType",
                           masked_value AS "maskedValue",
                           verification_status AS "verificationStatus", source
                    FROM polar_emp.emp_employee_statutory_ids
                    WHERE tenant_id = ? AND employee_id = ? AND is_deleted = FALSE
                    ORDER BY created_at LIMIT %d
                    """.formatted(ROW_CAP), tenantId, employeeId));
        } else {
            restrictedSections.add("statutoryIds");
        }

        if (targetUserId != null) {
            sections.put("consentRecords", queryRows("""
                    SELECT consent_id AS "consentId", notice_id AS "noticeId",
                           notice_version AS "noticeVersion", purpose, action,
                           recorded_at AS "recordedAt", ip_address AS "ipAddress",
                           user_agent AS "userAgent"
                    FROM polar_priv.priv_consent_records
                    WHERE tenant_id = ? AND user_id = ?
                    ORDER BY recorded_at DESC LIMIT %d
                    """.formatted(ROW_CAP), tenantId, targetUserId));
            sections.put("auditTrailReferences", queryRows("""
                    SELECT audit_id AS "auditId", action, entity_type AS "entityType",
                           entity_id AS "entityId", occurred_at AS "occurredAt"
                    FROM polar_audit.audit_events
                    WHERE tenant_id = ? AND (entity_id = ? OR actor_user_id = ?)
                    ORDER BY occurred_at DESC LIMIT %d
                    """.formatted(AUDIT_ROW_CAP), tenantId, employeeId, targetUserId));
            sections.put("notificationPreferences", queryRows("""
                    SELECT category, channel, enabled, updated_at AS "updatedAt"
                    FROM polar_notif.notif_preferences
                    WHERE tenant_id = ? AND user_id = ?
                    ORDER BY category, channel LIMIT %d
                    """.formatted(ROW_CAP), tenantId, targetUserId));
            sections.put("sessions", queryRows("""
                    SELECT refresh_token_id AS "sessionId", issued_at AS "issuedAt",
                           expires_at AS "expiresAt", revoked_at AS "revokedAt",
                           ip_address AS "ipAddress", user_agent AS "userAgent"
                    FROM polar_auth.auth_refresh_tokens
                    WHERE tenant_id = ? AND tenant_user_id = ?
                    ORDER BY issued_at DESC LIMIT %d
                    """.formatted(ROW_CAP), tenantId, targetUserId));
            sections.put("reportSchedules", queryRows("""
                    SELECT schedule_id AS "scheduleId", report_code AS "reportCode",
                           format, frequency, active, next_run_at AS "nextRunAt",
                           created_at AS "createdAt"
                    FROM polar_sys.sys_report_schedules
                    WHERE tenant_id = ?
                      AND (created_by = ?
                           OR (COALESCE(?, '') <> ''
                               AND STRPOS(lower(recipients), lower(?)) > 0))
                    ORDER BY created_at DESC LIMIT %d
                    """.formatted(ROW_CAP), tenantId, targetUserId,
                    employee.getOfficialEmail(), employee.getOfficialEmail()));
        } else {
            sections.put("consentRecords", List.of());
            sections.put("notificationPreferences", List.of());
            sections.put("sessions", List.of());
            sections.put("reportSchedules", List.of());
            sections.put("auditTrailReferences", queryRows("""
                    SELECT audit_id AS "auditId", action, entity_type AS "entityType",
                           entity_id AS "entityId", occurred_at AS "occurredAt"
                    FROM polar_audit.audit_events
                    WHERE tenant_id = ? AND (entity_id = ? OR actor_user_id = ?)
                    ORDER BY occurred_at DESC LIMIT %d
                    """.formatted(AUDIT_ROW_CAP), tenantId, employeeId, employeeId));
        }

        for (Map.Entry<String, Object> entry : sections.entrySet()) {
            Object value = entry.getValue();
            counts.put(entry.getKey(), value instanceof List<?> list ? list.size() : 0);
        }
        metadata.put("sectionCounts", counts);
        metadata.put("restrictedSections", restrictedSections);

        packageData.put("metadata", metadata);
        packageData.put("sections", sections);
        String payload;
        try {
            payload = objectMapper.writeValueAsString(packageData);
        } catch (RuntimeException exception) {
            throw new BusinessException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "EXPORT_GENERATION_FAILED",
                    "Unable to build the personal data export package");
        }

        Instant expiresAt = now.plus(EXPIRY_HOURS, ChronoUnit.HOURS);
        PersonalDataExport export = new PersonalDataExport(
                tenantId, employeeId, requestedBy, self, format, payload,
                ROW_CAP, expiresAt, requestedBy);
        exportRepository.saveAndFlush(export);
        auditService.record("PERSONAL_DATA_EXPORT_REQUESTED", "PERSONAL_DATA_EXPORT",
                export.getExportRequestId(), Map.of(
                        "employeeId", employeeId.toString(),
                        "format", format,
                        "self", String.valueOf(self)));
        auditService.record("PERSONAL_DATA_EXPORT_COMPLETED", "PERSONAL_DATA_EXPORT",
                export.getExportRequestId(), Map.of(
                        "employeeId", employeeId.toString(),
                        "sections", String.valueOf(sections.size()),
                        "expiresAt", expiresAt.toString()));
        notifyRequester(tenantId, requestedBy, export);
        return toResponse(export, now, self);
    }

    private void notifyRequester(UUID tenantId, UUID userId, PersonalDataExport export) {
        jdbcTemplate.update("""
                INSERT INTO polar_notif.notif_notifications
                    (notification_id, tenant_id, user_id, template_code, title, body,
                     entity_type, entity_id, action_url, is_read, created_at)
                VALUES (gen_random_uuid(), ?, ?, 'PERSONAL_DATA_EXPORT_READY',
                        'Personal data export is ready',
                        'Your export package is ready to download. It expires in 24 hours.',
                        'PERSONAL_DATA_EXPORT', ?, '/dashboard/my-profile', FALSE, CURRENT_TIMESTAMP)
                ON CONFLICT DO NOTHING
                """, tenantId, userId, export.getExportRequestId());
    }

    private Map<String, Object> currentNoticeMetadata(UUID tenantId) {
        List<Map<String, Object>> rows = queryRows("""
                SELECT version, title, purpose_summary AS "purposeSummary"
                FROM polar_priv.priv_privacy_notices
                WHERE (tenant_id = ? OR tenant_id IS NULL) AND is_deleted = FALSE
                ORDER BY (tenant_id IS NOT NULL) DESC, published_at DESC
                LIMIT 1
                """, tenantId);
        return rows.isEmpty() ? Map.of() : rows.get(0);
    }

    private PersonalDataExport loadExport(UUID requestId, UUID tenantId) {
        return exportRepository
                .findByExportRequestIdAndTenantIdAndIsDeletedFalse(requestId, tenantId)
                .orElseThrow(this::exportNotFound);
    }

    private BusinessException exportNotFound() {
        return new BusinessException(
                HttpStatus.NOT_FOUND,
                "EXPORT_NOT_FOUND",
                "Personal data export not found");
    }

    private PersonalDataExportDownload buildDownload(
            PersonalDataExport export, String requestedFormat, UUID actorId) {
        Instant now = Instant.now();
        if (export.isExpired(now)) {
            throw new BusinessException(
                    HttpStatus.GONE,
                    "EXPORT_EXPIRED",
                    "This export package has expired; request a new export");
        }
        export.recordDownload(now, actorId);
        exportRepository.saveAndFlush(export);
        auditService.record("PERSONAL_DATA_EXPORT_DOWNLOADED", "PERSONAL_DATA_EXPORT",
                export.getExportRequestId(), Map.of(
                        "employeeId", export.getEmployeeId().toString(),
                        "format", export.getFormat()));

        String effectiveFormat = requestedFormat == null || requestedFormat.isBlank()
                ? export.getFormat()
                : normalizeFormat(requestedFormat);
        if ("CSV".equals(effectiveFormat)) {
            String csv = toCsv(export.getPayload());
            return new PersonalDataExportDownload(
                    "personal-data-export-" + export.getExportRequestId() + ".csv",
                    "text/csv;charset=UTF-8",
                    csv.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        }
        return new PersonalDataExportDownload(
                "personal-data-export-" + export.getExportRequestId() + ".json",
                "application/json",
                export.getPayload().getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    private String toCsv(String payload) {
        JsonNode root;
        try {
            root = objectMapper.readTree(payload);
        } catch (RuntimeException exception) {
            throw new BusinessException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "EXPORT_READ_FAILED",
                    "Unable to read the export package");
        }
        List<String> lines = new ArrayList<>();
        lines.add("path,value");
        JsonNode sections = root.get("sections");
        if (sections != null) {
            for (Map.Entry<String, JsonNode> entry : sections.properties()) {
                flattenCsv(entry.getKey(), entry.getValue(), lines);
            }
        }
        return String.join("\n", lines) + "\n";
    }

    private void flattenCsv(String path, JsonNode node, List<String> lines) {
        if (node == null || node.isNull()) {
            lines.add(csv(path) + ",");
            return;
        }
        if (node.isObject()) {
            for (Map.Entry<String, JsonNode> entry : node.properties()) {
                flattenCsv(path + "." + entry.getKey(), entry.getValue(), lines);
            }
            return;
        }
        if (node.isArray()) {
            if (node.isEmpty()) {
                lines.add(csv(path) + ",");
                return;
            }
            for (int index = 0; index < node.size(); index++) {
                flattenCsv(path + "[" + index + "]", node.get(index), lines);
            }
            return;
        }
        lines.add(csv(path) + "," + csv(node.asString()));
    }

    private String csv(String value) {
        if (value == null) {
            return "";
        }
        if (value.contains(",") || value.contains("\"") || value.contains("\n")
                || value.contains("\r")) {
            return "\"" + value.replace("\"", "\"\"") + "\"";
        }
        return value;
    }

    private PersonalDataExportResponse toResponse(
            PersonalDataExport export, Instant now, boolean selfRoute) {
        String downloadBase = selfRoute
                ? "/api/v1/me/data-export/" + export.getExportRequestId() + "/download"
                : "/api/v1/employees/" + export.getEmployeeId()
                        + "/data-export/" + export.getExportRequestId() + "/download";
        return new PersonalDataExportResponse(
                export.getExportRequestId(),
                export.getEmployeeId(),
                export.getRequestedBy(),
                export.isRequestedForSelf(),
                export.getFormat(),
                export.getStatus(),
                export.getCreatedAt(),
                export.getExpiresAt(),
                export.getDownloadedAt(),
                export.getDownloadCount(),
                export.isExpired(now),
                export.getRowCap(),
                export.getPayload().getBytes(java.nio.charset.StandardCharsets.UTF_8).length,
                downloadBase,
                sectionCounts(export.getPayload()));
    }

    private Map<String, Integer> sectionCounts(String payload) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        try {
            JsonNode root = objectMapper.readTree(payload);
            JsonNode node = root.path("metadata").path("sectionCounts");
            for (Map.Entry<String, JsonNode> entry : node.properties()) {
                if (entry.getValue().isNumber()) {
                    counts.put(entry.getKey(), entry.getValue().asInt());
                }
            }
        } catch (RuntimeException ignored) {
            // Response metadata is best-effort; the downloaded package remains valid.
        }
        return counts;
    }

    private List<Map<String, Object>> queryRows(String sql, Object... args) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(sql, args);
        return rows.stream().map(this::normalizeRow).toList();
    }

    private Map<String, Object> normalizeRow(Map<String, Object> row) {
        Map<String, Object> normalized = new LinkedHashMap<>();
        for (Map.Entry<String, Object> entry : row.entrySet()) {
            Object value = entry.getValue();
            if (value instanceof Timestamp timestamp) {
                value = timestamp.toInstant().toString();
            } else if (value instanceof java.sql.Date date) {
                value = date.toLocalDate().toString();
            } else if (value instanceof LocalDate date) {
                value = date.toString();
            } else if (value instanceof UUID uuid) {
                value = uuid.toString();
            } else if (value instanceof BigDecimal decimal) {
                value = decimal.stripTrailingZeros().toPlainString();
            }
            normalized.put(entry.getKey(), value);
        }
        return normalized;
    }

    private String normalizeFormat(String value) {
        if (value == null || value.isBlank()) {
            return "JSON";
        }
        String normalized = value.trim().toUpperCase(Locale.ROOT);
        if (!"JSON".equals(normalized) && !"CSV".equals(normalized)) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_EXPORT_FORMAT",
                    "Export format must be JSON or CSV");
        }
        return normalized;
    }
}
