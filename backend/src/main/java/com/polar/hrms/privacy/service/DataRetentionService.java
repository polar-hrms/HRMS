package com.polar.hrms.privacy.service;

import com.polar.hrms.audit.service.AuditService;
import com.polar.hrms.common.audit.AuditActor;
import com.polar.hrms.exception.BusinessException;
import com.polar.hrms.privacy.dto.RetentionDtos.RetentionCategoryResponse;
import com.polar.hrms.privacy.dto.RetentionDtos.RetentionCategoryUpdate;
import com.polar.hrms.privacy.dto.RetentionDtos.RetentionDryRunCategory;
import com.polar.hrms.privacy.dto.RetentionDtos.RetentionDryRunResponse;
import com.polar.hrms.privacy.dto.RetentionDtos.RetentionJobRunResponse;
import com.polar.hrms.privacy.dto.RetentionDtos.RetentionPolicyUpdateRequest;
import com.polar.hrms.privacy.dto.RetentionDtos.RetentionSettingsResponse;
import com.polar.hrms.privacy.entity.RetentionPolicy;
import com.polar.hrms.privacy.repository.RetentionPolicyRepository;
import com.polar.hrms.scheduler.config.DataRetentionProperties;
import com.polar.hrms.scheduler.entity.JobRun;
import com.polar.hrms.scheduler.repository.JobRunRepository;
import com.polar.hrms.security.AuthenticatedUser;
import com.polar.hrms.storage.FileStorageService;
import com.polar.hrms.tenant.PlatformAdminTransactionCallback;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * GAP-M10-04: tenant/platform retention configuration and per-category purge
 * job (dry-run by default per owner decision 4).
 */
@Service
public class DataRetentionService {

    private static final Set<String> ALLOWED_ACTIONS = Set.of("DELETE", "ANONYMIZE");

    private final RetentionPolicyRepository policyRepository;
    private final JobRunRepository jobRunRepository;
    private final TenantAwareTransactionCallback transactionCallback;
    private final PlatformAdminTransactionCallback platformAdminCallback;
    private final AuditActor auditActor;
    private final AuditService auditService;
    private final DataRetentionProperties properties;
    private final JdbcTemplate jdbcTemplate;
    private final FileStorageService fileStorageService;

    public DataRetentionService(
            RetentionPolicyRepository policyRepository,
            JobRunRepository jobRunRepository,
            TenantAwareTransactionCallback transactionCallback,
            PlatformAdminTransactionCallback platformAdminCallback,
            AuditActor auditActor,
            AuditService auditService,
            DataRetentionProperties properties,
            JdbcTemplate jdbcTemplate,
            FileStorageService fileStorageService) {
        this.policyRepository = policyRepository;
        this.jobRunRepository = jobRunRepository;
        this.transactionCallback = transactionCallback;
        this.platformAdminCallback = platformAdminCallback;
        this.auditActor = auditActor;
        this.auditService = auditService;
        this.properties = properties;
        this.jdbcTemplate = jdbcTemplate;
        this.fileStorageService = fileStorageService;
    }

    public RetentionSettingsResponse getTenantSettings(AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        return transactionCallback.executeInTenant(tenantId, () -> buildTenantSettings(tenantId));
    }

