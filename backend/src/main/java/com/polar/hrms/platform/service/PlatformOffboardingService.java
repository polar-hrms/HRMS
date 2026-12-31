package com.polar.hrms.platform.service;

import com.polar.hrms.audit.service.AuditService;
import com.polar.hrms.billing.BillingAutopayService;
import com.polar.hrms.common.audit.AuditActor;
import com.polar.hrms.exception.BusinessException;
import com.polar.hrms.platform.config.OffboardingProperties;
import com.polar.hrms.platform.dto.OffboardingDtos.OffboardRequest;
import com.polar.hrms.platform.dto.OffboardingDtos.TenantOffboardingResponse;
import com.polar.hrms.security.AuthenticatedUser;
import com.polar.hrms.storage.FileStorageService;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import com.polar.hrms.tenant.entity.Tenant;
import com.polar.hrms.tenant.entity.TenantStatusHistory;
import com.polar.hrms.tenant.repository.TenantRepository;
import com.polar.hrms.tenant.repository.TenantStatusHistoryRepository;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * GAP-M2-04 / owner decision 10: tenant offboarding with a grace period,
 * audited tenant data export/archive, and permanent purge disabled by default.
 */
@Service
public class PlatformOffboardingService {

    public static final int ROW_CAP = 5_000;

    private final TenantRepository tenantRepository;
    private final TenantStatusHistoryRepository statusHistoryRepository;
    private final TenantAwareTransactionCallback transactionCallback;
    private final AuditService auditService;
    private final AuditActor auditActor;
    private final JdbcTemplate jdbcTemplate;
    private final JsonMapper objectMapper;
    private final FileStorageService fileStorageService;
    private final OffboardingProperties properties;
    private final BillingAutopayService autopayService;

    public PlatformOffboardingService(
            TenantRepository tenantRepository,
            TenantStatusHistoryRepository statusHistoryRepository,
            TenantAwareTransactionCallback transactionCallback,
            AuditService auditService,
            AuditActor auditActor,
            JdbcTemplate jdbcTemplate,
            JsonMapper objectMapper,
            FileStorageService fileStorageService,
            OffboardingProperties properties,
            BillingAutopayService autopayService) {
        this.tenantRepository = tenantRepository;
        this.statusHistoryRepository = statusHistoryRepository;
        this.transactionCallback = transactionCallback;
        this.auditService = auditService;
        this.auditActor = auditActor;
        this.jdbcTemplate = jdbcTemplate;
        this.objectMapper = objectMapper;
        this.fileStorageService = fileStorageService;
        this.properties = properties;
        this.autopayService = autopayService;
    }

    public TenantOffboardingResponse scheduleOffboard(
            UUID tenantId, OffboardRequest request, UUID actorId) {
        int graceDays = request.graceDays() == null ? 30 : request.graceDays();
        String reason = request.reason().trim();
        if (tenantRepository.findById(tenantId).isEmpty()) {
            throw notFound();
        }
        return transactionCallback.executeInTenant(tenantId, () -> {
            if (findOpen(tenantId) != null) {
                throw new BusinessException(
                        HttpStatus.CONFLICT,
                        "OFFBOARDING_ALREADY_SCHEDULED",
                        "This tenant already has an open offboarding request");
            }
            // D11 / PADM-001: scheduling offboarding keeps the tenant ACTIVE
            // during the grace period so the tenant can self-export its data.
            // The scheduled OFFBOARDING_GRACE_EXPIRY job suspends the tenant
            // once the grace period ends.
            UUID offboardingId = UUID.randomUUID();
            LocalDate today = LocalDate.now();
            LocalDate closeDate = today.plusDays(graceDays);
            Instant scheduledArchiveAt = closeDate.atStartOfDay(ZoneOffset.UTC).toInstant();
            jdbcTemplate.update("""
                    INSERT INTO polar_tenant.tenant_offboarding_requests
                        (offboarding_id, tenant_id, requested_by, reason, grace_days,
                         close_date, scheduled_archive_at, status)
                    VALUES (?, ?, ?, ?, ?, ?, ?, 'SCHEDULED')
                    """, offboardingId, tenantId, actorId, reason, graceDays, closeDate,
                    Timestamp.from(scheduledArchiveAt));
            Map<String, Object> metadata = new LinkedHashMap<>();
            metadata.put("tenantId", tenantId.toString());
            metadata.put("graceDays", graceDays);
            metadata.put("scheduledArchiveAt", scheduledArchiveAt.toString());
            metadata.put("reason", reason);
            auditService.recordPlatformTenantEvent(tenantId, actorId,
                    "TENANT_OFFBOARD_SCHEDULED", "TENANT", tenantId, metadata);
            auditService.recordPlatformEvent(actorId,
                    "TENANT_OFFBOARD_SCHEDULED", "TENANT", tenantId, metadata);
            notifyAdmins(tenantId, "TENANT_OFFBOARD_SCHEDULED",
                    "Tenant offboarding scheduled",
                    "Your tenant is scheduled for closure on " + closeDate
                            + ". Access continues during the grace period; export your data before then.",
                    "/dashboard/settings/subscription");
            return toResponse(loadOffboarding(tenantId, offboardingId));
        });
    }

