package com.polar.hrms.privacy.service;

import com.polar.hrms.audit.service.AuditService;
import com.polar.hrms.common.audit.AuditActor;
import com.polar.hrms.emp.entity.Employee;
import com.polar.hrms.emp.repository.EmployeeRepository;
import com.polar.hrms.exception.BusinessException;
import com.polar.hrms.privacy.dto.ErasureDtos.CreateErasureRequest;
import com.polar.hrms.privacy.dto.ErasureDtos.ErasureDecisionRequest;
import com.polar.hrms.privacy.dto.ErasureDtos.ErasureDecisionResponse;
import com.polar.hrms.privacy.dto.ErasureDtos.ErasureDryRunResponse;
import com.polar.hrms.privacy.dto.ErasureDtos.ErasureRequestResponse;
import com.polar.hrms.privacy.entity.ErasureDecision;
import com.polar.hrms.privacy.entity.ErasureRequest;
import com.polar.hrms.privacy.repository.ErasureDecisionRepository;
import com.polar.hrms.privacy.repository.ErasureRequestRepository;
import com.polar.hrms.security.AuthenticatedUser;
import com.polar.hrms.security.AuthorityChecker;
import com.polar.hrms.storage.FileStorageService;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * GAP-M10-03: controlled erasure/anonymisation workflow.
 *
 * <p>Requests need a separate reviewer (self-approval is blocked), legal-hold
 * flags block execution, and execution is disabled by default per owner
 * decision 4. Execution irreversibly anonymises personal text/contact fields
 * while preserving ids, attendance/leave/shift aggregates, payroll/statutory
 * rows, append-only consent evidence and audit references; the completion
 * report documents the anonymisation counts and retained exceptions.</p>
 */
@Service
public class PersonalDataErasureService {

    private static final Set<String> OPEN_STATUSES = Set.of("REQUESTED", "APPROVED");

    private final ErasureRequestRepository requestRepository;
    private final ErasureDecisionRepository decisionRepository;
    private final EmployeeRepository employeeRepository;
    private final TenantAwareTransactionCallback transactionCallback;
    private final AuditActor auditActor;
    private final AuditService auditService;
    private final AuthorityChecker authorityChecker;
    private final JsonMapper objectMapper;
    private final JdbcTemplate jdbcTemplate;
    private final FileStorageService fileStorageService;

    @Value("${app.privacy.erasure.execution-enabled:false}")
    private boolean executionEnabled;

    public PersonalDataErasureService(
            ErasureRequestRepository requestRepository,
            ErasureDecisionRepository decisionRepository,
            EmployeeRepository employeeRepository,
            TenantAwareTransactionCallback transactionCallback,
            AuditActor auditActor,
            AuditService auditService,
            AuthorityChecker authorityChecker,
            JsonMapper objectMapper,
            JdbcTemplate jdbcTemplate,
            FileStorageService fileStorageService) {
        this.requestRepository = requestRepository;
        this.decisionRepository = decisionRepository;
        this.employeeRepository = employeeRepository;
        this.transactionCallback = transactionCallback;
        this.auditActor = auditActor;
        this.auditService = auditService;
        this.authorityChecker = authorityChecker;
        this.objectMapper = objectMapper;
        this.jdbcTemplate = jdbcTemplate;
        this.fileStorageService = fileStorageService;
    }