    public RetentionSettingsResponse updateTenantSettings(
            RetentionPolicyUpdateRequest request, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        Map<String, RetentionCategoryUpdate> updates = requireUpdates(request);
        return transactionCallback.executeInTenant(tenantId, () -> {
            List<String> changed = new ArrayList<>();
            for (Map.Entry<String, RetentionCategoryUpdate> entry : updates.entrySet()) {
                String category = normalizeCategory(entry.getKey());
                RetentionPolicy platform = policyRepository
                        .findFirstByTenantIdIsNullAndCategoryAndIsDeletedFalse(category)
                        .orElseThrow(() -> invalidCategory(category));
                RetentionCategoryUpdate update = entry.getValue();
                if (update == null || update.retentionDays() == null) {
                    throw new BusinessException(
                            HttpStatus.BAD_REQUEST,
                            "VALIDATION_ERROR",
                            "Retention days is required for " + category);
                }
                int days = update.retentionDays();
                if (days < platform.getRetentionDays()) {
                    throw new BusinessException(
                            HttpStatus.BAD_REQUEST,
                            "RETENTION_BELOW_MINIMUM",
                            "Retention for " + category + " cannot be shorter than the platform "
                                    + "minimum of " + platform.getRetentionDays() + " days");
                }
                RetentionPolicy existing = policyRepository
                        .findFirstByTenantIdAndCategoryAndIsDeletedFalse(tenantId, category)
                        .orElse(null);
                String action = resolveAction(
                        update.action(), existing == null ? platform.getAction() : existing.getAction());
                boolean legalHold = update.legalHold() != null
                        ? update.legalHold()
                        : existing != null && existing.isLegalHold();
                RetentionPolicy policy;
                if (existing == null) {
                    policy = new RetentionPolicy(
                            tenantId, category, days, action, legalHold, actorId);
                } else {
                    existing.update(days, action, legalHold, actorId);
                    policy = existing;
                }
                policyRepository.saveAndFlush(policy);
                changed.add(category + ":" + days + ":" + action + ":" + legalHold);
            }
            auditService.record("RETENTION_CONFIG_UPDATED", "RETENTION_POLICY", null,
                    Map.of("scope", "TENANT", "changes", String.join(",", changed)));
            return buildTenantSettings(tenantId);
        });
    }

    public RetentionDryRunResponse dryRunTenant(AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        return transactionCallback.executeInTenant(tenantId, () -> {
            RetentionSettingsResponse settings = buildTenantSettings(tenantId);
            List<RetentionDryRunCategory> rows = new ArrayList<>();
            int total = 0;
            Instant now = Instant.now();
            for (RetentionCategoryResponse category : settings.categories()) {
                Instant cutoff = now.minus(category.effectiveDays(), ChronoUnit.DAYS);
                int count = countCandidates(tenantId, category.category(), cutoff);
                rows.add(new RetentionDryRunCategory(
                        category.category(),
                        category.action(),
                        category.legalHold(),
                        category.effectiveDays(),
                        cutoff,
                        count));
                total += count;
            }
            return new RetentionDryRunResponse(now, properties.isDryRun(), total, rows);
        });
    }

    public RetentionSettingsResponse getPlatformSettings(AuthenticatedUser principal) {
        return platformAdminCallback.execute(this::buildPlatformSettings);
    }

    public RetentionSettingsResponse updatePlatformSettings(
            RetentionPolicyUpdateRequest request, AuthenticatedUser principal) {
        Map<String, RetentionCategoryUpdate> updates = requireUpdates(request);
        UUID actorId = principal.userId();
        return platformAdminCallback.execute(() -> {
            List<String> changed = new ArrayList<>();
            for (Map.Entry<String, RetentionCategoryUpdate> entry : updates.entrySet()) {
                String category = normalizeCategory(entry.getKey());
                RetentionPolicy policy = policyRepository
                        .findFirstByTenantIdIsNullAndCategoryAndIsDeletedFalse(category)
                        .orElseThrow(() -> invalidCategory(category));
                RetentionCategoryUpdate update = entry.getValue();
                if (update == null || update.retentionDays() == null) {
                    throw new BusinessException(
                            HttpStatus.BAD_REQUEST,
                            "VALIDATION_ERROR",
                            "Retention days is required for " + category);
                }
                if (update.retentionDays() < 1) {
                    throw new BusinessException(
                            HttpStatus.BAD_REQUEST,
                            "VALIDATION_ERROR",
                            "Retention days must be at least 1");
                }
                String action = resolveAction(update.action(), policy.getAction());
                boolean legalHold = update.legalHold() != null
                        ? update.legalHold()
                        : policy.isLegalHold();
                policy.update(update.retentionDays(), action, legalHold, actorId);
                policyRepository.saveAndFlush(policy);
                changed.add(category + ":" + update.retentionDays());
            }
            UUID firstPolicyId = policyRepository
                    .findFirstByTenantIdIsNullAndCategoryAndIsDeletedFalse(
                            normalizeCategory(updates.keySet().iterator().next()))
                    .map(RetentionPolicy::getPolicyId)
                    .orElse(null);
            auditService.recordPlatformEvent(actorId, "RETENTION_CONFIG_UPDATED",
                    "RETENTION_POLICY", firstPolicyId,
                    Map.of("scope", "PLATFORM", "changes", String.join(",", changed)));
            return buildPlatformSettings();
        });
    }