    public List<TenantOffboardingResponse> listOffboarding(UUID tenantId) {
        if (tenantRepository.findById(tenantId).isEmpty()) {
            throw notFound();
        }
        return transactionCallback.executeInTenant(tenantId, () -> jdbcTemplate.query("""
                SELECT offboarding_id, tenant_id, requested_by, reason, grace_days, close_date,
                       scheduled_archive_at, status, archived_at, archive_file_id, purged_at,
                       created_at
                FROM polar_tenant.tenant_offboarding_requests
                WHERE tenant_id = ? AND is_deleted = FALSE
                ORDER BY created_at DESC
                """, (rs, rowNum) -> mapRow(rs), tenantId));
    }

    public TenantOffboardingResponse archive(UUID tenantId, UUID actorId) {
        if (tenantRepository.findById(tenantId).isEmpty()) {
            throw notFound();
        }
        return transactionCallback.executeInTenant(tenantId, () -> {
            Map<String, Object> row = findOpen(tenantId);
            if (row == null) {
                throw new BusinessException(HttpStatus.CONFLICT,
                        "OFFBOARDING_NOT_SCHEDULED",
                        "This tenant has no scheduled offboarding");
            }
            if (!"SCHEDULED".equals(row.get("status"))) {
                throw new BusinessException(HttpStatus.CONFLICT,
                        "OFFBOARDING_ALREADY_ARCHIVED",
                        "This offboarding is already archived");
            }
            Instant scheduled = ((Timestamp) row.get("scheduled_archive_at")).toInstant();
            if (Instant.now().isBefore(scheduled)) {
                throw new BusinessException(HttpStatus.CONFLICT,
                        "OFFBOARDING_GRACE_ACTIVE",
                        "The grace period ends on " + scheduled);
            }
            UUID offboardingId = (UUID) row.get("offboarding_id");
            // PADM-001: the archive is a metadata-only manifest (schema
            // version, counts, checksums, non-personal file metadata and a
            // reference to any tenant-owned self-export file). It never stores
            // employee, attendance, leave or document content.
            byte[] archive = buildManifestJson(tenantId).getBytes(StandardCharsets.UTF_8);
            String storageKey = fileStorageService.store(tenantId, archive);
            UUID fileId = UUID.randomUUID();
            jdbcTemplate.update("""
                    INSERT INTO polar_sys.sys_files
                        (file_id, tenant_id, owner_type, owner_id, original_filename,
                         content_type, size_bytes, sha256, storage_key,
                         created_by, created_at, updated_by, updated_at)
                    VALUES (?, ?, 'TENANT_OFFBOARD_MANIFEST', ?, ?, 'application/json', ?, ?, ?,
                            ?, CURRENT_TIMESTAMP, ?, CURRENT_TIMESTAMP)
                    """, fileId, tenantId, offboardingId,
                    "tenant-" + tenantId + "-manifest.json", (long) archive.length,
                    FileStorageService.sha256(archive), storageKey, actorId, actorId);
            jdbcTemplate.update("""
                    UPDATE polar_tenant.tenant_offboarding_requests
                    SET status = 'ARCHIVED', archived_at = CURRENT_TIMESTAMP,
                        archived_by = ?, archive_file_id = ?,
                        updated_at = CURRENT_TIMESTAMP, row_version = row_version + 1
                    WHERE offboarding_id = ? AND tenant_id = ?
                    """, actorId, fileId, offboardingId, tenantId);
            Map<String, Object> metadata = new LinkedHashMap<>();
            metadata.put("tenantId", tenantId.toString());
            metadata.put("archiveFileId", fileId.toString());
            metadata.put("archiveBytes", archive.length);
            auditService.recordPlatformTenantEvent(tenantId, actorId,
                    "TENANT_OFFBOARD_ARCHIVED", "TENANT", tenantId, metadata);
            auditService.recordPlatformEvent(actorId,
                    "TENANT_OFFBOARD_ARCHIVED", "TENANT", tenantId, metadata);
            return toResponse(loadOffboarding(tenantId, offboardingId));
        });
    }

