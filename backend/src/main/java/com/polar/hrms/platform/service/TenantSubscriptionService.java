package com.polar.hrms.platform.service;

import com.polar.hrms.audit.service.AuditService;
import com.polar.hrms.exception.BusinessException;
import com.polar.hrms.platform.dto.PlatformSubscriptionDtos.TenantSubscriptionResponse;
import com.polar.hrms.platform.dto.PlatformSubscriptionDtos.UsageResponse;
import com.polar.hrms.platform.entity.SysSubscriptionPlan;
import com.polar.hrms.platform.entity.TenantFeatureUsage;
import com.polar.hrms.platform.entity.TenantSubscription;
import com.polar.hrms.platform.repository.SysSubscriptionPlanRepository;
import com.polar.hrms.platform.repository.TenantFeatureUsageRepository;
import com.polar.hrms.platform.repository.TenantSubscriptionRepository;
import jakarta.persistence.EntityManager;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Tenant-owned subscription and usage.
 *
 * <p>Every method must run inside a tenant context: the underlying tables are
 * RLS-protected. {@link #provisionTrial(UUID, UUID)} is also called from tenant
 * registration, inside the provisioning transaction.</p>
 */
@Service
public class TenantSubscriptionService {

    /** Billing calendar zone for trial expiry and reminder days. */
    public static final ZoneId BILLING_ZONE = ZoneId.of("Asia/Kolkata");

    private static final List<String> LIVE_STATUSES =
            List.of(TenantSubscription.STATUS_TRIAL,
                    TenantSubscription.STATUS_ACTIVE,
                    TenantSubscription.STATUS_PAST_DUE);

    /** Part A: days of grace after a paid period ends before the lock. */
    public static final int GRACE_DAYS = 7;

    private final TenantSubscriptionRepository subscriptionRepository;
    private final TenantFeatureUsageRepository usageRepository;
    private final SysSubscriptionPlanRepository planRepository;
    private final PlatformDefaultsService defaultsService;
    private final EntityManager entityManager;
    private final AuditService auditService;
    private final JdbcTemplate jdbc;

    private static final UUID SYSTEM_ACTOR =
            UUID.fromString("00000000-0000-0000-0000-000000000000");

    public TenantSubscriptionService(
            TenantSubscriptionRepository subscriptionRepository,
            TenantFeatureUsageRepository usageRepository,
            SysSubscriptionPlanRepository planRepository,
            PlatformDefaultsService defaultsService,
            EntityManager entityManager,
            AuditService auditService,
            JdbcTemplate jdbc) {
        this.subscriptionRepository = subscriptionRepository;
        this.usageRepository = usageRepository;
        this.planRepository = planRepository;
        this.defaultsService = defaultsService;
        this.entityManager = entityManager;
        this.auditService = auditService;
        this.jdbc = jdbc;
    }

    /**
     * Creates the initial TRIAL subscription on the platform default plan and
     * populates the current-period usage meters. Idempotent: an existing live
     * subscription is left untouched.
     */
    @Transactional
    public void provisionTrial(UUID tenantId, UUID actorId) {
        if (subscriptionRepository
                .findFirstByTenantIdAndSubscriptionStatusInAndIsDeletedFalseOrderByCreatedAtDesc(
                        tenantId, LIVE_STATUSES)
                .isPresent()) {
            return;
        }

        PlatformDefaultsService.TenantDefaults defaults = defaultsService.load();
        SysSubscriptionPlan plan = planRepository.findByCodeAndIsDeletedFalse(defaults.defaultPlanCode())
                .orElseThrow(() -> new BusinessException(
                        HttpStatus.INTERNAL_SERVER_ERROR,
                        "PLAN_NOT_CONFIGURED",
                        "The default subscription plan is not configured"));

        // Trial length comes from the plan's trial_days. The trial expires at
        // the start of periodEnd in the IST billing calendar.
        int trialDays = plan.getTrialDays();
        LocalDate periodStart = LocalDate.now(BILLING_ZONE);
        LocalDate periodEnd = periodStart.plusDays(trialDays);
        Instant trialEndsAt = periodEnd.atStartOfDay(BILLING_ZONE).toInstant();

        subscriptionRepository.saveAndFlush(new TenantSubscription(
                tenantId,
                plan.getPlanId(),
                TenantSubscription.STATUS_TRIAL,
                periodStart,
                periodEnd,
                trialEndsAt,
                actorId));

        syncUsage(tenantId, plan.getPlanId(), actorId);
    }

    /**
     * Task 2: the seeded demo tenant is a permanent ACTIVE tenant, not a
     * trial tenant. Idempotent on every startup.
     */
    @Transactional
    public void activateDemoSubscription(UUID tenantId) {
        List<TenantSubscription> live = subscriptionRepository
                .findLiveForUpdate(tenantId, LIVE_STATUSES);
        if (live.isEmpty()) {
            return;
        }
        TenantSubscription subscription = live.get(0);
        if (TenantSubscription.STATUS_ACTIVE.equals(subscription.getSubscriptionStatus())
                && subscription.getTrialEndsAt() == null) {
            return;
        }
        LocalDate today = LocalDate.now(BILLING_ZONE);
        subscription.markActive(
                subscription.getPlanId(), today, today.plusDays(30), SYSTEM_ACTOR);
        subscriptionRepository.saveAndFlush(subscription);
    }

    @Transactional(readOnly = true)
    public TenantSubscriptionResponse getSubscription(UUID tenantId) {
        TenantSubscription subscription = liveSubscription(tenantId);
        SysSubscriptionPlan plan = planRepository.findById(subscription.getPlanId())
                .orElseThrow(() -> new BusinessException(
                        HttpStatus.NOT_FOUND, "NOT_FOUND", "Subscription plan was not found"));

        long trialDaysRemaining = trialDaysRemaining(subscription, Instant.now());

        return new TenantSubscriptionResponse(
                subscription.getSubscriptionId(),
                tenantId,
                plan.getCode(),
                plan.getName(),
                subscription.getSubscriptionStatus(),
                subscription.getCurrentPeriodStart(),
                subscription.getCurrentPeriodEnd(),
                subscription.getTrialEndsAt(),
                trialDaysRemaining,
                currentUsage(tenantId, plan.getPlanId()));
    }

    /**
     * Central subscription access check. A tenant is locked when its live
     * subscription is missing, not ACTIVE, or an expired TRIAL. The check runs
     * against the live row on every call so it never depends on a scheduler.
     */
    @Transactional(readOnly = true)
    public SubscriptionAccess evaluateAccess(UUID tenantId) {
        return evaluateAt(tenantId, Instant.now());
    }

    @Transactional(readOnly = true)
    public SubscriptionAccess evaluateAt(UUID tenantId, Instant now) {
        TenantSubscription subscription = subscriptionRepository
                .findFirstByTenantIdAndSubscriptionStatusInAndIsDeletedFalseOrderByCreatedAtDesc(
                        tenantId, LIVE_STATUSES)
                .orElse(null);
        if (subscription == null) {
            return new SubscriptionAccess(true, true, null, "NONE", null, null, null,
                    null, null, null, 0, false, false, false);
        }
        SysSubscriptionPlan plan = planRepository.findById(subscription.getPlanId()).orElse(null);
        String storedStatus = subscription.getSubscriptionStatus();
        boolean trial = TenantSubscription.STATUS_TRIAL.equals(storedStatus);
        boolean trialExpired = trial && trialExpired(subscription, now);
        long daysRemaining = trial ? trialDaysRemaining(subscription, now) : 0;
        LocalDate today = now.atZone(BILLING_ZONE).toLocalDate();
        boolean scheduledChangeDue = subscription.getScheduledPlanId() != null
                && subscription.getScheduledPlanEffectiveDate() != null
                && !today.isBefore(subscription.getScheduledPlanEffectiveDate());
        String effectiveStatus = storedStatus;
        boolean locked;
        boolean pastDueNeedsRecord = false;
        if (trial) {
            locked = trialExpired;
        } else if (TenantSubscription.STATUS_PAST_DUE.equals(storedStatus)) {
            effectiveStatus = TenantSubscription.STATUS_PAST_DUE;
            LocalDate graceEnd = subscription.getCurrentPeriodEnd().plusDays(GRACE_DAYS);
            locked = !today.isBefore(graceEnd);
            pastDueNeedsRecord = !subscription.isPastDueRecorded();
        } else         if (TenantSubscription.STATUS_ACTIVE.equals(storedStatus)) {
            LocalDate periodEnd = subscription.getCurrentPeriodEnd();
            if (today.isBefore(periodEnd)) {
                effectiveStatus = TenantSubscription.STATUS_ACTIVE;
                locked = false;
            } else if (subscription.isCancelAtPeriodEnd()) {
                effectiveStatus = TenantSubscription.STATUS_CANCELLED;
                locked = true;
                scheduledChangeDue = true;
            } else {
                // Part A owner decision: after the paid period the subscription
                // becomes PAST_DUE with 7 days' grace, then locks with the
                // existing SUBSCRIPTION_REQUIRED response. Computed live, not by
                // a scheduler.
                effectiveStatus = TenantSubscription.STATUS_PAST_DUE;
                LocalDate graceEnd = periodEnd.plusDays(GRACE_DAYS);
                locked = !today.isBefore(graceEnd);
                pastDueNeedsRecord = !subscription.isPastDueRecorded();
            }
        } else {
            effectiveStatus = TenantSubscription.STATUS_PAST_DUE;
            locked = true;
        }
        return new SubscriptionAccess(
                locked,
                false,
                subscription.getSubscriptionId(),
                effectiveStatus,
                subscription.getPlanId(),
                plan == null ? null : plan.getCode(),
                plan == null ? null : plan.getName(),
                subscription.getTrialEndsAt(),
                subscription.getCurrentPeriodStart(),
                subscription.getCurrentPeriodEnd(),
                daysRemaining,
                trialExpired,
                pastDueNeedsRecord,
                scheduledChangeDue);
    }

    /**
     * Applies due lifecycle transitions (scheduled downgrade at period end and
     * the ACTIVE to PAST_DUE move) inside the caller's tenant transaction.
     * Returns the fresh evaluated access. The caller's transaction is reused.
     */
    @Transactional
    public SubscriptionAccess settleLifecycle(UUID tenantId) {
        List<TenantSubscription> live = subscriptionRepository
                .findLiveForUpdate(tenantId, LIVE_STATUSES);
        if (live.isEmpty()) {
            return evaluateAt(tenantId, Instant.now());
        }
        TenantSubscription subscription = live.get(0);
        LocalDate today = LocalDate.now(BILLING_ZONE);
        boolean changed = false;
        // Approved rule: scheduled downgrades and cycle changes apply at period
        // end only after payment (or an audited comp). No free ACTIVE period is
        // created here. At period end the normal PAST_DUE + grace flow applies;
        // paying a renewal for the target plan/cycle activates it.
        if (TenantSubscription.STATUS_ACTIVE.equals(subscription.getSubscriptionStatus())
                && subscription.isCancelAtPeriodEnd()
                && !today.isBefore(subscription.getCurrentPeriodEnd())) {
            String reason = subscription.getCancellationReason() == null
                    ? "Cancellation at period end" : subscription.getCancellationReason();
            subscription.cancel(reason, Instant.now(), SYSTEM_ACTOR);
            subscriptionRepository.saveAndFlush(subscription);
            Map<String, Object> meta = new LinkedHashMap<>();
            meta.put("tenantId", tenantId.toString());
            meta.put("reason", reason);
            meta.put("periodEnd", subscription.getCurrentPeriodEnd().toString());
            auditService.recordSystem(tenantId, "SUBSCRIPTION_CANCELLED", "TENANT", tenantId, meta);
            auditService.recordPlatformSystemEvent("SUBSCRIPTION_CANCELLED", "TENANT", tenantId, meta);
            changed = true;
        }
        if (TenantSubscription.STATUS_TRIAL.equals(subscription.getSubscriptionStatus())
                && !subscription.isTrialExpiryRecorded()
                && trialExpired(subscription, Instant.now())) {
            subscription.markTrialExpiryRecorded(SYSTEM_ACTOR);
            subscriptionRepository.saveAndFlush(subscription);
            Map<String, Object> metadata = new LinkedHashMap<>();
            metadata.put("subscriptionId", subscription.getSubscriptionId().toString());
            metadata.put("trialEndsAt", String.valueOf(subscription.getTrialEndsAt()));
            auditService.recordSystem(tenantId, "SUBSCRIPTION_TRIAL_EXPIRED", "TENANT",
                    tenantId, metadata);
            changed = true;
        }
        if (TenantSubscription.STATUS_ACTIVE.equals(subscription.getSubscriptionStatus())
                && !subscription.isPastDueRecorded()
                && !today.isBefore(subscription.getCurrentPeriodEnd())) {
            subscription.recordPastDue(SYSTEM_ACTOR);
            subscriptionRepository.saveAndFlush(subscription);
            Map<String, Object> meta = new LinkedHashMap<>();
            meta.put("tenantId", tenantId.toString());
            meta.put("periodEnd", subscription.getCurrentPeriodEnd().toString());
            meta.put("graceDays", GRACE_DAYS);
            auditService.recordSystem(tenantId, "SUBSCRIPTION_PAST_DUE", "TENANT", tenantId, meta);
            auditService.recordPlatformSystemEvent("SUBSCRIPTION_PAST_DUE", "TENANT", tenantId, meta);
            changed = true;
        }
        return evaluateAt(tenantId, Instant.now());
    }

    /**
     * Records the trial expiry audit event exactly once. Runs inside the
     * request's tenant transaction; the server triggers it on the first
     * request after expiry rather than waiting for a scheduler.
     */
    @Transactional
    public void recordTrialExpiry(UUID tenantId) {
        List<TenantSubscription> live = subscriptionRepository
                .findLiveForUpdate(tenantId, LIVE_STATUSES);
        if (live.isEmpty()) {
            return;
        }
        TenantSubscription subscription = live.get(0);
        if (!TenantSubscription.STATUS_TRIAL.equals(subscription.getSubscriptionStatus())
                || subscription.isTrialExpiryRecorded()
                || !trialExpired(subscription, Instant.now())) {
            return;
        }
        subscription.markTrialExpiryRecorded(SYSTEM_ACTOR);
        subscriptionRepository.saveAndFlush(subscription);
        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("subscriptionId", subscription.getSubscriptionId().toString());
        metadata.put("trialEndsAt", String.valueOf(subscription.getTrialEndsAt()));
        auditService.recordSystem(tenantId, "SUBSCRIPTION_TRIAL_EXPIRED", "TENANT",
                tenantId, metadata);
    }

    private boolean trialExpired(TenantSubscription subscription, Instant now) {
        if (subscription.getTrialEndsAt() != null) {
            return !now.isBefore(subscription.getTrialEndsAt());
        }
        LocalDate expiryDate = subscription.getCurrentPeriodEnd();
        return !now.atZone(BILLING_ZONE).toLocalDate().isBefore(expiryDate);
    }

    private long trialDaysRemaining(TenantSubscription subscription, Instant now) {
        if (!TenantSubscription.STATUS_TRIAL.equals(subscription.getSubscriptionStatus())
                || subscription.getTrialEndsAt() == null) {
            return 0;
        }
        LocalDate expiryDate = subscription.getTrialEndsAt().atZone(BILLING_ZONE).toLocalDate();
        LocalDate today = now.atZone(BILLING_ZONE).toLocalDate();
        return Math.max(0, ChronoUnit.DAYS.between(today, expiryDate));
    }

    @Transactional(readOnly = true)
    public List<UsageResponse> getUsage(UUID tenantId) {
        TenantSubscription subscription = liveSubscription(tenantId);
        return currentUsage(tenantId, subscription.getPlanId());
    }

    /**
     * WF-TENANT-003: enforces a plan limit inside a create path that already
     * runs in the tenant transaction. Unlimited plans and tenants without a
     * live subscription are not blocked. The count is read live from the same
     * tables that `GET /tenant/usage` reports.
     */
    public void requireCapacity(UUID tenantId, String featureCode) {
        requireCapacityFor(tenantId, featureCode, 1);
    }

    public long countForFeature(UUID tenantId, String featureCode) {
        return switch (featureCode) {
            case "MAX_EMPLOYEES" -> billableEmployeeCount(tenantId);
            case "MAX_BRANCHES" -> countRows("polar_org.org_branches");
            default -> 0;
        };
    }

    /**
     * Checks that the tenant can add {@code additional} records of the metered
     * feature before a bulk operation writes any row.
     */
    public void requireCapacityFor(UUID tenantId, String featureCode, int additional) {
        TenantSubscription subscription = subscriptionRepository
                .findFirstByTenantIdAndSubscriptionStatusInAndIsDeletedFalseOrderByCreatedAtDesc(
                        tenantId, LIVE_STATUSES)
                .orElse(null);
        if (subscription == null) {
            return;
        }
        PlanFeature feature = planFeatures(subscription.getPlanId()).get(featureCode);
        if (feature == null || feature.limit() == null) {
            return;
        }
        long currentValue = countForFeature(tenantId, featureCode);
        if (currentValue + Math.max(additional, 1) > feature.limit()) {
            throw new BusinessException(
                    HttpStatus.CONFLICT,
                    "PLAN_LIMIT_REACHED",
                    "The tenant plan limit for " + featureCode + " has been reached");
        }
    }

    public record SubscriptionAccess(
            boolean locked,
            boolean missing,
            UUID subscriptionId,
            String status,
            UUID planId,
            String planCode,
            String planName,
            Instant trialEndsAt,
            LocalDate currentPeriodStart,
            LocalDate currentPeriodEnd,
            long trialDaysRemaining,
            boolean trialExpired,
            boolean pastDueNeedsRecord,
            boolean scheduledChangeDue) {
    }

    private TenantSubscription liveSubscription(UUID tenantId) {
        return subscriptionRepository
                .findFirstByTenantIdAndSubscriptionStatusInAndIsDeletedFalseOrderByCreatedAtDesc(
                        tenantId, LIVE_STATUSES)
                .orElseThrow(() -> new BusinessException(
                        HttpStatus.NOT_FOUND,
                        "SUBSCRIPTION_NOT_FOUND",
                        "This tenant has no active subscription"));
    }

    /**
     * Returns one row per plan feature, with the stored meter value refreshed
     * against the live count for the features this phase can measure.
     */
    private List<UsageResponse> currentUsage(UUID tenantId, UUID planId) {
        Map<String, PlanFeature> planFeatures = planFeatures(planId);
        List<TenantFeatureUsage> stored = usageRepository
                .findAllByTenantIdAndIsDeletedFalseOrderByFeatureCodeAsc(tenantId);
        Map<String, TenantFeatureUsage> byCode = new LinkedHashMap<>();
        stored.forEach(usage -> byCode.put(usage.getFeatureCode(), usage));

        long employeeCount = billableEmployeeCount(tenantId);
        long branchCount = countRows("polar_org.org_branches");

        List<UsageResponse> responses = new ArrayList<>();
        planFeatures.forEach((code, feature) -> {
            TenantFeatureUsage usage = byCode.get(code);
            long currentValue = switch (code) {
                case "MAX_EMPLOYEES" -> employeeCount;
                case "MAX_BRANCHES" -> branchCount;
                default -> usage == null ? 0 : usage.getCurrentValue();
            };
            Long limit = feature.limit();
            boolean unlimited = limit == null;
            Long remaining = unlimited ? null : Math.max(0, limit - currentValue);
            responses.add(new UsageResponse(
                    code,
                    feature.name(),
                    currentValue,
                    limit,
                    remaining,
                    unlimited,
                    usage == null ? null : usage.getPeriodStart(),
                    usage == null ? null : usage.getPeriodEnd()));
        });
        return responses;
    }

    private long countRows(String qualifiedTable) {
        Object result = entityManager
                .createNativeQuery("SELECT count(*) FROM " + qualifiedTable + " WHERE is_deleted = FALSE")
                .getSingleResult();
        return ((Number) result).longValue();
    }

    /**
     * Approved employee limit rule: ACTIVE and ON_NOTICE employees count,
     * including probation and leave (which are not employment statuses).
     * INACTIVE, TERMINATED and deleted employees do not consume a seat.
     */
    public long billableEmployeeCount(UUID tenantId) {
        Object result = entityManager.createNativeQuery("""
                SELECT count(*) FROM polar_emp.emp_employees
                WHERE tenant_id = ?1 AND is_deleted = FALSE
                  AND employment_status IN ('ACTIVE', 'ON_NOTICE')
                """)
                .setParameter(1, tenantId)
                .getSingleResult();
        return ((Number) result).longValue();
    }


    private record PlanFeature(String name, Long limit) {
    }

    @SuppressWarnings("unchecked")
    private Map<String, PlanFeature> planFeatures(UUID planId) {
        List<Object[]> rows = entityManager
                .createNativeQuery("""
                        SELECT f.feature_code, f.name, pf.limit_value
                        FROM polar_sys.sys_plan_features pf
                        JOIN polar_sys.sys_features f ON f.feature_id = pf.feature_id
                        WHERE pf.plan_id = ?1
                          AND f.is_active = TRUE
                          AND f.is_deleted = FALSE
                        ORDER BY f.sort_order, f.feature_code
                        """)
                .setParameter(1, planId)
                .getResultList();
        Map<String, PlanFeature> features = new LinkedHashMap<>();
        for (Object[] row : rows) {
            Long limit = row[2] == null ? null : ((Number) row[2]).longValue();
            features.put(row[0].toString(), new PlanFeature(row[1].toString(), limit));
        }
        return features;
    }

    /**
     * Writes the plan's limit matrix into the tenant's current-period meters.
     * Existing meter values for the current period are preserved.
     */
    @Transactional
    public void syncUsage(UUID tenantId, UUID planId, UUID actorId) {
        LocalDate today = LocalDate.now();
        LocalDate periodStart = today.withDayOfMonth(1);
        LocalDate periodEnd = today.withDayOfMonth(today.lengthOfMonth());
        Map<String, PlanFeature> features = planFeatures(planId);

        for (Map.Entry<String, PlanFeature> entry : features.entrySet()) {
            TenantFeatureUsage usage = usageRepository
                    .findByTenantIdAndFeatureCodeAndPeriodStartAndIsDeletedFalse(
                            tenantId, entry.getKey(), periodStart)
                    .orElse(null);
            if (usage == null) {
                usageRepository.save(new TenantFeatureUsage(
                        tenantId,
                        entry.getKey(),
                        0,
                        entry.getValue().limit(),
                        periodStart,
                        periodEnd,
                        actorId));
            } else {
                usage.updateUsage(usage.getCurrentValue(), entry.getValue().limit(), actorId);
                usageRepository.save(usage);
            }
        }
        // GAP-M2-03: remove meters for features no longer on this plan (for
        // example retired features or features dropped by a plan change) so
        // the stored usage matches the plan's advertised entitlements.
        for (TenantFeatureUsage stored : usageRepository
                .findAllByTenantIdAndPeriodStartAndIsDeletedFalseOrderByFeatureCodeAsc(
                        tenantId, periodStart)) {
            if (!features.containsKey(stored.getFeatureCode())) {
                stored.softDelete(actorId);
                usageRepository.save(stored);
            }
        }
        usageRepository.flush();
    }
}