    /**
     * Runs inside the caller's tenant transaction (TenantJobRunner). Dry-run
     * default counts candidates and writes only the completion audit event.
     */
    public int runForTenant(UUID tenantId) {
        RetentionSettingsResponse settings = buildTenantSettings(tenantId);
        boolean dryRun = properties.isDryRun();
        Instant now = Instant.now();
        Map<String, Integer> counts = new LinkedHashMap<>();
        List<String> held = new ArrayList<>();
        int total = 0;
        for (RetentionCategoryResponse category : settings.categories()) {
            if (category.legalHold()) {
                held.add(category.category());
                continue;
            }
            Instant cutoff = now.minus(category.effectiveDays(), ChronoUnit.DAYS);
            int affected = dryRun
                    ? countCandidates(tenantId, category.category(), cutoff)
                    : purgeCategory(tenantId, category.category(), cutoff);
            counts.put(category.category(), affected);
            total += affected;
        }
        auditService.recordSystem(tenantId, "RETENTION_PURGE_COMPLETED", "JOB_RUN", null,
                Map.of(
                        "jobName", JobRun.DATA_RETENTION,
                        "dryRun", String.valueOf(dryRun),
                        "total", total,
                        "categories", String.join(",", counts.keySet()),
                        "heldCategories", String.join(",", held),
                        "counts", counts.toString()));
        return total;
    }

    private int purgeCategory(UUID tenantId, String category, Instant cutoff) {
        Timestamp cutoffTimestamp = Timestamp.from(cutoff);
        LocalDate cutoffDate = LocalDate.ofInstant(cutoff, ZoneOffset.UTC);
        UUID system = JobRun.SYSTEM_ACTOR;
        return switch (category) {
            case "EMPLOYEES" -> {
                List<String> photoKeys = jdbcTemplate.queryForList("""
                        SELECT sf.storage_key
                        FROM polar_sys.sys_files sf
                        JOIN polar_emp.emp_employees e
                          ON e.tenant_id = sf.tenant_id AND e.employee_id = sf.owner_id
                        WHERE sf.tenant_id = ? AND sf.owner_type = 'EMPLOYEE_PHOTO'
                          AND sf.is_deleted = FALSE AND e.is_deleted = FALSE
                          AND e.employment_status IN ('INACTIVE', 'TERMINATED')
                          AND e.updated_at < ?
                        """, String.class, tenantId, cutoffTimestamp);
                jdbcTemplate.update("""
                        UPDATE polar_sys.sys_files sf
                        SET original_filename = '[REDACTED]', is_deleted = TRUE,
                            deleted_by = ?, deleted_at = CURRENT_TIMESTAMP,
                            updated_by = ?, updated_at = CURRENT_TIMESTAMP,
                            row_version = sf.row_version + 1
                        FROM polar_emp.emp_employees e
                        WHERE sf.tenant_id = ? AND sf.owner_type = 'EMPLOYEE_PHOTO'
                          AND sf.is_deleted = FALSE
                          AND e.tenant_id = sf.tenant_id AND e.employee_id = sf.owner_id
                          AND e.is_deleted = FALSE
                          AND e.employment_status IN ('INACTIVE', 'TERMINATED')
                          AND e.updated_at < ?
                        """, system, system, tenantId, cutoffTimestamp);
                photoKeys.forEach(fileStorageService::deleteQuietly);
                yield jdbcTemplate.update("""
                        UPDATE polar_emp.emp_employees
                        SET first_name = 'Erased',
                            middle_name = NULL,
                            last_name = 'Employee',
                            date_of_birth = NULL,
                            gender = NULL,
                            personal_email = NULL,
                            official_email = 'erased-' || employee_id || '@erased.invalid',
                            contact_number = NULL,
                            qualification = NULL,
                            work_experience_years = NULL,
                            profile_photo_url = NULL,
                            remarks = 'Anonymised by retention policy',
                            updated_by = ?,
                            updated_at = CURRENT_TIMESTAMP,
                            row_version = row_version + 1
                        WHERE tenant_id = ?
                          AND is_deleted = FALSE
                          AND employment_status IN ('INACTIVE', 'TERMINATED')
                          AND updated_at < ?
                        """, system, tenantId, cutoffTimestamp);
            }
            case "ATTENDANCE" -> {
                int deleted = jdbcTemplate.update("""
                        DELETE FROM polar_att.att_records
                        WHERE tenant_id = ? AND attendance_date < ?
                        """, tenantId, java.sql.Date.valueOf(cutoffDate));
                jdbcTemplate.update("""
                        DELETE FROM polar_att.att_optional_holiday_selections s
                        USING polar_att.att_holidays h
                        WHERE s.tenant_id = ? AND h.tenant_id = s.tenant_id
                          AND s.holiday_id = h.holiday_id AND h.holiday_date < ?
                        """, tenantId, java.sql.Date.valueOf(cutoffDate));
                yield deleted;
            }
            case "LEAVE_REQUESTS" -> jdbcTemplate.update("""
                    DELETE FROM polar_lev.lev_leave_requests
                    WHERE tenant_id = ? AND applied_at < ?
                    """, tenantId, cutoffTimestamp);
            case "EMPLOYEE_DOCUMENTS" -> {
                List<String> fileKeys = jdbcTemplate.queryForList("""
                        SELECT storage_key FROM polar_sys.sys_files
                        WHERE tenant_id = ? AND owner_type = 'EMPLOYEE_DOCUMENT'
                          AND is_deleted = FALSE
                          AND owner_id IN (
                              SELECT employee_document_id FROM polar_emp.emp_employee_documents
                              WHERE tenant_id = ? AND created_at < ?)
                        """, String.class, tenantId, tenantId, cutoffTimestamp);
                jdbcTemplate.update("""
                        DELETE FROM polar_sys.sys_files
                        WHERE tenant_id = ? AND owner_type = 'EMPLOYEE_DOCUMENT'
                          AND owner_id IN (
                              SELECT employee_document_id FROM polar_emp.emp_employee_documents
                              WHERE tenant_id = ? AND created_at < ?)
                        """, tenantId, tenantId, cutoffTimestamp);
                int deleted = jdbcTemplate.update("""
                        DELETE FROM polar_emp.emp_employee_documents
                        WHERE tenant_id = ? AND created_at < ?
                        """, tenantId, cutoffTimestamp);
                fileKeys.forEach(fileStorageService::deleteQuietly);
                yield deleted;
            }
            case "NOTIFICATIONS" -> jdbcTemplate.update("""
                    DELETE FROM polar_notif.notif_notifications
                    WHERE tenant_id = ? AND created_at < ?
                    """, tenantId, cutoffTimestamp);
            case "DATA_EXPORTS" -> jdbcTemplate.update("""
                    DELETE FROM polar_priv.priv_data_exports
                    WHERE tenant_id = ? AND (created_at < ? OR expires_at < ?)
                    """, tenantId, cutoffTimestamp, Timestamp.from(Instant.now()));
            default -> 0;
        };
    }