    public TenantOffboardingResponse purge(UUID tenantId, UUID actorId) {
        if (!properties.isPurgeEnabled()) {
            throw new BusinessException(HttpStatus.CONFLICT,
                    "PURGE_DISABLED",
                    "Permanent tenant purge is disabled by configuration");
        }
        if (tenantRepository.findById(tenantId).isEmpty()) {
            throw notFound();
        }
        return transactionCallback.executeInTenant(tenantId, () -> {
            Map<String, Object> row = findOpen(tenantId);
            if (row == null || !"ARCHIVED".equals(row.get("status"))) {
                throw new BusinessException(HttpStatus.CONFLICT,
                        "OFFBOARDING_NOT_ARCHIVED",
                        "The tenant must be archived before purge");
            }
            UUID offboardingId = (UUID) row.get("offboarding_id");
            jdbcTemplate.update("""
                    UPDATE polar_tenant.tenant_offboarding_requests
                    SET status = 'PURGED', purged_at = CURRENT_TIMESTAMP, purged_by = ?,
                        updated_at = CURRENT_TIMESTAMP, row_version = row_version + 1
                    WHERE offboarding_id = ? AND tenant_id = ?
                    """, actorId, offboardingId, tenantId);
            jdbcTemplate.update("""
                    UPDATE polar_tenant.tenant_users
                    SET is_active = FALSE, status = 0, updated_by = ?,
                        updated_at = CURRENT_TIMESTAMP, row_version = row_version + 1
                    WHERE tenant_id = ? AND is_deleted = FALSE
                    """, actorId, tenantId);
            jdbcTemplate.update("""
                    UPDATE polar_auth.auth_refresh_tokens
                    SET revoked_at = CURRENT_TIMESTAMP
                    WHERE tenant_id = ? AND revoked_at IS NULL
                    """, tenantId);
            jdbcTemplate.update("""
                    UPDATE polar_tenant.tenant_tenants
                    SET is_deleted = TRUE, is_active = FALSE, status = 0,
                        deleted_by = ?, deleted_at = CURRENT_TIMESTAMP,
                        updated_by = ?, updated_at = CURRENT_TIMESTAMP,
                        row_version = row_version + 1
                    WHERE tenant_id = ?
                    """, actorId, actorId, tenantId);
            Map<String, Object> metadata = new LinkedHashMap<>();
            metadata.put("tenantId", tenantId.toString());
            metadata.put("offboardingId", offboardingId.toString());
            auditService.recordPlatformEvent(actorId,
                    "TENANT_OFFBOARD_PURGED", "TENANT", tenantId, metadata);
            return toResponse(loadOffboarding(tenantId, offboardingId));
        });
    }

    /**
     * PADM-001: platform admin export is a metadata-only manifest. It contains
     * schema version, row counts, ID-based checksums, non-personal file metadata
     * and a reference to the latest tenant-owned self-export file. It never
     * returns employee, attendance, leave or document content.
     */
    public byte[] exportTenant(UUID tenantId, UUID actorId) {
        if (tenantRepository.findById(tenantId).isEmpty()) {
            throw notFound();
        }
        return transactionCallback.executeInTenant(tenantId, () -> {
            auditService.recordPlatformTenantEvent(tenantId, actorId,
                    "TENANT_EXPORT_REQUESTED", "TENANT", tenantId,
                    Map.of("tenantId", tenantId.toString(), "scope", "PLATFORM_MANIFEST"));
            byte[] payload = buildManifestJson(tenantId).getBytes(StandardCharsets.UTF_8);
            auditService.recordPlatformTenantEvent(tenantId, actorId,
                    "TENANT_EXPORT_COMPLETED", "TENANT", tenantId,
                    Map.of("tenantId", tenantId.toString(), "scope", "PLATFORM_MANIFEST",
                            "bytes", String.valueOf(payload.length)));
            return payload;
        });
    }

