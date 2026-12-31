package com.polar.hrms.platform.service;

import com.polar.hrms.audit.service.AuditService;
import com.polar.hrms.notif.service.WorkflowNotifier;
import jakarta.persistence.EntityManager;
import org.springframework.beans.factory.annotation.Autowired;
import com.polar.hrms.exception.BusinessException;
import com.polar.hrms.platform.dto.PlatformTenantSummary;
import com.polar.hrms.platform.dto.TenantStatusHistoryResponse;
import com.polar.hrms.platform.entity.PlatformUser;
import com.polar.hrms.platform.repository.PlatformUserRepository;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import com.polar.hrms.tenant.PlatformAdminTransactionCallback;
import com.polar.hrms.tenant.entity.Tenant;
import com.polar.hrms.tenant.entity.TenantStatusHistory;
import com.polar.hrms.tenant.repository.TenantRepository;
import com.polar.hrms.tenant.repository.TenantStatusHistoryRepository;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Platform administration service for tenant lifecycle operations.
 *
 * <p>The tenant registry is platform-owned and not RLS-protected. Status
 * changes are written inside a tenant-aware transaction so the audit history
 * row is subject to the same RLS policy as the tenant.</p>
 */
@Service
public class PlatformTenantService {

    private final TenantRepository tenantRepository;
    private final TenantStatusHistoryRepository tenantStatusHistoryRepository;
    private final PlatformUserRepository platformUserRepository;
    private final TenantAwareTransactionCallback transactionCallback;
    private final AuditService auditService;
    private final JdbcTemplate jdbcTemplate;
    @Autowired
    private PlatformAdminTransactionCallback platformAdminCallback;

    @Autowired
    private WorkflowNotifier workflowNotifier;
    @Autowired
    private EntityManager entityManager;

    public PlatformTenantService(
            TenantRepository tenantRepository,
            TenantStatusHistoryRepository tenantStatusHistoryRepository,
            PlatformUserRepository platformUserRepository,
            TenantAwareTransactionCallback transactionCallback,
            AuditService auditService,
            JdbcTemplate jdbcTemplate) {
        this.tenantRepository = tenantRepository;
        this.tenantStatusHistoryRepository = tenantStatusHistoryRepository;
        this.platformUserRepository = platformUserRepository;
        this.transactionCallback = transactionCallback;
        this.auditService = auditService;
        this.jdbcTemplate = jdbcTemplate;
    }

    public Page<PlatformTenantSummary> listTenants(Pageable pageable) {
        return listTenants(pageable, null, null, null);
    }

    /** PADM-012: server-side search/filter over the whole registry (not one wide page). */
    public Page<PlatformTenantSummary> listTenants(Pageable pageable, String q, Short status, String planCode) {
        StringBuilder where = new StringBuilder(" WHERE t.is_deleted = FALSE");
        List<Object> args = new ArrayList<>();
        if (q != null && !q.isBlank()) {
            String p = "%" + q.trim().toLowerCase() + "%";
            where.append(" AND (lower(t.slug) LIKE ? OR lower(t.display_name) LIKE ? OR lower(t.legal_name) LIKE ? OR lower(t.business_email) LIKE ?)");
            args.add(p); args.add(p); args.add(p); args.add(p);
        }
        if (status != null) {
            where.append(" AND t.status = ?");
            args.add(status);
        }
        if (planCode != null && !planCode.isBlank()) {
            where.append(" AND upper(p.code) = ?");
            args.add(planCode.trim().toUpperCase());
        }
        String from = """
                 FROM polar_tenant.tenant_tenants t
                 LEFT JOIN LATERAL (
                     SELECT s.subscription_status, s.plan_id, s.trial_ends_at
                       FROM polar_tenant.tenant_subscriptions s
                      WHERE s.tenant_id = t.tenant_id AND s.is_deleted = FALSE
                        AND s.subscription_status IN ('TRIAL', 'ACTIVE', 'PAST_DUE')
                      ORDER BY s.updated_at DESC LIMIT 1
                 ) s ON TRUE
                 LEFT JOIN polar_sys.sys_subscription_plans p
                   ON p.plan_id = s.plan_id AND p.is_deleted = FALSE
                """;
        String countSql = "SELECT count(*) " + from + where;
        String sql = "SELECT t.tenant_id, t.slug, t.display_name, t.business_email, t.status, t.created_at,"
                + " s.subscription_status, p.code, s.trial_ends_at " + from + where
                + " ORDER BY t.created_at ASC LIMIT ? OFFSET ?";
        return platformAdminCallback.execute(() -> {
            Long total = jdbcTemplate.queryForObject(countSql, Long.class, args.toArray());
            List<Object> pageArgs = new ArrayList<>(args);
            pageArgs.add(pageable.getPageSize());
            pageArgs.add(pageable.getOffset());
            List<PlatformTenantSummary> rows = jdbcTemplate.query(sql, (rs, i) -> {
                Instant trialEndsAt = rs.getTimestamp("trial_ends_at") == null
                        ? null : rs.getTimestamp("trial_ends_at").toInstant();
                long trialRemaining = trialEndsAt == null ? 0
                        : Math.max(0, ChronoUnit.DAYS.between(Instant.now(), trialEndsAt));
                String plan = rs.getString("code");
                Instant created = rs.getTimestamp("created_at").toInstant();
                short st = rs.getShort("status");
                String onboarding = plan == null ? "NOT_STARTED"
                        : ChronoUnit.DAYS.between(created, Instant.now()) < 7 ? "IN_PROGRESS" : "COMPLETE";
                return new PlatformTenantSummary(
                        rs.getObject("tenant_id", UUID.class), rs.getString("slug"),
                        rs.getString("display_name"), rs.getString("business_email"),
                        st, created, plan, rs.getString("subscription_status"),
                        trialEndsAt, trialRemaining, onboarding);
            }, pageArgs.toArray());
            long safeTotal = total == null ? 0 : total;
            return new PageImpl<>(rows, pageable, safeTotal);
        });
    }