    public ErasureRequestResponse createRequest(
            CreateErasureRequest body, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        String reason = body.reason() == null ? null : body.reason().trim();
        if (reason == null || reason.isEmpty()) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Reason is required");
        }
        if (reason.length() > 2000) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "VALIDATION_ERROR",
                    "Reason must be at most 2000 characters");
        }
        boolean self = body.employeeId() == null;
        if (!self && !authorityChecker.has("PRIVACY_ERASURE_MANAGE")) {
            throw new BusinessException(
                    HttpStatus.FORBIDDEN,
                    "FORBIDDEN",
                    "You do not have permission to request erasure for another employee");
        }
        UUID requestedEmployeeId = body.employeeId();
        return transactionCallback.executeInTenant(tenantId, () -> {
            UUID employeeId;
            if (self) {
                employeeId = employeeRepository.findActiveByTenantUserId(actorId)
                        .map(Employee::getEmployeeId)
                        .orElseThrow(() -> new BusinessException(
                                HttpStatus.NOT_FOUND,
                                "EMPLOYEE_NOT_FOUND",
                                "No employee profile is linked to your account"));
            } else {
                employeeId = employeeRepository.findActiveById(requestedEmployeeId)
                        .map(Employee::getEmployeeId)
                        .orElseThrow(() -> new BusinessException(
                                HttpStatus.NOT_FOUND, "EMPLOYEE_NOT_FOUND", "Employee not found"));
            }
            UUID targetEmployeeId = employeeId;
            requestRepository
                    .findFirstByTenantIdAndEmployeeIdAndStatusInAndIsDeletedFalse(
                            tenantId, targetEmployeeId, OPEN_STATUSES)
                    .ifPresent(existing -> {
                        throw new BusinessException(
                                HttpStatus.CONFLICT,
                                "ERASURE_REQUEST_ALREADY_OPEN",
                                "An open erasure request already exists for this employee");
                    });
            ErasureRequest request = new ErasureRequest(
                    tenantId, targetEmployeeId, actorId, self, reason);
            requestRepository.saveAndFlush(request);
            auditService.record("ERASURE_REQUESTED", "ERASURE_REQUEST",
                    request.getErasureRequestId(), Map.of(
                            "employeeId", targetEmployeeId.toString(),
                            "self", String.valueOf(self)));
            notifyApprovers(tenantId, request);
            notifyUsers(tenantId, List.of(actorId), "ERASURE_REQUESTED",
                    "Erasure request submitted",
                    "Your erasure request was submitted for review.",
                    request.getErasureRequestId());
            return toResponse(tenantId, request);
        });
    }

    public List<ErasureRequestResponse> listRequests(AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        boolean manager = authorityChecker.has("PRIVACY_ERASURE_MANAGE");
        return transactionCallback.executeInTenant(tenantId, () -> {
            List<ErasureRequest> requests = manager
                    ? requestRepository
                            .findByTenantIdAndIsDeletedFalseOrderByCreatedAtDesc(tenantId)
                    : requestRepository
                            .findByTenantIdAndRequestedByAndIsDeletedFalseOrderByCreatedAtDesc(
                                    tenantId, actorId);
            return requests.stream().map(request -> toResponse(tenantId, request)).toList();
        });
    }

    public ErasureRequestResponse getRequest(UUID requestId, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        boolean manager = authorityChecker.has("PRIVACY_ERASURE_MANAGE");
        return transactionCallback.executeInTenant(tenantId, () -> {
            ErasureRequest request = loadRequest(tenantId, requestId);
            if (!manager && !request.getRequestedBy().equals(actorId)) {
                throw erasureNotFound();
            }
            return toResponse(tenantId, request);
        });
    }

    public ErasureRequestResponse approve(
            UUID requestId, ErasureDecisionRequest body, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        String remarks = body == null ? null : trimToNull(body.remarks());
        if (remarks != null && remarks.length() > 2000) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "VALIDATION_ERROR",
                    "Remarks must be at most 2000 characters");
        }
        boolean hold = body != null && Boolean.TRUE.equals(body.legalHold());
        String holdReason = body == null ? null : trimToNull(body.legalHoldReason());
        if (hold && holdReason == null) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "VALIDATION_ERROR",
                    "Legal hold reason is required when legal hold is set");
        }
        if (holdReason != null && holdReason.length() > 500) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "VALIDATION_ERROR",
                    "Legal hold reason must be at most 500 characters");
        }
        return transactionCallback.executeInTenant(tenantId, () -> {
            ErasureRequest request = loadRequest(tenantId, requestId);
            if (!"REQUESTED".equals(request.getStatus())) {
                throw new BusinessException(
                        HttpStatus.CONFLICT,
                        "ERASURE_INVALID_STATE",
                        "Only a requested erasure request can be approved");
            }
            ensureNotSelfReview(request, actorId);
            Instant now = Instant.now();
            request.approve(actorId, remarks, hold, holdReason, now);
            requestRepository.saveAndFlush(request);
            decisionRepository.saveAndFlush(new ErasureDecision(
                    tenantId, requestId, actorId, "APPROVED", remarks, hold, holdReason));
            auditService.record("ERASURE_APPROVED", "ERASURE_REQUEST", requestId, Map.of(
                    "employeeId", request.getEmployeeId().toString(),
                    "legalHold", String.valueOf(hold)));
            notifyUsers(tenantId, List.of(request.getRequestedBy()), "ERASURE_APPROVED",
                    "Erasure request approved",
                    hold
                            ? "The request was approved with a legal hold; execution is blocked."
                            : "The request was approved and can now be executed.",
                    requestId);
            return toResponse(tenantId, request);
        });
    }

    public ErasureRequestResponse reject(
            UUID requestId, ErasureDecisionRequest body, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        String remarks = body == null ? null : trimToNull(body.remarks());
        if (remarks != null && remarks.length() > 2000) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "VALIDATION_ERROR",
                    "Remarks must be at most 2000 characters");
        }
        return transactionCallback.executeInTenant(tenantId, () -> {
            ErasureRequest request = loadRequest(tenantId, requestId);
            if (!"REQUESTED".equals(request.getStatus()) && !"APPROVED".equals(request.getStatus())) {
                throw new BusinessException(
                        HttpStatus.CONFLICT,
                        "ERASURE_INVALID_STATE",
                        "Only a requested or approved erasure request can be rejected");
            }
            ensureNotSelfReview(request, actorId);
            request.reject(actorId, remarks, Instant.now());
            requestRepository.saveAndFlush(request);
            decisionRepository.saveAndFlush(new ErasureDecision(
                    tenantId, requestId, actorId, "REJECTED", remarks, false, null));
            auditService.record("ERASURE_REJECTED", "ERASURE_REQUEST", requestId, Map.of(
                    "employeeId", request.getEmployeeId().toString()));
            notifyUsers(tenantId, List.of(request.getRequestedBy()), "ERASURE_REJECTED",
                    "Erasure request rejected",
                    remarks == null
                            ? "The erasure request was rejected."
                            : "The erasure request was rejected: " + remarks,
                    requestId);
            return toResponse(tenantId, request);
        });
    }

    public ErasureDryRunResponse dryRun(UUID requestId, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        return transactionCallback.executeInTenant(tenantId, () -> {
            ErasureRequest request = loadRequest(tenantId, requestId);
            return new ErasureDryRunResponse(
                    request.getErasureRequestId(),
                    request.getEmployeeId(),
                    planCounts(tenantId, request.getEmployeeId()),
                    retainedExceptions());
        });
    }

    public ErasureRequestResponse execute(UUID requestId, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        return transactionCallback.executeInTenant(tenantId, () -> {
            ErasureRequest request = loadRequest(tenantId, requestId);
            if (!executionEnabled) {
                throw new BusinessException(
                        HttpStatus.CONFLICT,
                        "ERASURE_EXECUTION_DISABLED",
                        "Erasure execution is disabled by configuration");
            }
            if (!"APPROVED".equals(request.getStatus())) {
                throw new BusinessException(
                        HttpStatus.CONFLICT,
                        "ERASURE_NOT_APPROVED",
                        "The erasure request must be approved before execution");
            }
            if (request.isLegalHold()) {
                throw new BusinessException(
                        HttpStatus.CONFLICT,
                        "LEGAL_HOLD_ACTIVE",
                        "Execution is blocked while a legal hold is active");
            }
            Instant now = Instant.now();
            Map<String, Integer> counts = anonymise(
                    tenantId, request.getEmployeeId(), requestId, actorId, now);
            Map<String, Object> report = new LinkedHashMap<>();
            report.put("certificateId", requestId.toString());
            report.put("employeeId", request.getEmployeeId().toString());
            report.put("executedAt", now.toString());
            report.put("executedBy", actorId.toString());
            report.put("anonymised", counts);
            Map<String, Object> retained = new LinkedHashMap<>();
            retained.put("bankAccounts", countRows(
                    "SELECT count(*) FROM polar_emp.emp_employee_bank_accounts "
                            + "WHERE tenant_id = ? AND employee_id = ? AND is_deleted = FALSE",
                    tenantId, request.getEmployeeId()));
            retained.put("statutoryIds", countRows(
                    "SELECT count(*) FROM polar_emp.emp_employee_statutory_ids "
                            + "WHERE tenant_id = ? AND employee_id = ? AND is_deleted = FALSE",
                    tenantId, request.getEmployeeId()));
            retained.put("consentRecords", countRows(
                    "SELECT count(*) FROM polar_priv.priv_consent_records "
                            + "WHERE tenant_id = ? AND notice_id IS NOT NULL "
                            + "AND employee_id = ?",
                    tenantId, request.getEmployeeId()));
            retained.put("auditEvents", countRows(
                    "SELECT count(*) FROM polar_audit.audit_events "
                            + "WHERE tenant_id = ? AND entity_id = ?",
                    tenantId, request.getEmployeeId()));
            report.put("retainedExceptions", retained);
            report.put("retentionPolicy", Map.of(
                    "bankStatutory", "Payroll/statutory records retained with masked identifiers",
                    "consent", "Append-only consent evidence retained for audit",
                    "audit", "Audit trail retained per audit retention policy",
                    "aggregates", "Attendance/leave/shift rows preserved without free-text notes",
                    "documentFiles", "Stored document files removed and file metadata redacted"));
            String reportJson = objectMapper.writeValueAsString(report);
            request.complete(actorId, reportJson, now);
            requestRepository.saveAndFlush(request);
            auditService.record("ERASURE_COMPLETED", "ERASURE_REQUEST", requestId, Map.of(
                    "employeeId", request.getEmployeeId().toString(),
                    "anonymisedSections", String.valueOf(counts.size())));
            List<UUID> notify = new ArrayList<>();
            notify.add(request.getRequestedBy());
            if (request.getReviewedBy() != null) {
                notify.add(request.getReviewedBy());
            }
            notifyUsers(tenantId, notify, "ERASURE_COMPLETED",
                    "Erasure request completed",
                    "Personal data was anonymised and a completion report is available.",
                    requestId);
            return toResponse(tenantId, request);
        });
    }

    private Map<String, Integer> anonymise(
            UUID tenantId, UUID employeeId, UUID requestId, UUID actorId, Instant now) {
        java.sql.Timestamp updatedAt = java.sql.Timestamp.from(now);
        Map<String, Integer> counts = new LinkedHashMap<>();
        String token = "erased-" + employeeId + "@erased.invalid";
        Map<String, Object> identity = jdbcTemplate.queryForMap("""
                SELECT official_email, tenant_user_id
                FROM polar_emp.emp_employees
                WHERE tenant_id = ? AND employee_id = ?
                """, tenantId, employeeId);
        String originalEmail = identity.get("official_email") == null
                ? null : identity.get("official_email").toString();
        UUID tenantUserId = (UUID) identity.get("tenant_user_id");
        counts.put("employeeProfiles", jdbcTemplate.update("""
                UPDATE polar_emp.emp_employees
                SET first_name = 'Erased',
                    middle_name = NULL,
                    last_name = 'Employee',
                    date_of_birth = NULL,
                    gender = NULL,
                    personal_email = NULL,
                    official_email = ?,
                    contact_number = NULL,
                    qualification = NULL,
                    work_experience_years = NULL,
                    profile_photo_url = NULL,
                    remarks = ?,
                    updated_by = ?,
                    updated_at = ?,
                    row_version = row_version + 1
                WHERE tenant_id = ? AND employee_id = ? AND is_deleted = FALSE
                """, token, "Anonymised by erasure request " + requestId, actorId, updatedAt,
                tenantId, employeeId));
        counts.put("addresses", jdbcTemplate.update("""
                UPDATE polar_emp.emp_employee_addresses
                SET address_line1 = '[REDACTED]', address_line2 = NULL,
                    city = '[REDACTED]', state = '[REDACTED]', pin_code = NULL,
                    updated_by = ?, updated_at = ?, row_version = row_version + 1
                WHERE tenant_id = ? AND employee_id = ? AND is_deleted = FALSE
                """, actorId, updatedAt, tenantId, employeeId));
        counts.put("contacts", jdbcTemplate.update("""
                UPDATE polar_emp.emp_employee_contacts
                SET contact_value = '[REDACTED]', contact_name = NULL, relationship = NULL,
                    updated_by = ?, updated_at = ?, row_version = row_version + 1
                WHERE tenant_id = ? AND employee_id = ? AND is_deleted = FALSE
                """, actorId, updatedAt, tenantId, employeeId));
        counts.put("education", jdbcTemplate.update("""
                UPDATE polar_emp.emp_employee_education
                SET degree = '[REDACTED]', institution = NULL, field_of_study = NULL,
                    grade_or_cgpa = NULL,
                    updated_by = ?, updated_at = ?, row_version = row_version + 1
                WHERE tenant_id = ? AND employee_id = ? AND is_deleted = FALSE
                """, actorId, updatedAt, tenantId, employeeId));
        counts.put("family", jdbcTemplate.update("""
                UPDATE polar_emp.emp_employee_family
                SET full_name = '[REDACTED]', date_of_birth = NULL, contact_number = NULL,
                    id_type = NULL, id_value_encrypted = NULL, masked_value = NULL,
                    verification_status = 'UNVERIFIED',
                    updated_by = ?, updated_at = ?, row_version = row_version + 1
                WHERE tenant_id = ? AND employee_id = ? AND is_deleted = FALSE
                """, actorId, updatedAt, tenantId, employeeId));
        counts.put("customFields", jdbcTemplate.update("""
                UPDATE polar_emp.emp_employee_custom_values
                SET value = '[REDACTED]',
                    updated_by = ?, updated_at = ?, row_version = row_version + 1
                WHERE tenant_id = ? AND employee_id = ? AND is_deleted = FALSE
                """, actorId, updatedAt, tenantId, employeeId));
        counts.put("documents", jdbcTemplate.update("""
                UPDATE polar_emp.emp_employee_documents
                SET document_name = '[REDACTED]', document_url = '[REDACTED]',
                    updated_by = ?, updated_at = ?, row_version = row_version + 1
                WHERE tenant_id = ? AND employee_id = ? AND is_deleted = FALSE
                """, actorId, updatedAt, tenantId, employeeId));
        List<String> fileKeys = jdbcTemplate.queryForList("""
                SELECT sf.storage_key
                FROM polar_sys.sys_files sf
                JOIN polar_emp.emp_employee_documents d
                  ON d.tenant_id = sf.tenant_id AND d.employee_document_id = sf.owner_id
                WHERE sf.tenant_id = ? AND sf.owner_type = 'EMPLOYEE_DOCUMENT'
                  AND sf.is_deleted = FALSE
                  AND d.employee_id = ? AND d.is_deleted = FALSE
                """, String.class, tenantId, employeeId);
        counts.put("documentFiles", jdbcTemplate.update("""
                UPDATE polar_sys.sys_files
                SET original_filename = '[REDACTED]', is_deleted = TRUE,
                    deleted_by = ?, deleted_at = ?, updated_by = ?, updated_at = ?,
                    row_version = row_version + 1
                WHERE tenant_id = ? AND owner_type = 'EMPLOYEE_DOCUMENT'
                  AND is_deleted = FALSE
                  AND owner_id IN (
                      SELECT employee_document_id FROM polar_emp.emp_employee_documents
                      WHERE tenant_id = ? AND employee_id = ? AND is_deleted = FALSE
                  )
                """, actorId, updatedAt, actorId, updatedAt, tenantId, tenantId, employeeId));
        fileKeys.forEach(fileStorageService::deleteQuietly);
        counts.put("onboardingTasks", jdbcTemplate.update("""
                UPDATE polar_emp.emp_onboarding_tasks
                SET title = '[REDACTED]', description = NULL, owner_name = NULL,
                    remarks = NULL,
                    updated_by = ?, updated_at = ?, row_version = row_version + 1
                WHERE tenant_id = ? AND employee_id = ?
                """, actorId, updatedAt, tenantId, employeeId));
        counts.put("employeeChangeRequests", jdbcTemplate.update("""
                UPDATE polar_emp.emp_employee_change_requests
                SET old_value = NULL, new_value = '[REDACTED]', reason = NULL,
                    review_remarks = NULL,
                    updated_by = ?, updated_at = ?, row_version = row_version + 1
                WHERE tenant_id = ? AND employee_id = ? AND is_deleted = FALSE
                """, actorId, updatedAt, tenantId, employeeId));
        counts.put("employeeLetters", jdbcTemplate.update("""
                UPDATE polar_emp.emp_employee_letters
                SET title = '[REDACTED]', rendered_body = '[REDACTED]',
                    updated_by = ?, updated_at = ?, row_version = row_version + 1
                WHERE tenant_id = ? AND employee_id = ?
                """, actorId, updatedAt, tenantId, employeeId));
        counts.put("attendanceNotes", jdbcTemplate.update("""
                UPDATE polar_att.att_records
                SET remarks = '[REDACTED]',
                    updated_by = ?, updated_at = ?, row_version = row_version + 1
                WHERE tenant_id = ? AND employee_id = ? AND is_deleted = FALSE
                """, actorId, updatedAt, tenantId, employeeId));
        counts.put("leaveNotes", jdbcTemplate.update("""
                UPDATE polar_lev.lev_leave_requests
                SET reason = '[REDACTED]', review_remarks = NULL, cancellation_reason = NULL,
                    updated_by = ?, updated_at = ?, row_version = row_version + 1
                WHERE tenant_id = ? AND employee_id = ? AND is_deleted = FALSE
                """, actorId, updatedAt, tenantId, employeeId));
        counts.put("shiftNotes", jdbcTemplate.update("""
                UPDATE polar_shift.shift_assignments
                SET change_reason = NULL,
                    updated_by = ?, updated_at = ?, row_version = row_version + 1
                WHERE tenant_id = ? AND employee_id = ? AND is_deleted = FALSE
                """, actorId, updatedAt, tenantId, employeeId));
        counts.put("dataExportsSanitized", jdbcTemplate.update("""
                UPDATE polar_priv.priv_data_exports
                SET payload = '{"erased":true}', is_deleted = TRUE,
                    updated_by = ?, updated_at = ?
                WHERE tenant_id = ? AND employee_id = ? AND is_deleted = FALSE
                """, actorId, updatedAt, tenantId, employeeId));
        List<String> photoKeys = jdbcTemplate.queryForList("""
                SELECT storage_key FROM polar_sys.sys_files
                WHERE tenant_id = ? AND owner_type = 'EMPLOYEE_PHOTO'
                  AND owner_id = ? AND is_deleted = FALSE
                """, String.class, tenantId, employeeId);
        counts.put("photoFiles", jdbcTemplate.update("""
                UPDATE polar_sys.sys_files
                SET original_filename = '[REDACTED]', is_deleted = TRUE,
                    deleted_by = ?, deleted_at = ?, updated_by = ?, updated_at = ?,
                    row_version = row_version + 1
                WHERE tenant_id = ? AND owner_type = 'EMPLOYEE_PHOTO'
                  AND owner_id = ? AND is_deleted = FALSE
                """, actorId, updatedAt, actorId, updatedAt, tenantId, employeeId));
        photoKeys.forEach(fileStorageService::deleteQuietly);
        counts.put("optionalHolidaySelections", jdbcTemplate.update("""
                DELETE FROM polar_att.att_optional_holiday_selections
                WHERE tenant_id = ? AND employee_id = ?
                """, tenantId, employeeId));
        int schedulesUpdated = 0;
        if (originalEmail != null && !originalEmail.isBlank()) {
            List<Map<String, Object>> schedules = jdbcTemplate.queryForList("""
                    SELECT schedule_id, recipients FROM polar_sys.sys_report_schedules
                    WHERE tenant_id = ? AND lower(recipients) LIKE '%' || lower(?) || '%'
                    """, tenantId, originalEmail);
            for (Map<String, Object> schedule : schedules) {
                String raw = schedule.get("recipients") == null
                        ? "" : schedule.get("recipients").toString();
                List<String> kept = new ArrayList<>();
                for (String part : raw.split(",")) {
                    String entry = part.trim();
                    if (!entry.isEmpty()
                            && !entry.equalsIgnoreCase(originalEmail.trim())) {
                        kept.add(entry);
                    }
                }
                String updated = String.join(",", kept);
                if (!updated.equals(raw)) {
                    jdbcTemplate.update("""
                            UPDATE polar_sys.sys_report_schedules
                            SET recipients = ?, updated_by = ?, updated_at = ?,
                                row_version = row_version + 1
                            WHERE tenant_id = ? AND schedule_id = ?
                            """, updated, actorId, updatedAt, tenantId,
                            schedule.get("schedule_id"));
                    schedulesUpdated++;
                }
            }
        }
        counts.put("reportScheduleRecipients", schedulesUpdated);
        counts.put("leaveLedgerNotes", jdbcTemplate.update("""
                UPDATE polar_lev.lev_leave_ledger
                SET notes = '[REDACTED]', remarks = NULL,
                    row_version = row_version + 1
                WHERE tenant_id = ? AND employee_id = ?
                """, tenantId, employeeId));
        if (tenantUserId != null) {
            counts.put("notificationPreferences", jdbcTemplate.update("""
                    DELETE FROM polar_notif.notif_preferences
                    WHERE tenant_id = ? AND user_id = ?
                    """, tenantId, tenantUserId));
            counts.put("sessionsRevoked", jdbcTemplate.update("""
                    UPDATE polar_auth.auth_refresh_tokens
                    SET revoked_at = COALESCE(revoked_at, CURRENT_TIMESTAMP),
                        updated_by = ?, updated_at = ?, row_version = row_version + 1
                    WHERE tenant_id = ? AND tenant_user_id = ? AND revoked_at IS NULL
                    """, actorId, updatedAt, tenantId, tenantUserId));
        } else {
            counts.put("notificationPreferences", 0);
            counts.put("sessionsRevoked", 0);
        }
        return counts;
    }

    private Map<String, Integer> planCounts(UUID tenantId, UUID employeeId) {
        Map<String, Integer> plan = new LinkedHashMap<>();
        plan.put("employeeProfiles", countRows(
                "SELECT count(*) FROM polar_emp.emp_employees "
                        + "WHERE tenant_id = ? AND employee_id = ? AND is_deleted = FALSE",
                tenantId, employeeId));
        plan.put("addresses", countRows(
                "SELECT count(*) FROM polar_emp.emp_employee_addresses "
                        + "WHERE tenant_id = ? AND employee_id = ? AND is_deleted = FALSE",
                tenantId, employeeId));
        plan.put("contacts", countRows(
                "SELECT count(*) FROM polar_emp.emp_employee_contacts "
                        + "WHERE tenant_id = ? AND employee_id = ? AND is_deleted = FALSE",
                tenantId, employeeId));
        plan.put("education", countRows(
                "SELECT count(*) FROM polar_emp.emp_employee_education "
                        + "WHERE tenant_id = ? AND employee_id = ? AND is_deleted = FALSE",
                tenantId, employeeId));
        plan.put("family", countRows(
                "SELECT count(*) FROM polar_emp.emp_employee_family "
                        + "WHERE tenant_id = ? AND employee_id = ? AND is_deleted = FALSE",
                tenantId, employeeId));
        plan.put("customFields", countRows(
                "SELECT count(*) FROM polar_emp.emp_employee_custom_values "
                        + "WHERE tenant_id = ? AND employee_id = ? AND is_deleted = FALSE",
                tenantId, employeeId));
        plan.put("documents", countRows(
                "SELECT count(*) FROM polar_emp.emp_employee_documents "
                        + "WHERE tenant_id = ? AND employee_id = ? AND is_deleted = FALSE",
                tenantId, employeeId));
        plan.put("onboardingTasks", countRows(
                "SELECT count(*) FROM polar_emp.emp_onboarding_tasks "
                        + "WHERE tenant_id = ? AND employee_id = ?",
                tenantId, employeeId));
        plan.put("employeeChangeRequests", countRows(
                "SELECT count(*) FROM polar_emp.emp_employee_change_requests "
                        + "WHERE tenant_id = ? AND employee_id = ? AND is_deleted = FALSE",
                tenantId, employeeId));
        plan.put("employeeLetters", countRows(
                "SELECT count(*) FROM polar_emp.emp_employee_letters "
                        + "WHERE tenant_id = ? AND employee_id = ?",
                tenantId, employeeId));
        plan.put("attendanceNotes", countRows(
                "SELECT count(*) FROM polar_att.att_records "
                        + "WHERE tenant_id = ? AND employee_id = ? AND is_deleted = FALSE",
                tenantId, employeeId));
        plan.put("leaveNotes", countRows(
                "SELECT count(*) FROM polar_lev.lev_leave_requests "
                        + "WHERE tenant_id = ? AND employee_id = ? AND is_deleted = FALSE",
                tenantId, employeeId));
        plan.put("shiftNotes", countRows(
                "SELECT count(*) FROM polar_shift.shift_assignments "
                        + "WHERE tenant_id = ? AND employee_id = ? AND is_deleted = FALSE",
                tenantId, employeeId));
        plan.put("dataExportsSanitized", countRows(
                "SELECT count(*) FROM polar_priv.priv_data_exports "
                        + "WHERE tenant_id = ? AND employee_id = ? AND is_deleted = FALSE",
                tenantId, employeeId));
        plan.put("documentFiles", countRows("""
                SELECT count(*)
                FROM polar_sys.sys_files sf
                JOIN polar_emp.emp_employee_documents d
                  ON d.tenant_id = sf.tenant_id AND d.employee_document_id = sf.owner_id
                WHERE sf.tenant_id = ? AND sf.owner_type = 'EMPLOYEE_DOCUMENT'
                  AND sf.is_deleted = FALSE
                  AND d.employee_id = ? AND d.is_deleted = FALSE
                """, tenantId, employeeId));
        plan.put("photoFiles", countRows("""
                SELECT count(*) FROM polar_sys.sys_files
                WHERE tenant_id = ? AND owner_type = 'EMPLOYEE_PHOTO'
                  AND owner_id = ? AND is_deleted = FALSE
                """, tenantId, employeeId));
        plan.put("optionalHolidaySelections", countRows("""
                SELECT count(*) FROM polar_att.att_optional_holiday_selections
                WHERE tenant_id = ? AND employee_id = ?
                """, tenantId, employeeId));
        plan.put("reportScheduleRecipients", countRows("""
                SELECT count(*)
                FROM polar_sys.sys_report_schedules s
                JOIN polar_emp.emp_employees e
                  ON e.tenant_id = s.tenant_id AND e.employee_id = ?
                WHERE s.tenant_id = ?
                  AND (s.created_by = e.tenant_user_id
                       OR (e.official_email IS NOT NULL
                           AND lower(s.recipients) LIKE '%' || lower(e.official_email) || '%'))
                """, employeeId, tenantId));
        plan.put("leaveLedgerNotes", countRows("""
                SELECT count(*) FROM polar_lev.lev_leave_ledger
                WHERE tenant_id = ? AND employee_id = ?
                  AND (notes IS NOT NULL OR remarks IS NOT NULL)
                """, tenantId, employeeId));
        plan.put("notificationPreferences", countRows("""
                SELECT count(*)
                FROM polar_notif.notif_preferences p
                JOIN polar_emp.emp_employees e
                  ON e.tenant_id = p.tenant_id AND e.tenant_user_id = p.user_id
                WHERE p.tenant_id = ? AND e.employee_id = ?
                """, tenantId, employeeId));
        plan.put("sessionsRevoked", countRows("""
                SELECT count(*)
                FROM polar_auth.auth_refresh_tokens rt
                JOIN polar_emp.emp_employees e
                  ON e.tenant_id = rt.tenant_id AND e.tenant_user_id = rt.tenant_user_id
                WHERE rt.tenant_id = ? AND e.employee_id = ? AND rt.revoked_at IS NULL
                """, tenantId, employeeId));
        return plan;
    }

    private List<String> retainedExceptions() {
        return List.of(
                "bankAccounts: payroll/statutory records retained with masked identifiers",
                "statutoryIds: statutory records retained with masked identifiers",
                "consentRecords: append-only consent evidence retained",
                "auditEvents: audit trail retained per retention policy",
                "attendance/leave/shift rows: aggregates retained without free-text notes",
                "documentFiles: file blobs removed and file metadata redacted");
    }

    private int countRows(String sql, Object... args) {
        Integer count = jdbcTemplate.queryForObject(sql, Integer.class, args);
        return count == null ? 0 : count;
    }

    private void ensureNotSelfReview(ErasureRequest request, UUID actorId) {
        if (request.getRequestedBy().equals(actorId)) {
            throw new BusinessException(
                    HttpStatus.FORBIDDEN,
                    "SELF_APPROVAL_FORBIDDEN",
                    "The requester cannot approve or reject their own erasure request");
        }
    }

    private ErasureRequest loadRequest(UUID tenantId, UUID requestId) {
        return requestRepository
                .findByErasureRequestIdAndTenantIdAndIsDeletedFalse(requestId, tenantId)
                .orElseThrow(this::erasureNotFound);
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private BusinessException erasureNotFound() {
        return new BusinessException(
                HttpStatus.NOT_FOUND,
                "ERASURE_REQUEST_NOT_FOUND",
                "Erasure request not found");
    }

    private void notifyApprovers(UUID tenantId, ErasureRequest request) {
        List<UUID> approvers = jdbcTemplate.queryForList("""
                SELECT DISTINCT u.tenant_user_id
                FROM polar_tenant.tenant_users u
                JOIN polar_iam.iam_user_role_assignments a
                  ON a.tenant_id = u.tenant_id AND a.tenant_user_id = u.tenant_user_id
                 AND a.is_deleted = FALSE AND a.is_active = TRUE
                JOIN polar_iam.iam_roles r
                  ON r.role_id = a.role_id AND r.is_deleted = FALSE
                WHERE u.tenant_id = ?
                  AND u.is_deleted = FALSE AND u.is_active = TRUE
                  AND r.code IN ('TENANT_ADMIN', 'HR_ADMIN')
                """, UUID.class, tenantId);
        notifyUsers(tenantId, approvers, "ERASURE_REQUESTED",
                "Erasure request needs review",
                "A privacy erasure request is waiting for approval.",
                request.getErasureRequestId());
    }

    private void notifyUsers(
            UUID tenantId,
            List<UUID> userIds,
            String templateCode,
            String title,
            String body,
            UUID entityId) {
        for (UUID userId : userIds.stream().distinct().toList()) {
            jdbcTemplate.update("""
                    INSERT INTO polar_notif.notif_notifications
                        (notification_id, tenant_id, user_id, template_code, title, body,
                         entity_type, entity_id, action_url, is_read, created_at)
                    VALUES (gen_random_uuid(), ?, ?, ?, ?, ?, 'ERASURE_REQUEST', ?,
                            '/dashboard/privacy/erasure', FALSE, CURRENT_TIMESTAMP)
                    ON CONFLICT DO NOTHING
                    """, tenantId, userId, templateCode, title, body, entityId);
        }
    }

    private ErasureRequestResponse toResponse(UUID tenantId, ErasureRequest request) {
        List<ErasureDecisionResponse> decisions = decisionRepository
                .findByTenantIdAndErasureRequestIdAndIsDeletedFalseOrderByDecidedAtDesc(
                        tenantId, request.getErasureRequestId())
                .stream()
                .map(decision -> new ErasureDecisionResponse(
                        decision.getDecisionId(),
                        decision.getActorUserId(),
                        decision.getDecision(),
                        decision.getRemarks(),
                        decision.isLegalHold(),
                        decision.getLegalHoldReason(),
                        decision.getDecidedAt()))
                .toList();
        JsonNode report = null;
        if (request.getCompletionReport() != null) {
            try {
                report = objectMapper.readTree(request.getCompletionReport());
            } catch (RuntimeException ignored) {
                report = null;
            }
        }
        return new ErasureRequestResponse(
                request.getErasureRequestId(),
                request.getEmployeeId(),
                request.getRequestedBy(),
                request.isRequestedForSelf(),
                request.getReason(),
                request.getStatus(),
                request.isLegalHold(),
                request.getLegalHoldReason(),
                request.getReviewedBy(),
                request.getReviewedAt(),
                request.getDecisionRemarks(),
                request.getExecutedBy(),
                request.getExecutedAt(),
                report,
                request.getCreatedAt(),
                decisions);
    }
}