    /**
     * Tenant administrator export of the caller's own tenant. The payload is
     * returned to the tenant and stored as a tenant-owned reference file so the
     * offboarding manifest can point at it without exposing its content.
     */
    public byte[] exportOwnTenant(AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        return transactionCallback.executeInTenant(tenantId, () -> {
            auditService.record("TENANT_EXPORT_REQUESTED", "TENANT", tenantId,
                    Map.of("tenantId", tenantId.toString(), "scope", "TENANT"));
            byte[] payload = buildExportPayload(tenantId).getBytes(StandardCharsets.UTF_8);
            String storageKey = fileStorageService.store(tenantId, payload);
            UUID fileId = UUID.randomUUID();
            jdbcTemplate.update("""
                    INSERT INTO polar_sys.sys_files
                        (file_id, tenant_id, owner_type, owner_id, original_filename,
                         content_type, size_bytes, sha256, storage_key,
                         created_by, created_at, updated_by, updated_at)
                    VALUES (?, ?, 'TENANT_SELF_EXPORT', ?, ?, 'application/json', ?, ?, ?,
                            ?, CURRENT_TIMESTAMP, ?, CURRENT_TIMESTAMP)
                    """, fileId, tenantId, tenantId,
                    "tenant-export-" + tenantId + ".json", (long) payload.length,
                    FileStorageService.sha256(payload), storageKey, actorId, actorId);
            Map<String, Object> completed = new LinkedHashMap<>();
            completed.put("tenantId", tenantId.toString());
            completed.put("scope", "TENANT");
            completed.put("bytes", String.valueOf(payload.length));
            completed.put("fileId", fileId.toString());
            auditService.record("TENANT_EXPORT_COMPLETED", "TENANT", tenantId, completed);
            return payload;
        });
    }

    /**
     * D11: suspends a tenant when its offboarding grace period has ended. Runs
     * inside the scheduler's tenant transaction. Returns 1 when the tenant was
     * suspended, otherwise 0.
     */
    public int expireGraceIfDue(UUID tenantId) {
        if (tenantRepository.findById(tenantId).isEmpty()) {
            return 0;
        }
        return transactionCallback.executeInTenant(tenantId, () -> {
            List<Map<String, Object>> due = jdbcTemplate.queryForList("""
                    SELECT offboarding_id
                    FROM polar_tenant.tenant_offboarding_requests
                    WHERE tenant_id = ? AND is_deleted = FALSE
                      AND status = 'SCHEDULED'
                      AND scheduled_archive_at <= CURRENT_TIMESTAMP
                    """, tenantId);
            if (due.isEmpty()) {
                return 0;
            }
            Tenant tenant = tenantRepository.findById(tenantId).orElse(null);
            if (tenant == null || tenant.getStatus() == Tenant.STATUS_SUSPENDED) {
                return 0;
            }
            UUID system = ActorIds.system();
            short previousStatus = tenant.getStatus();
            String reason = "Offboarding grace period ended";
            tenant.changeStatus(Tenant.STATUS_SUSPENDED, system);
            tenantRepository.saveAndFlush(tenant);
            statusHistoryRepository.saveAndFlush(new TenantStatusHistory(
                    tenantId, previousStatus, Tenant.STATUS_SUSPENDED, reason, system));
            jdbcTemplate.update("""
                    UPDATE polar_auth.auth_refresh_tokens
                    SET revoked_at = CURRENT_TIMESTAMP
                    WHERE tenant_id = ? AND revoked_at IS NULL
                    """, tenantId);
            Map<String, Object> metadata = new LinkedHashMap<>();
            metadata.put("tenantId", tenantId.toString());
            metadata.put("reason", "OFFBOARDING_GRACE_EXPIRED");
            metadata.put("offboardingId", ((UUID) due.get(0).get("offboarding_id")).toString());
            auditService.recordSystem(tenantId, "TENANT_SUSPENDED", "TENANT", tenantId, metadata);
            auditService.recordPlatformSystemEvent("TENANT_SUSPENDED", "TENANT", tenantId, metadata);
            // G-12: offboarding closes the billing subscription and records the reason.
            int cancelled = jdbcTemplate.update("""
                    UPDATE polar_tenant.tenant_subscriptions
                    SET subscription_status = 'CANCELLED', cancel_at_period_end = TRUE,
                        cancellation_reason = ?, cancelled_at = CURRENT_TIMESTAMP,
                        updated_by = ?, updated_at = CURRENT_TIMESTAMP,
                        row_version = row_version + 1
                    WHERE tenant_id = ? AND is_deleted = FALSE
                      AND subscription_status IN ('TRIAL', 'ACTIVE', 'PAST_DUE')
                    """, "Offboarding grace period ended", system, tenantId);
            // G-11: offboarding revokes any auto-pay mandate and pending debit.
            autopayService.revokeInCurrentTx(tenantId, "OFFBOARDING", system,
                    "AUTOPAY_REVOKED_CANCELLATION");
            if (cancelled > 0) {
                Map<String, Object> cancelMeta = new LinkedHashMap<>();
                cancelMeta.put("tenantId", tenantId.toString());
                cancelMeta.put("reason", "OFFBOARDING_GRACE_EXPIRED");
                cancelMeta.put("offboardingId", ((UUID) due.get(0).get("offboarding_id")).toString());
                auditService.recordSystem(tenantId, "SUBSCRIPTION_CANCELLED", "TENANT",
                        tenantId, cancelMeta);
                auditService.recordPlatformSystemEvent("SUBSCRIPTION_CANCELLED", "TENANT",
                        tenantId, cancelMeta);
            }
            notifyAdmins(tenantId, "TENANT_SUSPENDED",
                    "Tenant suspended",
                    "The offboarding grace period for your tenant has ended. Access has been suspended.",
                    "/dashboard/settings/subscription");
            return 1;
        });
    }