    private int countCandidates(UUID tenantId, String category, Instant cutoff) {
        Timestamp cutoffTimestamp = Timestamp.from(cutoff);
        LocalDate cutoffDate = LocalDate.ofInstant(cutoff, ZoneOffset.UTC);
        String sql = switch (category) {
            case "EMPLOYEES" -> """
                    SELECT count(*) FROM polar_emp.emp_employees
                    WHERE tenant_id = ? AND is_deleted = FALSE
                      AND employment_status IN ('INACTIVE', 'TERMINATED')
                      AND updated_at < ?
                    """;
            case "ATTENDANCE" -> """
                    SELECT count(*) FROM polar_att.att_records
                    WHERE tenant_id = ? AND attendance_date < ?
                    """;
            case "LEAVE_REQUESTS" -> """
                    SELECT count(*) FROM polar_lev.lev_leave_requests
                    WHERE tenant_id = ? AND applied_at < ?
                    """;
            case "EMPLOYEE_DOCUMENTS" -> """
                    SELECT count(*) FROM polar_emp.emp_employee_documents
                    WHERE tenant_id = ? AND created_at < ?
                    """;
            case "NOTIFICATIONS" -> """
                    SELECT count(*) FROM polar_notif.notif_notifications
                    WHERE tenant_id = ? AND created_at < ?
                    """;
            case "DATA_EXPORTS" -> """
                    SELECT count(*) FROM polar_priv.priv_data_exports
                    WHERE tenant_id = ? AND (created_at < ? OR expires_at < ?)
                    """;
            default -> null;
        };
        if (sql == null) {
            return 0;
        }
        Integer count;
        if ("ATTENDANCE".equals(category)) {
            count = jdbcTemplate.queryForObject(sql, Integer.class, tenantId,
                    java.sql.Date.valueOf(cutoffDate));
        } else if ("DATA_EXPORTS".equals(category)) {
            count = jdbcTemplate.queryForObject(sql, Integer.class, tenantId,
                    cutoffTimestamp, Timestamp.from(Instant.now()));
        } else {
            count = jdbcTemplate.queryForObject(sql, Integer.class, tenantId, cutoffTimestamp);
        }
        return count == null ? 0 : count;
    }