    public PlatformTenantSummary getTenant(UUID tenantId) {
        return tenantRepository.findById(tenantId)
                .filter(t -> !t.isDeleted())
                .map(this::toSummary)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND,
                        "TENANT_NOT_FOUND", "Tenant was not found"));
    }

    /** WF-TENANT-007: append-only status history for one tenant. */
    public List<TenantStatusHistoryResponse> statusHistory(UUID tenantId) {
        return transactionCallback.executeInTenant(tenantId, () -> {
            tenantRepository.findById(tenantId)
                    .orElseThrow(() -> new BusinessException(
                            HttpStatus.NOT_FOUND,
                            "TENANT_NOT_FOUND",
                            "Tenant was not found"));
            return tenantStatusHistoryRepository
                    .findByTenantIdOrderByCreatedAtAsc(tenantId)
                    .stream()
                    .map(history -> new TenantStatusHistoryResponse(
                            history.getStatusChangeId(),
                            history.getTenantId(),
                            history.getFromStatus(),
                            history.getToStatus(),
                            history.getChangedReason(),
                            history.getChangedBy(),
                            history.getCreatedAt()))
                    .toList();
        });
    }

    public PlatformTenantSummary suspendTenant(UUID tenantId, String reason, UUID actorId) {
        return changeTenantStatus(tenantId, Tenant.STATUS_SUSPENDED, reason, actorId);
    }

    public PlatformTenantSummary activateTenant(UUID tenantId, String reason, UUID actorId) {
        return changeTenantStatus(tenantId, Tenant.STATUS_ACTIVE, reason, actorId);
    }

    private PlatformTenantSummary changeTenantStatus(
            UUID tenantId,
            short newStatus,
            String reason,
            UUID actorId) {
        UUID resolvedActorId = actorId != null ? actorId : defaultActorId();

        return transactionCallback.executeInTenant(tenantId, () -> {
            Tenant tenant = tenantRepository.findById(tenantId)
                    .orElseThrow(() -> new BusinessException(
                            HttpStatus.NOT_FOUND,
                            "TENANT_NOT_FOUND",
                            "Tenant was not found"));

            short previousStatus = tenant.getStatus();
            // PADM-011: same-status call is an idempotent no-op. It writes no
            // duplicate history row and emits no duplicate audit event.
            if (previousStatus == newStatus) {
                return toSummary(tenant);
            }
            String safeReason = reason == null || reason.isBlank()
                    ? defaultReason(newStatus) : reason.trim();
            tenant.changeStatus(newStatus, resolvedActorId);
            tenantRepository.saveAndFlush(tenant);

            tenantStatusHistoryRepository.saveAndFlush(new TenantStatusHistory(
                    tenantId,
                    previousStatus,
                    newStatus,
                    safeReason,
                    resolvedActorId));
            Map<String, Object> auditMetadata = Map.of(
                    "tenantId", tenantId.toString(),
                    "status", newStatus,
                    "fromStatus", previousStatus,
                    "reason", safeReason);
            auditService.recordPlatformTenantEvent(
                    tenantId,
                    resolvedActorId,
                    newStatus == Tenant.STATUS_SUSPENDED
                            ? "TENANT_SUSPENDED"
                            : "TENANT_ACTIVATED",
                    "TENANT",
                    tenantId,
                    auditMetadata);

            String action = newStatus == Tenant.STATUS_SUSPENDED
                    ? "TENANT_SUSPENDED"
                    : "TENANT_ACTIVATED";
            // WF-TENANT-002: platform-scoped audit row so the platform audit
            // view shows platform administrator actions.
            auditService.recordPlatformEvent(resolvedActorId, action, "TENANT", tenantId,
                    auditMetadata);
            // WF-TENANT-001: suspending a tenant revokes every live refresh
            // token immediately; new logins are already blocked by status.
            if (newStatus == Tenant.STATUS_SUSPENDED) {
                entityManager.createNativeQuery("""
                        UPDATE polar_auth.auth_refresh_tokens
                           SET revoked_at = CURRENT_TIMESTAMP
                         WHERE tenant_id = ?1 AND revoked_at IS NULL
                        """)
                        .setParameter(1, tenantId)
                        .executeUpdate();
            }
            // WF-TENANT-004: tell the tenant administrators.
            workflowNotifier.notifyTenantAdmins(
                    tenantId,
                    action,
                    "TENANT",
                    tenantId,
                    "/tenant/subscription",
                    Map.of("reason", safeReason));
            return toSummary(tenant);
        });
    }

    private UUID defaultActorId() {
        PlatformUser actor = platformUserRepository.findFirstByOrderByCreatedAtAsc()
                .orElseThrow(() -> new IllegalStateException("Platform administrator seed is missing"));
        return actor.getPlatformUserId();
    }

    private PlatformTenantSummary toSummary(Tenant tenant) {
        return new PlatformTenantSummary(
                tenant.getTenantId(),
                tenant.getSlug(),
                tenant.getDisplayName(),
                tenant.getBusinessEmail(),
                tenant.getStatus(),
                tenant.getCreatedAt());
    }

    private String defaultReason(short status) {
        return status == Tenant.STATUS_SUSPENDED ? "Tenant suspended" : "Tenant activated";
    }
}
