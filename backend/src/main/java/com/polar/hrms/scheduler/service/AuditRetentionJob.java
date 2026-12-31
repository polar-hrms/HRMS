package com.polar.hrms.scheduler.service;

import com.polar.hrms.audit.service.AuditService;
import com.polar.hrms.scheduler.config.AuditRetentionProperties;
import com.polar.hrms.scheduler.entity.JobRun;
import jakarta.persistence.EntityManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Deletes tenant audit events older than the configured retention window
 * (GAP-012).
 *
 * <p>The append-only guarantee is unchanged for every request path. The
 * database trigger only permits DELETE while the transaction-local
 * {@code app.audit_purge} flag is on, and this job is its only setter. Deletes
 * are batched so the first run over a long-lived log does not build one
 * unbounded statement; the whole job still runs in the tenant transaction that
 * {@link TenantJobRunner} owns.</p>
 *
 * <p>Platform-level events ({@code tenant_id IS NULL}) are not touched: this is
 * a per-tenant job under tenant RLS, and platform audit history has its own
 * operator review rather than a tenant retention window.</p>
 *
 * <p>GAP-M10-07 / owner decision 5: the 365-day default is kept, but security
 * and workflow actions are exempt from the short purge so authentication,
 * tenant lifecycle, role, approval, privacy and retention evidence survives.
 * The exempt set is fixed in {@link #EXEMPT_ACTIONS} and documented in
 * {@code OPERATIONS.md}.</p>
 */
@Component
public class AuditRetentionJob implements TenantJob {

    static final int BATCH_SIZE = 5_000;

    /**
     * Security and workflow actions kept regardless of the retention window.
     * Any action not listed here is purged after the configured period.
     */
    public static final List<String> EXEMPT_ACTIONS = List.of(
            "TENANT_CREATED", "TENANT_SUSPENDED", "TENANT_ACTIVATED", "TENANT_DELETED",
            "AUTH_LOGIN_SUCCESS", "AUTH_LOGIN_FAILED", "AUTH_LOCKED", "AUTH_LOGOUT",
            "AUTH_PASSWORD_RESET_REQUESTED", "AUTH_PASSWORD_RESET",
            "AUTH_EMAIL_VERIFIED", "AUTH_EMAIL_VERIFICATION_RESENT", "AUTH_UNLOCKED",
            "AUTH_MFA_ENROLLED", "AUTH_MFA_VERIFIED", "AUTH_MFA_DISABLED", "AUTH_MFA_RESET",
            "ROLE_CHANGED", "SCHEDULER_JOB_TRIGGERED",
            "AUDIT_RETENTION_PURGE", "RETENTION_CONFIG_UPDATED", "RETENTION_PURGE_COMPLETED",
            "LEAVE_APPLIED", "LEAVE_APPROVED", "LEAVE_REJECTED", "LEAVE_CANCELLED",
            "LEAVE_APPROVAL_STAGE_APPROVED", "LEAVE_APPROVAL_OVERRIDDEN",
            "ATTENDANCE_REGULARIZATION_SUBMITTED", "ATTENDANCE_REGULARIZATION_APPROVED",
            "ATTENDANCE_REGULARIZATION_REJECTED", "ATTENDANCE_REGULARIZATION_CANCELLED",
            "EMPLOYEE_EXIT_INITIATED", "EMPLOYEE_EXIT_COMPLETED",
            "OVERTIME_APPROVED", "OVERTIME_REJECTED",
            "PRIVACY_NOTICE_ACCEPTED", "PRIVACY_NOTICE_WITHDRAWN", "PRIVACY_NOTICE_PUBLISHED",
            "PERSONAL_DATA_EXPORT_REQUESTED", "PERSONAL_DATA_EXPORT_COMPLETED",
            "PERSONAL_DATA_EXPORT_DOWNLOADED",
            "ERASURE_REQUESTED", "ERASURE_APPROVED", "ERASURE_REJECTED", "ERASURE_COMPLETED",
            "BREACH_INCIDENT_RECORDED", "BREACH_INCIDENT_UPDATED", "BREACH_INCIDENT_NOTIFIED",
            "BREACH_INCIDENT_CLOSED", "BREACH_DEADLINE_REMINDER_SENT",
            "BREACH_EVIDENCE_EXPORTED");

    private static final String EXEMPT_SQL_LIST = EXEMPT_ACTIONS.stream()
            .map(action -> "'" + action + "'")
            .collect(java.util.stream.Collectors.joining(", "));

    private static final Logger log = LoggerFactory.getLogger(AuditRetentionJob.class);

    private final EntityManager entityManager;
    private final AuditService auditService;
    private final AuditRetentionProperties properties;

    public AuditRetentionJob(
            EntityManager entityManager,
            AuditService auditService,
            AuditRetentionProperties properties) {
        this.entityManager = entityManager;
        this.auditService = auditService;
        this.properties = properties;
    }

    @Override
    public String name() {
        return JobRun.AUDIT_RETENTION;
    }

    @Override
    public int execute(UUID tenantId) {
        int retentionDays = properties.getRetentionDays();
        if (retentionDays <= 0) {
            log.warn("Audit retention is disabled (app.audit.retention-days={}); skipping tenant {}",
                    retentionDays, tenantId);
            return 0;
        }
        Instant cutoff = Instant.now().minus(retentionDays, ChronoUnit.DAYS);

        entityManager.createNativeQuery(
                        "SELECT set_config('app.audit_purge', 'on', true)")
                .getSingleResult();

        String deleteSql = """
                DELETE FROM polar_audit.audit_events
                WHERE audit_id IN (
                    SELECT audit_id
                    FROM polar_audit.audit_events
                    WHERE tenant_id = ?1
                      AND occurred_at < ?2
                      AND action NOT IN (%s)
                    ORDER BY occurred_at
                    LIMIT ?3
                )
                """.formatted(EXEMPT_SQL_LIST);
        int purged = 0;
        int batch;
        do {
            batch = entityManager.createNativeQuery(deleteSql)
                    .setParameter(1, tenantId)
                    .setParameter(2, cutoff)
                    .setParameter(3, BATCH_SIZE)
                    .executeUpdate();
            purged += batch;
        } while (batch == BATCH_SIZE);

        // The run itself is audited after the purge; its own timestamp is newer
        // than the cutoff, so it is never part of the same deletion.
        auditService.recordSystem(tenantId, "AUDIT_RETENTION_PURGE", "JOB_RUN", null,
                Map.of(
                        "jobName", name(),
                        "purgedCount", purged,
                        "retentionDays", retentionDays,
                        "exemptActions", EXEMPT_ACTIONS.size(),
                        "cutoff", cutoff.toString()));
        log.info("Audit retention purged {} event(s) for tenant {} (cutoff {})",
                purged, tenantId, cutoff);
        return purged;
    }
}