    private RetentionSettingsResponse buildTenantSettings(UUID tenantId) {
        List<RetentionPolicy> platform = policyRepository
                .findByTenantIdIsNullAndIsDeletedFalseOrderByCategoryAsc();
        Map<String, RetentionPolicy> overrides = new LinkedHashMap<>();
        for (RetentionPolicy tenantPolicy : policyRepository
                .findByTenantIdAndIsDeletedFalseOrderByCategoryAsc(tenantId)) {
            overrides.put(tenantPolicy.getCategory(), tenantPolicy);
        }
        List<RetentionCategoryResponse> categories = new ArrayList<>();
        for (RetentionPolicy floor : platform) {
            RetentionPolicy override = overrides.get(floor.getCategory());
            int effective = override == null ? floor.getRetentionDays() : override.getRetentionDays();
            categories.add(new RetentionCategoryResponse(
                    floor.getCategory(),
                    floor.getRetentionDays(),
                    override == null ? null : override.getRetentionDays(),
                    effective,
                    override == null ? floor.getAction() : override.getAction(),
                    override == null ? floor.isLegalHold() : override.isLegalHold(),
                    override == null ? floor.getUpdatedAt() : override.getUpdatedAt()));
        }
        return new RetentionSettingsResponse(
                properties.isDryRun(),
                categories,
                lastRun(tenantId));
    }

    private RetentionSettingsResponse buildPlatformSettings() {
        List<RetentionCategoryResponse> categories = policyRepository
                .findByTenantIdIsNullAndIsDeletedFalseOrderByCategoryAsc()
                .stream()
                .map(policy -> new RetentionCategoryResponse(
                        policy.getCategory(),
                        policy.getRetentionDays(),
                        null,
                        policy.getRetentionDays(),
                        policy.getAction(),
                        policy.isLegalHold(),
                        policy.getUpdatedAt()))
                .toList();
        return new RetentionSettingsResponse(properties.isDryRun(), categories, null);
    }

    private RetentionJobRunResponse lastRun(UUID tenantId) {
        return jobRunRepository
                .findTopByTenantIdAndJobNameOrderByStartedAtDesc(tenantId, JobRun.DATA_RETENTION)
                .map(this::toJobRunResponse)
                .orElse(null);
    }

    private RetentionJobRunResponse toJobRunResponse(JobRun run) {
        return new RetentionJobRunResponse(
                run.getJobRunId(),
                run.getJobName(),
                run.getStatus(),
                run.getProcessedCount(),
                run.getStartedAt(),
                run.getFinishedAt(),
                run.getErrorMessage());
    }

    private Map<String, RetentionCategoryUpdate> requireUpdates(
            RetentionPolicyUpdateRequest request) {
        if (request == null || request.categories() == null || request.categories().isEmpty()) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "VALIDATION_ERROR",
                    "At least one retention category is required");
        }
        return request.categories();
    }

    private String normalizeCategory(String category) {
        if (category == null || category.isBlank()) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "VALIDATION_ERROR",
                    "Retention category is required");
        }
        return category.trim().toUpperCase(Locale.ROOT);
    }

    private String resolveAction(String requested, String fallback) {
        if (requested == null || requested.isBlank()) {
            return fallback;
        }
        String action = requested.trim().toUpperCase(Locale.ROOT);
        if (!ALLOWED_ACTIONS.contains(action)) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "VALIDATION_ERROR",
                    "Retention action must be DELETE or ANONYMIZE");
        }
        return action;
    }

    private BusinessException invalidCategory(String category) {
        return new BusinessException(
                HttpStatus.BAD_REQUEST,
                "INVALID_RETENTION_CATEGORY",
                "Unknown retention category: " + category);
    }
}