    private String buildManifestJson(UUID tenantId) {
        Map<String, Object> manifest = new LinkedHashMap<>();
        manifest.put("schemaVersion", "platform-manifest/v1");
        manifest.put("generatedAt", Instant.now().toString());
        manifest.put("tenantId", tenantId.toString());
        manifest.put("purpose", "METADATA_ONLY");

        Map<String, Object> counts = new LinkedHashMap<>();
        Map<String, Object> checksums = new LinkedHashMap<>();
        addSectionMetadata(counts, checksums, tenantId, "organizationProfile",
                "polar_org.org_organization_profiles", "organization_profile_id", "is_deleted = FALSE");
        addSectionMetadata(counts, checksums, tenantId, "employees",
                "polar_emp.emp_employees", "employee_id", "TRUE");
        addSectionMetadata(counts, checksums, tenantId, "branches",
                "polar_org.org_branches", "branch_id", "is_deleted = FALSE");
        addSectionMetadata(counts, checksums, tenantId, "departments",
                "polar_org.org_departments", "department_id", "is_deleted = FALSE");
        addSectionMetadata(counts, checksums, tenantId, "attendance",
                "polar_att.att_records", "attendance_id", "is_deleted = FALSE");
        addSectionMetadata(counts, checksums, tenantId, "leaveRequests",
                "polar_lev.lev_leave_requests", "leave_request_id", "is_deleted = FALSE");
        addSectionMetadata(counts, checksums, tenantId, "documents",
                "polar_emp.emp_employee_documents", "employee_document_id", "is_deleted = FALSE");
        addSectionMetadata(counts, checksums, tenantId, "documentFiles",
                "polar_sys.sys_files", "file_id",
                "owner_type = 'EMPLOYEE_DOCUMENT' AND is_deleted = FALSE");
        addSectionMetadata(counts, checksums, tenantId, "reportSchedules",
                "polar_sys.sys_report_schedules", "schedule_id", "TRUE");
        addSectionMetadata(counts, checksums, tenantId, "subscriptions",
                "polar_tenant.tenant_subscriptions", "subscription_id", "is_deleted = FALSE");

        // Non-personal file metadata only: no file name and no employee id.
        List<Map<String, Object>> files = queryRows("""
                SELECT file_id AS "fileId", owner_type AS "ownerType",
                       content_type AS "contentType", size_bytes AS "sizeBytes", sha256
                FROM polar_sys.sys_files
                WHERE tenant_id = ?
                  AND owner_type IN ('EMPLOYEE_DOCUMENT', 'EMPLOYEE_PHOTO', 'ORG_LOGO')
                  AND is_deleted = FALSE
                ORDER BY created_at, file_id
                LIMIT %d
                """.formatted(ROW_CAP), tenantId);

        manifest.put("counts", counts);
        manifest.put("checksums", checksums);
        manifest.put("files", files);
        manifest.put("tenantExport", tenantExportReference(tenantId));
        try {
            return objectMapper.writeValueAsString(manifest);
        } catch (RuntimeException exception) {
            throw new BusinessException(HttpStatus.INTERNAL_SERVER_ERROR,
                    "TENANT_EXPORT_FAILED", "Unable to build the tenant manifest");
        }
    }

    private void addSectionMetadata(
            Map<String, Object> counts,
            Map<String, Object> checksums,
            UUID tenantId,
            String section,
            String table,
            String idColumn,
            String whereClause) {
        Long count = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM " + table + " WHERE tenant_id = ? AND " + whereClause,
                Long.class, tenantId);
        List<UUID> ids = jdbcTemplate.queryForList(
                "SELECT " + idColumn + " FROM " + table + " WHERE tenant_id = ? AND "
                        + whereClause + " ORDER BY " + idColumn,
                UUID.class, tenantId);
        counts.put(section, count == null ? 0L : count);
        checksums.put(section, "sha256:" + sha256OfIds(ids));
    }

    private String sha256OfIds(List<UUID> ids) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            for (UUID id : ids) {
                digest.update(id.toString().getBytes(StandardCharsets.UTF_8));
                digest.update((byte) '\n');
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is not available", exception);
        }
    }

    private Map<String, Object> tenantExportReference(UUID tenantId) {
        List<Map<String, Object>> rows = queryRows("""
                SELECT file_id AS "fileId", content_type AS "contentType",
                       size_bytes AS "sizeBytes", sha256, created_at AS "createdAt"
                FROM polar_sys.sys_files
                WHERE tenant_id = ? AND owner_type = 'TENANT_SELF_EXPORT'
                  AND is_deleted = FALSE
                ORDER BY created_at DESC, file_id DESC
                LIMIT 1
                """, tenantId);
        return rows.isEmpty() ? null : rows.get(0);
    }

    private String buildExportPayload(UUID tenantId) {
        Map<String, Object> packageData = new LinkedHashMap<>();
        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("generatedAt", Instant.now().toString());
        metadata.put("tenantId", tenantId.toString());
        metadata.put("rowCap", ROW_CAP);
        metadata.put("sources", List.of(
                Map.of("section", "organizationProfile", "source", "polar_org.org_organization_profiles"),
                Map.of("section", "employees", "source", "polar_emp.emp_employees"),
                Map.of("section", "branches", "source", "polar_org.org_branches"),
                Map.of("section", "departments", "source", "polar_org.org_departments"),
                Map.of("section", "attendance", "source", "polar_att.att_records"),
                Map.of("section", "leaveRequests", "source", "polar_lev.lev_leave_requests"),
                Map.of("section", "documents", "source", "polar_emp.emp_employee_documents"),
                Map.of("section", "documentFiles", "source", "polar_sys.sys_files",
                        "content", "base64"),
                Map.of("section", "reportSchedules", "source", "polar_sys.sys_report_schedules"),
                Map.of("section", "subscriptions", "source", "polar_tenant.tenant_subscriptions")));

        Map<String, Object> sections = new LinkedHashMap<>();
        Map<String, Integer> counts = new LinkedHashMap<>();
        List<String> truncatedSections = new ArrayList<>();
        sections.put("organizationProfile", cappedRows("organizationProfile", truncatedSections, """
                SELECT legal_name AS "legalName", business_email AS "businessEmail",
                       contact_number AS "contactNumber", city, state, country,
                       currency, timezone
                FROM polar_org.org_organization_profiles
                WHERE tenant_id = ? AND is_deleted = FALSE LIMIT %d
                """.formatted(ROW_CAP + 1), tenantId));
        sections.put("employees", cappedRows("employees", truncatedSections, """
                SELECT employee_id AS "employeeId", employee_code AS "employeeCode",
                       first_name AS "firstName", middle_name AS "middleName",
                       last_name AS "lastName", official_email AS "officialEmail",
                       personal_email AS "personalEmail", contact_number AS "contactNumber",
                       date_of_joining AS "dateOfJoining", employment_status AS "employmentStatus",
                       department_id AS "departmentId", designation_id AS "designationId",
                       work_location_id AS "workLocationId", is_deleted AS "deleted"
                FROM polar_emp.emp_employees
                WHERE tenant_id = ? ORDER BY employee_code LIMIT %d
                """.formatted(ROW_CAP + 1), tenantId));
        sections.put("branches", cappedRows("branches", truncatedSections, """
                SELECT branch_id AS "branchId", branch_code AS "branchCode",
                       branch_name AS "branchName", city, state
                FROM polar_org.org_branches
                WHERE tenant_id = ? AND is_deleted = FALSE LIMIT %d
                """.formatted(ROW_CAP + 1), tenantId));
        sections.put("departments", cappedRows("departments", truncatedSections, """
                SELECT department_id AS "departmentId", department_code AS "departmentCode",
                       department_name AS "departmentName"
                FROM polar_org.org_departments
                WHERE tenant_id = ? AND is_deleted = FALSE LIMIT %d
                """.formatted(ROW_CAP + 1), tenantId));
        sections.put("attendance", cappedRows("attendance", truncatedSections, """
                SELECT attendance_id AS "attendanceId", employee_id AS "employeeId",
                       attendance_date AS "attendanceDate", attendance_status AS "attendanceStatus",
                       check_in_at AS "checkInAt", check_out_at AS "checkOutAt",
                       worked_minutes AS "workedMinutes"
                FROM polar_att.att_records
                WHERE tenant_id = ? ORDER BY attendance_date DESC LIMIT %d
                """.formatted(ROW_CAP + 1), tenantId));
        sections.put("leaveRequests", cappedRows("leaveRequests", truncatedSections, """
                SELECT leave_request_id AS "leaveRequestId", employee_id AS "employeeId",
                       leave_type_id AS "leaveTypeId", start_date AS "startDate",
                       end_date AS "endDate", total_days AS "totalDays", reason,
                       request_status AS "requestStatus"
                FROM polar_lev.lev_leave_requests
                WHERE tenant_id = ? ORDER BY applied_at DESC LIMIT %d
                """.formatted(ROW_CAP + 1), tenantId));
        sections.put("documents", cappedRows("documents", truncatedSections, """
                SELECT employee_document_id AS "documentId", employee_id AS "employeeId",
                       document_type AS "documentType", document_name AS "documentName",
                       document_url AS "documentUrl", issued_date AS "issuedDate",
                       expiry_date AS "expiryDate"
                FROM polar_emp.emp_employee_documents
                WHERE tenant_id = ? AND is_deleted = FALSE
                ORDER BY created_at DESC LIMIT %d
                """.formatted(ROW_CAP + 1), tenantId));

        List<Map<String, Object>> documentFileRows = queryRows("""
                SELECT file_id AS "fileId", owner_type AS "ownerType", owner_id AS "ownerId",
                       original_filename AS "fileName", content_type AS "contentType",
                       size_bytes AS "sizeBytes", sha256, created_at AS "uploadedAt",
                       storage_key AS "storageKey"
                FROM polar_sys.sys_files
                WHERE tenant_id = ? AND owner_type = 'EMPLOYEE_DOCUMENT' AND is_deleted = FALSE
                ORDER BY created_at DESC LIMIT %d
                """.formatted(ROW_CAP + 1), tenantId);
        boolean documentsCapped = documentFileRows.size() > ROW_CAP;
        if (documentsCapped) {
            documentFileRows = new ArrayList<>(documentFileRows.subList(0, ROW_CAP));
        }
        boolean contentMissing = false;
        List<Map<String, Object>> documentFiles = new ArrayList<>();
        for (Map<String, Object> row : documentFileRows) {
            Map<String, Object> copy = new LinkedHashMap<>(row);
            Object key = copy.remove("storageKey");
            String contentBase64 = null;
            boolean missing = true;
            if (key != null) {
                try {
                    byte[] bytes = fileStorageService.read(key.toString());
                    contentBase64 = Base64.getEncoder().encodeToString(bytes);
                    missing = false;
                } catch (BusinessException exception) {
                    contentMissing = true;
                }
            } else {
                contentMissing = true;
            }
            copy.put("contentBase64", contentBase64);
            copy.put("contentMissing", missing);
            documentFiles.add(copy);
        }
        if (documentsCapped || contentMissing) {
            truncatedSections.add("documentFiles");
        }
        sections.put("documentFiles", documentFiles);
        sections.put("reportSchedules", cappedRows("reportSchedules", truncatedSections, """
                SELECT schedule_id AS "scheduleId", report_code AS "reportCode",
                       format, frequency, recipients, active,
                       next_run_at AS "nextRunAt", created_at AS "createdAt"
                FROM polar_sys.sys_report_schedules
                WHERE tenant_id = ? ORDER BY created_at DESC LIMIT %d
                """.formatted(ROW_CAP + 1), tenantId));
        sections.put("subscriptions", cappedRows("subscriptions", truncatedSections, """
                SELECT subscription_id AS "subscriptionId", plan_id AS "planId",
                       subscription_status AS "status",
                       current_period_start AS "periodStart",
                       current_period_end AS "periodEnd"
                FROM polar_tenant.tenant_subscriptions
                WHERE tenant_id = ? AND is_deleted = FALSE LIMIT %d
                """.formatted(ROW_CAP + 1), tenantId));

        for (Map.Entry<String, Object> entry : sections.entrySet()) {
            Object value = entry.getValue();
            counts.put(entry.getKey(), value instanceof List<?> list ? list.size() : 0);
        }
        metadata.put("sectionCounts", counts);
        metadata.put("truncated", !truncatedSections.isEmpty());
        metadata.put("complete", truncatedSections.isEmpty());
        metadata.put("truncatedSections", truncatedSections);
        metadata.put("missingFileContent", contentMissing);
        packageData.put("metadata", metadata);
        packageData.put("sections", sections);
        try {
            return objectMapper.writeValueAsString(packageData);
        } catch (RuntimeException exception) {
            throw new BusinessException(HttpStatus.INTERNAL_SERVER_ERROR,
                    "TENANT_EXPORT_FAILED", "Unable to build the tenant export");
        }
    }

    private List<Map<String, Object>> cappedRows(
            String section, List<String> truncatedSections, String sql, Object... args) {
        List<Map<String, Object>> rows = queryRows(sql, args);
        if (rows.size() > ROW_CAP) {
            if (!truncatedSections.contains(section)) {
                truncatedSections.add(section);
            }
            return new ArrayList<>(rows.subList(0, ROW_CAP));
        }
        return rows;
    }

    private List<Map<String, Object>> queryRows(String sql, Object... args) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(sql, args);
        List<Map<String, Object>> normalized = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            Map<String, Object> copy = new LinkedHashMap<>();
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
                }
                copy.put(entry.getKey(), value);
            }
            normalized.add(copy);
        }
        return normalized;
    }

    private void notifyAdmins(UUID tenantId, String templateCode, String title, String body,
                              String actionUrl) {
        List<UUID> admins = jdbcTemplate.queryForList("""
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
        for (UUID adminId : admins) {
            jdbcTemplate.update("""
                    INSERT INTO polar_notif.notif_notifications
                        (notification_id, tenant_id, user_id, template_code, title, body,
                         entity_type, entity_id, action_url, is_read, created_at)
                    VALUES (gen_random_uuid(), ?, ?, ?, ?, ?, 'TENANT', ?, ?, FALSE,
                            CURRENT_TIMESTAMP)
                    ON CONFLICT DO NOTHING
                    """, tenantId, adminId, templateCode, title, body, tenantId, actionUrl);
        }
    }

    private Map<String, Object> findOpen(UUID tenantId) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList("""
                SELECT offboarding_id, status, scheduled_archive_at
                FROM polar_tenant.tenant_offboarding_requests
                WHERE tenant_id = ? AND is_deleted = FALSE
                  AND status IN ('SCHEDULED', 'ARCHIVED')
                ORDER BY created_at DESC LIMIT 1
                """, tenantId);
        return rows.isEmpty() ? null : rows.get(0);
    }

    private Map<String, Object> loadOffboarding(UUID tenantId, UUID offboardingId) {
        return jdbcTemplate.queryForMap("""
                SELECT offboarding_id, tenant_id, requested_by, reason, grace_days, close_date,
                       scheduled_archive_at, status, archived_at, archive_file_id, purged_at,
                       created_at
                FROM polar_tenant.tenant_offboarding_requests
                WHERE tenant_id = ? AND offboarding_id = ? AND is_deleted = FALSE
                """, tenantId, offboardingId);
    }

    private TenantOffboardingResponse mapRow(java.sql.ResultSet rs) throws java.sql.SQLException {
        Timestamp created = rs.getTimestamp("created_at");
        Timestamp scheduled = rs.getTimestamp("scheduled_archive_at");
        Timestamp archived = rs.getTimestamp("archived_at");
        Timestamp purged = rs.getTimestamp("purged_at");
        return new TenantOffboardingResponse(
                rs.getObject("offboarding_id", UUID.class),
                rs.getObject("tenant_id", UUID.class),
                rs.getString("status"),
                rs.getString("reason"),
                rs.getInt("grace_days"),
                rs.getDate("close_date").toLocalDate(),
                scheduled == null ? null : scheduled.toInstant(),
                archived == null ? null : archived.toInstant(),
                rs.getObject("archive_file_id", UUID.class),
                purged == null ? null : purged.toInstant(),
                rs.getObject("requested_by", UUID.class),
                created == null ? null : created.toInstant());
    }

    private TenantOffboardingResponse toResponse(Map<String, Object> row) {
        Timestamp created = (Timestamp) row.get("created_at");
        Timestamp scheduled = (Timestamp) row.get("scheduled_archive_at");
        Timestamp archived = (Timestamp) row.get("archived_at");
        Timestamp purged = (Timestamp) row.get("purged_at");
        return new TenantOffboardingResponse(
                (UUID) row.get("offboarding_id"),
                (UUID) row.get("tenant_id"),
                row.get("status").toString(),
                row.get("reason").toString(),
                ((Number) row.get("grace_days")).intValue(),
                ((java.sql.Date) row.get("close_date")).toLocalDate(),
                scheduled == null ? null : scheduled.toInstant(),
                archived == null ? null : archived.toInstant(),
                (UUID) row.get("archive_file_id"),
                purged == null ? null : purged.toInstant(),
                (UUID) row.get("requested_by"),
                created == null ? null : created.toInstant());
    }

    private BusinessException notFound() {
        return new BusinessException(HttpStatus.NOT_FOUND,
                "TENANT_NOT_FOUND", "Tenant was not found");
    }

    /** Small holder so the service does not need a system actor constant elsewhere. */
    private static final class ActorIds {
        private static UUID system() {
            return UUID.fromString("00000000-0000-0000-0000-000000000000");
        }
    }

}
