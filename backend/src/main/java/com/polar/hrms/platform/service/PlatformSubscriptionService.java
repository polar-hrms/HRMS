package com.polar.hrms.platform.service;

import com.polar.hrms.audit.service.AuditService;
import com.polar.hrms.billing.BillingService;
import com.polar.hrms.exception.BusinessException;
import com.polar.hrms.platform.dto.PlatformSubscriptionDtos.AssignSubscriptionRequest;
import com.polar.hrms.platform.dto.PlatformSubscriptionDtos.FeatureRequest;
import com.polar.hrms.platform.dto.PlatformSubscriptionDtos.FeatureResponse;
import com.polar.hrms.platform.dto.PlatformSubscriptionDtos.PlanFeatureResponse;
import com.polar.hrms.platform.dto.PlatformSubscriptionDtos.PlanRequest;
import com.polar.hrms.platform.dto.PlatformSubscriptionDtos.PlanChangeRequest;
import com.polar.hrms.platform.dto.PlatformSubscriptionDtos.PlanResponse;
import com.polar.hrms.platform.dto.PlatformSubscriptionDtos.SubscriptionHistoryResponse;
import com.polar.hrms.platform.dto.PlatformSubscriptionDtos.TenantSubscriptionResponse;
import com.polar.hrms.platform.entity.SysFeature;
import com.polar.hrms.platform.entity.SysSubscriptionPlan;
import com.polar.hrms.platform.entity.TenantSubscription;
import com.polar.hrms.platform.repository.SysFeatureRepository;
import com.polar.hrms.platform.repository.SysSubscriptionPlanRepository;
import com.polar.hrms.platform.repository.TenantSubscriptionRepository;
import com.polar.hrms.tenant.PlatformAdminTransactionCallback;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import com.polar.hrms.tenant.repository.TenantRepository;
import jakarta.persistence.EntityManager;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * PLATFORM_ADMIN operations for the subscription catalog and tenant
 * subscriptions.
 *
 * <p>The catalog lives in {@code polar_sys} (no RLS). Tenant subscriptions live
 * in {@code polar_tenant} and force RLS, so every tenant read or write runs
 * through {@link TenantAwareTransactionCallback} with that tenant's context.</p>
 */
@Service
public class PlatformSubscriptionService {

    private static final List<String> LIVE_STATUSES = List.of(
            TenantSubscription.STATUS_TRIAL,
            TenantSubscription.STATUS_ACTIVE,
            TenantSubscription.STATUS_PAST_DUE);

    private final SysFeatureRepository featureRepository;
    private final SysSubscriptionPlanRepository planRepository;
    private final TenantSubscriptionRepository subscriptionRepository;
    private final TenantSubscriptionService tenantSubscriptionService;
    private final TenantRepository tenantRepository;
    private final TenantAwareTransactionCallback transactionCallback;
    private final PlatformAdminTransactionCallback platformAdminCallback;
    private final AuditService auditService;
    private final EntityManager entityManager;
    private final JdbcTemplate jdbcTemplate;
    private final BillingService billingService;

    public PlatformSubscriptionService(
            SysFeatureRepository featureRepository,
            SysSubscriptionPlanRepository planRepository,
            TenantSubscriptionRepository subscriptionRepository,
            TenantSubscriptionService tenantSubscriptionService,
            TenantRepository tenantRepository,
            TenantAwareTransactionCallback transactionCallback,
            PlatformAdminTransactionCallback platformAdminCallback,
            AuditService auditService,
            EntityManager entityManager,
            JdbcTemplate jdbcTemplate,
            BillingService billingService) {
        this.featureRepository = featureRepository;
        this.planRepository = planRepository;
        this.subscriptionRepository = subscriptionRepository;
        this.tenantSubscriptionService = tenantSubscriptionService;
        this.tenantRepository = tenantRepository;
        this.transactionCallback = transactionCallback;
        this.platformAdminCallback = platformAdminCallback;
        this.auditService = auditService;
        this.entityManager = entityManager;
        this.jdbcTemplate = jdbcTemplate;
        this.billingService = billingService;
    }

    // ------------------------------------------------------------------
    // Features
    // ------------------------------------------------------------------

    @Transactional(readOnly = true)
    public List<FeatureResponse> listFeatures() {
        // GAP-M2-03: deactivated features (for example the retired API_ACCESS,
        // API_CALLS_PER_MONTH and ADVANCED_REPORTS) are no longer advertised.
        return featureRepository.findAllByIsDeletedFalseOrderBySortOrderAsc().stream()
                .filter(SysFeature::isActive)
                .map(this::toFeature)
                .toList();
    }

    @Transactional
    public FeatureResponse createFeature(FeatureRequest request, UUID actorId) {
        String code = normalizeCode(request.featureCode());
        if (featureRepository.existsByFeatureCodeIgnoreCaseAndIsDeletedFalse(code)) {
            throw conflict("FEATURE_ALREADY_EXISTS", "A feature with this code already exists");
        }
        SysFeature feature = new SysFeature(
                code,
                request.name().trim(),
                request.description(),
                request.defaultLimit(),
                Boolean.TRUE.equals(request.metered()),
                request.sortOrder() == null ? 100 : request.sortOrder(),
                actorId);
        featureRepository.saveAndFlush(feature);
        auditService.record("PLATFORM_FEATURE_CREATED", "FEATURE",
                feature.getFeatureId(), Map.of("featureCode", code));
        return toFeature(feature);
    }

    @Transactional
    public FeatureResponse updateFeature(UUID featureId, FeatureRequest request, UUID actorId) {
        SysFeature feature = featureRepository.findById(featureId)
                .orElseThrow(() -> notFound("Feature"));
        feature.update(
                normalizeCode(request.featureCode()),
                request.name().trim(),
                request.description(),
                request.defaultLimit(),
                Boolean.TRUE.equals(request.metered()),
                request.sortOrder() == null ? feature.getSortOrder() : request.sortOrder(),
                request.active() == null || request.active(),
                actorId);
        featureRepository.saveAndFlush(feature);
        auditService.record("PLATFORM_FEATURE_UPDATED", "FEATURE",
                feature.getFeatureId(),
                Map.of("featureCode", feature.getFeatureCode()));
        return toFeature(feature);
    }

    // ------------------------------------------------------------------
    // Plans
    // ------------------------------------------------------------------

    @Transactional(readOnly = true)
    public List<PlanResponse> listPlans() {
        return planRepository.findAllByIsDeletedFalseOrderBySortOrderAsc().stream()
                .map(plan -> toPlan(plan, planFeatures(plan.getPlanId())))
                .toList();
    }

    @Transactional(readOnly = true)
    public PlanResponse getPlan(UUID planId) {
        SysSubscriptionPlan plan = planRepository.findByPlanIdAndIsDeletedFalse(planId)
                .orElseThrow(() -> notFound("Subscription plan"));
        return toPlan(plan, planFeatures(planId));
    }

    @Transactional
    public PlanResponse createPlan(PlanRequest request, UUID actorId) {
        String code = normalizeCode(request.code());
        if (planRepository.existsByCodeIgnoreCaseAndIsDeletedFalse(code)) {
            throw conflict("PLAN_ALREADY_EXISTS", "A plan with this code already exists");
        }
        SysSubscriptionPlan plan = new SysSubscriptionPlan(
                code,
                request.name().trim(),
                request.description(),
                valueOrZero(request.monthlyPrice()),
                valueOrZero(request.annualPrice()),
                normalizeCurrency(request.currencyCode()),
                request.trialDays() == null ? 14 : request.trialDays(),
                request.sortOrder() == null ? 100 : request.sortOrder(),
                actorId);
        planRepository.saveAndFlush(plan);
        applyFeatureLimits(plan.getPlanId(), request.featureLimits(), actorId);
        insertPriceVersion(plan.getPlanId(), plan.getMonthlyPrice(), plan.getAnnualPrice(),
                LocalDate.now(ZoneId.of("Asia/Kolkata")), 0, actorId);
        auditService.record("PLATFORM_PLAN_CREATED", "SUBSCRIPTION_PLAN",
                plan.getPlanId(), Map.of("planCode", plan.getCode()));
        return toPlan(plan, planFeatures(plan.getPlanId()));
    }

    @Transactional
    public PlanResponse updatePlan(UUID planId, PlanRequest request, UUID actorId) {
        SysSubscriptionPlan plan = planRepository.findByPlanIdAndIsDeletedFalse(planId)
                .orElseThrow(() -> notFound("Subscription plan"));
        BigDecimal oldMonthly = plan.getMonthlyPrice();
        BigDecimal oldAnnual = plan.getAnnualPrice();
        plan.update(
                request.name().trim(),
                request.description(),
                valueOrZero(request.monthlyPrice()),
                valueOrZero(request.annualPrice()),
                request.trialDays() == null ? plan.getTrialDays() : request.trialDays(),
                request.sortOrder() == null ? plan.getSortOrder() : request.sortOrder(),
                request.publicPlan() == null || request.publicPlan(),
                request.active() == null || request.active(),
                actorId);
        planRepository.saveAndFlush(plan);
        if (request.featureLimits() != null) {
            applyFeatureLimits(planId, request.featureLimits(), actorId);
        }
        auditService.record("PLATFORM_PLAN_UPDATED", "SUBSCRIPTION_PLAN",
                planId, Map.of("planCode", plan.getCode()));
        if (oldMonthly.compareTo(plan.getMonthlyPrice()) != 0
                || oldAnnual.compareTo(plan.getAnnualPrice()) != 0) {
            recordPriceChange(plan, oldMonthly, oldAnnual, actorId);
        }
        return toPlan(plan, planFeatures(planId));
    }

    private void insertPriceVersion(UUID planId, BigDecimal monthly, BigDecimal annual,
                                    LocalDate effectiveFrom, int noticeDays, UUID actorId) {
        jdbcTemplate.update("""
                INSERT INTO polar_sys.sys_plan_price_versions
                    (plan_id, monthly_price, annual_price, effective_from, notice_days, created_by)
                VALUES (?, ?, ?, ?, ?, ?)
                ON CONFLICT (plan_id, effective_from) DO NOTHING
                """, planId, monthly, annual, java.sql.Date.valueOf(effectiveFrom), noticeDays,
                actorId);
    }

    private void recordPriceChange(SysSubscriptionPlan plan, BigDecimal oldMonthly,
                                   BigDecimal oldAnnual, UUID actorId) {
        int noticeDays = priceNoticeDays();
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Kolkata"));
        LocalDate effective = today.plusDays(Math.max(0, noticeDays));
        Integer sameDate = jdbcTemplate.queryForObject("""
                SELECT count(*) FROM polar_sys.sys_plan_price_versions
                WHERE plan_id = ? AND effective_from = ?
                """, Integer.class, plan.getPlanId(), java.sql.Date.valueOf(effective));
        if (sameDate != null && sameDate > 0) {
            java.sql.Date max = jdbcTemplate.queryForObject("""
                    SELECT max(effective_from) FROM polar_sys.sys_plan_price_versions
                    WHERE plan_id = ?
                    """, java.sql.Date.class, plan.getPlanId());
            if (max != null) {
                effective = max.toLocalDate().plusDays(1);
            }
        }
        insertPriceVersion(plan.getPlanId(), plan.getMonthlyPrice(), plan.getAnnualPrice(),
                effective, Math.max(0, noticeDays), actorId);
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("planCode", plan.getCode());
        meta.put("oldMonthlyPrice", oldMonthly.toString());
        meta.put("newMonthlyPrice", plan.getMonthlyPrice().toString());
        meta.put("oldAnnualPrice", oldAnnual.toString());
        meta.put("newAnnualPrice", plan.getAnnualPrice().toString());
        meta.put("effectiveFrom", effective.toString());
        meta.put("noticeDays", Math.max(0, noticeDays));
        auditService.recordPlatformEvent(actorId, "BILLING_PRICE_CHANGED", "SUBSCRIPTION_PLAN",
                plan.getPlanId(), meta);
        final LocalDate effectiveDate = effective;
        // Existing tenants on this plan get an in-app notice before the new price applies.
        List<?> rawTenants = platformAdminCallback.execute(() -> entityManager
                .createNativeQuery("""
                        SELECT DISTINCT tenant_id FROM polar_tenant.tenant_subscriptions
                        WHERE plan_id = ?1 AND is_deleted = FALSE AND test_mode = FALSE
                          AND subscription_status IN ('ACTIVE', 'PAST_DUE')
                        """)
                .setParameter(1, plan.getPlanId())
                .getResultList());
        for (Object raw : rawTenants) {
            UUID tenantId = (UUID) raw;
            transactionCallback.executeInTenant(tenantId, () -> {
                String body = "The price of " + plan.getName() + " changes on " + effectiveDate
                        + " from INR " + oldMonthly + " to INR " + plan.getMonthlyPrice()
                        + " per month. Your current period keeps the agreed price.";
                for (UUID adminId : jdbcTemplate.queryForList("""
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
                        """, UUID.class, tenantId)) {
                    jdbcTemplate.update("""
                            INSERT INTO polar_notif.notif_notifications
                                (notification_id, tenant_id, user_id, template_code, title, body,
                                 entity_type, entity_id, action_url, is_read, created_at)
                            VALUES (gen_random_uuid(), ?, ?, 'BILLING_PRICE_CHANGE_NOTICE',
                                    'Plan price change notice', ?, 'SUBSCRIPTION_PLAN', ?,
                                    '/dashboard/settings/subscription', FALSE, CURRENT_TIMESTAMP)
                            ON CONFLICT DO NOTHING
                            """, tenantId, adminId, body, plan.getPlanId());
                }
                auditService.recordPlatformTenantEvent(tenantId, actorId,
                        "BILLING_PRICE_CHANGE_NOTICE", "SUBSCRIPTION_PLAN", plan.getPlanId(), meta);
                return null;
            });
        }
    }

    private int priceNoticeDays() {
        try {
            List<String> values = jdbcTemplate.queryForList("""
                    SELECT setting_value #>> '{}' FROM polar_sys.sys_app_settings
                    WHERE setting_key = 'billing.price_notice_days' AND is_deleted = FALSE
                    """, String.class);
            if (!values.isEmpty() && values.get(0) != null) {
                return Integer.parseInt(values.get(0).trim());
            }
        } catch (RuntimeException ignored) {
            // Fall back to the default notice period.
        }
        return 30;
    }

    private void applyFeatureLimits(UUID planId, Map<String, Long> limits, UUID actorId) {
        if (limits == null || limits.isEmpty()) {
            return;
        }
        for (Map.Entry<String, Long> entry : limits.entrySet()) {
            String featureCode = normalizeCode(entry.getKey());
            // G-19: only employee and branch limits are sold. Usage or add-on
            // features are not part of a plan and must not be priced or enabled.
            if (!"MAX_EMPLOYEES".equals(featureCode) && !"MAX_BRANCHES".equals(featureCode)) {
                throw new BusinessException(
                        HttpStatus.BAD_REQUEST,
                        "FEATURE_NOT_SOLD",
                        "Only MAX_EMPLOYEES and MAX_BRANCHES limits are sold in a plan");
            }
            SysFeature feature = featureRepository.findByFeatureCodeAndIsDeletedFalse(featureCode)
                    .orElseThrow(() -> new BusinessException(
                            HttpStatus.BAD_REQUEST,
                            "VALIDATION_ERROR",
                            "Unknown feature code: " + featureCode));
            entityManager
                    .createNativeQuery("""
                            INSERT INTO polar_sys.sys_plan_features
                                (plan_id, feature_id, limit_value, created_by, updated_by)
                            VALUES (?1, ?2, ?3, ?4, ?4)
                            ON CONFLICT (plan_id, feature_id)
                            DO UPDATE SET limit_value = EXCLUDED.limit_value,
                                          updated_by = EXCLUDED.updated_by,
                                          updated_at = CURRENT_TIMESTAMP
                            """)
                    .setParameter(1, planId)
                    .setParameter(2, feature.getFeatureId())
                    .setParameter(3, entry.getValue())
                    .setParameter(4, actorId)
                    .executeUpdate();
        }
    }

    // ------------------------------------------------------------------
    // Tenant subscriptions
    // ------------------------------------------------------------------

    /**
     * PADM-006 / D5: initial subscription assignment is create-only. It shares
     * the plan validation and downgrade guard with changeTenantPlan and rejects
     * when the tenant already has a live subscription.
     */
    public TenantSubscriptionResponse assignSubscription(
            UUID tenantId, AssignSubscriptionRequest request, UUID actorId) {
        SysSubscriptionPlan plan = planRepository
                .findByCodeAndIsDeletedFalse(normalizeCode(request.planCode()))
                .orElseThrow(() -> new BusinessException(
                        HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Unknown plan code"));
        if (!plan.isActive()) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST, "PLAN_INACTIVE", "The target plan is inactive");
        }
        String reason = request.reason() == null || request.reason().isBlank()
                ? null : request.reason().trim();
        String status = request.status() == null
                ? TenantSubscription.STATUS_ACTIVE
                : request.status().trim().toUpperCase(Locale.ROOT);
        if (!TenantSubscription.STATUS_ACTIVE.equals(status)
                && !TenantSubscription.STATUS_PAST_DUE.equals(status)) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
                    "Manual assignment creates an audited comp subscription with status ACTIVE");
        }
        LocalDate periodStart = request.periodStart() == null
                ? LocalDate.now(java.time.ZoneId.of("Asia/Kolkata")) : request.periodStart();
        int periodDays = request.periodDays() == null ? 30 : request.periodDays();
        LocalDate periodEnd = periodStart.plusDays(periodDays);
        if (tenantRepository.findById(tenantId).isEmpty()) {
            throw notFound("Tenant");
        }
        return transactionCallback.executeInTenant(tenantId, () -> {
            List<TenantSubscription> live = subscriptionRepository
                    .findLiveForUpdate(tenantId, LIVE_STATUSES);
            if (!live.isEmpty()) {
                throw new BusinessException(
                        HttpStatus.CONFLICT,
                        "SUBSCRIPTION_ALREADY_EXISTS",
                        "This tenant already has a live subscription; use the plan change endpoint");
            }
            if (reason == null) {
                throw new BusinessException(HttpStatus.BAD_REQUEST, "COMP_REASON_REQUIRED",
                        "A reason is required for a manual or comp plan assignment");
            }
            requireDowngradeFits(tenantId, plan);
            UUID subscriptionId = billingService.grantCompActivation(
                    tenantId, plan, "MONTHLY", periodStart, periodEnd, reason, actorId);
            Map<String, Object> metadata = new LinkedHashMap<>();
            metadata.put("tenantId", tenantId.toString());
            metadata.put("planCode", plan.getCode());
            metadata.put("status", TenantSubscription.STATUS_ACTIVE);
            metadata.put("reason", reason);
            metadata.put("endDate", periodEnd.toString());
            auditService.recordSystem(tenantId, "PLATFORM_SUBSCRIPTION_ASSIGNED", "TENANT",
                    tenantId, metadata);
            auditService.recordPlatformEvent(actorId,
                    "PLATFORM_SUBSCRIPTION_ASSIGNED", "TENANT", tenantId, metadata);
            return tenantSubscriptionService.getSubscription(tenantId);
        });
    }

    /**
     * GAP-M2-02 / owner decision 7: platform-admin plan change with an
     * immediate effective date, downgrade guard against live usage, history
     * row, audit events and a tenant admin notification.
     */
    public TenantSubscriptionResponse changeTenantPlan(
            UUID tenantId, PlanChangeRequest request, UUID actorId) {
        SysSubscriptionPlan targetPlan = planRepository
                .findByCodeAndIsDeletedFalse(normalizeCode(request.planCode()))
                .orElseThrow(() -> new BusinessException(
                        HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Unknown plan code"));
        if (!targetPlan.isActive()) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST, "PLAN_INACTIVE", "The target plan is inactive");
        }
        String reason = request.reason() == null || request.reason().isBlank()
                ? null : request.reason().trim();
        if (reason == null) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "COMP_REASON_REQUIRED",
                    "A reason is required for a manual or comp plan change");
        }
        if (tenantRepository.findById(tenantId).isEmpty()) {
            throw notFound("Tenant");
        }
        LocalDate today = LocalDate.now(java.time.ZoneId.of("Asia/Kolkata"));
        LocalDate endDate = request.endDate() == null ? today.plusDays(30) : request.endDate();
        if (!endDate.isAfter(today)) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
                    "Comp end date must be after today");
        }
        return transactionCallback.executeInTenant(tenantId, () -> {
            List<TenantSubscription> live = subscriptionRepository
                    .findLiveForUpdate(tenantId, LIVE_STATUSES);
            if (live.isEmpty()) {
                throw new BusinessException(
                        HttpStatus.CONFLICT,
                        "SUBSCRIPTION_NOT_FOUND",
                        "This tenant has no active subscription to change");
            }
            TenantSubscription subscription = live.get(0);
            if (subscription.getPlanId().equals(targetPlan.getPlanId())) {
                throw new BusinessException(
                        HttpStatus.CONFLICT,
                        "PLAN_UNCHANGED",
                        "The tenant is already on this plan");
            }
            SysSubscriptionPlan currentPlan = planRepository
                    .findById(subscription.getPlanId())
                    .orElse(null);
            requireDowngradeFits(tenantId, targetPlan);
            String cycle = subscription.getBillingCycle() == null
                    ? "MONTHLY" : subscription.getBillingCycle();
            billingService.grantCompActivation(tenantId, targetPlan, cycle, today, endDate,
                    reason, actorId);
            Map<String, Object> metadata = new LinkedHashMap<>();
            metadata.put("tenantId", tenantId.toString());
            if (currentPlan != null) {
                metadata.put("fromPlanCode", currentPlan.getCode());
            }
            metadata.put("toPlanCode", targetPlan.getCode());
            metadata.put("reason", reason);
            metadata.put("endDate", endDate.toString());
            auditService.recordSystem(tenantId, "SUBSCRIPTION_PLAN_CHANGED", "TENANT",
                    tenantId, metadata);
            auditService.recordPlatformEvent(actorId, "SUBSCRIPTION_PLAN_CHANGED", "TENANT",
                    tenantId, metadata);
            return tenantSubscriptionService.getSubscription(tenantId);
        });
    }

    public List<SubscriptionHistoryResponse> subscriptionHistory(UUID tenantId) {
        if (tenantRepository.findById(tenantId).isEmpty()) {
            throw notFound("Tenant");
        }
        return transactionCallback.executeInTenant(tenantId, () ->
                jdbcTemplate.query("""
                        SELECT history_id, tenant_id, subscription_id, from_plan_code,
                               from_status, to_plan_code, to_status, reason,
                               effective_date, changed_by, created_at
                        FROM polar_tenant.tenant_subscription_history
                        WHERE tenant_id = ?
                        ORDER BY created_at DESC
                        """,
                        (rs, rowNum) -> new SubscriptionHistoryResponse(
                                rs.getObject("history_id", UUID.class),
                                rs.getObject("tenant_id", UUID.class),
                                rs.getObject("subscription_id", UUID.class),
                                rs.getString("from_plan_code"),
                                rs.getString("from_status"),
                                rs.getString("to_plan_code"),
                                rs.getString("to_status"),
                                rs.getString("reason"),
                                rs.getDate("effective_date").toLocalDate(),
                                rs.getObject("changed_by", UUID.class),
                                rs.getTimestamp("created_at").toInstant()),
                        tenantId));
    }

    public void requireDowngradeFits(UUID tenantId, SysSubscriptionPlan targetPlan) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList("""
                SELECT f.feature_code, pf.limit_value
                FROM polar_sys.sys_plan_features pf
                JOIN polar_sys.sys_features f ON f.feature_id = pf.feature_id
                WHERE pf.plan_id = ? AND f.is_active = TRUE AND pf.limit_value IS NOT NULL
                """, targetPlan.getPlanId());
        for (Map<String, Object> row : rows) {
            String featureCode = row.get("feature_code").toString();
            if (!"MAX_EMPLOYEES".equals(featureCode) && !"MAX_BRANCHES".equals(featureCode)) {
                continue;
            }
            long limit = ((Number) row.get("limit_value")).longValue();
            long liveUsage = "MAX_EMPLOYEES".equals(featureCode)
                    ? tenantSubscriptionService.countForFeature(tenantId, "MAX_EMPLOYEES")
                    : countTenantRows("polar_org.org_branches", tenantId);
            if (liveUsage > limit) {
                throw new BusinessException(
                        HttpStatus.CONFLICT,
                        "PLAN_DOWNGRADE_BLOCKED",
                        "Current usage of " + featureCode + " (" + liveUsage
                                + ") exceeds the target plan limit of " + limit
                                + ". Reduce usage before changing to this plan.");
            }
        }
    }

    private long countTenantRows(String table, UUID tenantId) {
        Object result = entityManager.createNativeQuery(
                        "SELECT count(*) FROM " + table
                                + " WHERE tenant_id = ?1 AND is_deleted = FALSE")
                .setParameter(1, tenantId)
                .getSingleResult();
        return ((Number) result).longValue();
    }

    private void notifyPlanChange(UUID tenantId, SysSubscriptionPlan plan) {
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
                    VALUES (gen_random_uuid(), ?, ?, 'SUBSCRIPTION_PLAN_CHANGED',
                            'Subscription plan changed',
                            'Your tenant subscription was changed to ' || ? || '.',
                            'TENANT', ?, '/dashboard/settings/subscription', FALSE,
                            CURRENT_TIMESTAMP)
                    ON CONFLICT DO NOTHING
                    """, tenantId, adminId, plan.getName(), tenantId);
        }
    }

    public TenantSubscriptionResponse getTenantSubscription(UUID tenantId) {
        return transactionCallback.executeInTenant(
                tenantId, () -> tenantSubscriptionService.getSubscription(tenantId));
    }

    public List<com.polar.hrms.platform.dto.PlatformSubscriptionDtos.UsageResponse> getTenantUsage(
            UUID tenantId) {
        return transactionCallback.executeInTenant(
                tenantId, () -> tenantSubscriptionService.getUsage(tenantId));
    }

    // ------------------------------------------------------------------
    // Billing summary
    // ------------------------------------------------------------------

    /**
     * Aggregates the live subscription state of every active tenant.
     *
     * <p>Subscriptions force RLS. V40.1 adds a SELECT-only platform policy keyed
     * on {@code app.is_platform_admin}, which
     * {@link PlatformAdminTransactionCallback} sets transaction-locally, so the
     * whole summary is one cross-tenant query inside a single transaction
     * instead of one tenant transaction per tenant.</p>
     */
    public Map<String, Object> billingSummary() {
        return platformAdminCallback.execute(() -> {
            long trial = 0;
            long active = 0;
            long pastDue = 0;
            BigDecimal mrr = BigDecimal.ZERO;
            Map<String, Long> planDistribution = new LinkedHashMap<>();

            long tenantCount = ((Number) entityManager.createNativeQuery("""
                    SELECT count(*)
                    FROM polar_tenant.tenant_tenants
                    WHERE is_deleted = FALSE AND status = 1
                    """)
                    .getSingleResult()).longValue();

            List<?> rows = entityManager.createNativeQuery("""
                    SELECT s.subscription_status, p.code, p.monthly_price, p.annual_price,
                           s.billing_cycle, s.subscription_price_paise
                    FROM polar_tenant.tenant_subscriptions s
                    JOIN polar_sys.sys_subscription_plans p ON p.plan_id = s.plan_id
                    JOIN polar_tenant.tenant_tenants t ON t.tenant_id = s.tenant_id
                    WHERE s.is_deleted = FALSE
                      AND p.is_deleted = FALSE
                      AND t.is_deleted = FALSE
                      AND t.status = 1
                      AND s.test_mode = FALSE
                      AND s.subscription_status IN ('TRIAL', 'ACTIVE', 'PAST_DUE')
                    """)
                    .getResultList();

            for (Object row : rows) {
                Object[] columns = (Object[]) row;
                String status = columns[0].toString();
                String planCode = columns[1].toString();
                BigDecimal monthlyPrice =
                        columns[2] == null ? BigDecimal.ZERO : (BigDecimal) columns[2];
                BigDecimal annualPrice =
                        columns[3] == null ? BigDecimal.ZERO : (BigDecimal) columns[3];
                String billingCycle = columns[4] == null ? "MONTHLY" : columns[4].toString();
                Long storedPricePaise = columns[5] == null ? null : ((Number) columns[5]).longValue();
                if (storedPricePaise != null) {
                    BigDecimal stored = BigDecimal.valueOf(storedPricePaise, 2);
                    monthlyPrice = "ANNUAL".equalsIgnoreCase(billingCycle)
                            ? stored.divide(BigDecimal.valueOf(12), 2,
                                    java.math.RoundingMode.HALF_UP)
                            : stored;
                    annualPrice = "ANNUAL".equalsIgnoreCase(billingCycle)
                            ? stored
                            : stored.multiply(BigDecimal.valueOf(12));
                }

                planDistribution.merge(status, 1L, Long::sum);
                planDistribution.merge(planCode, 1L, Long::sum);
                switch (status) {
                    case TenantSubscription.STATUS_TRIAL -> trial++;
                    case TenantSubscription.STATUS_ACTIVE -> {
                        active++;
                        // Part A: MRR from real paid subscriptions only. Free
                        // plans and trial periods contribute zero.
                        if ("ANNUAL".equalsIgnoreCase(billingCycle)) {
                            if (annualPrice.signum() > 0) {
                                mrr = mrr.add(annualPrice.divide(BigDecimal.valueOf(12), 2,
                                        java.math.RoundingMode.HALF_UP));
                            }
                        } else if (monthlyPrice.signum() > 0) {
                            mrr = mrr.add(monthlyPrice);
                        }
                    }
                    case TenantSubscription.STATUS_PAST_DUE -> pastDue++;
                    default -> {
                    }
                }
            }

            Map<String, Object> summary = new LinkedHashMap<>();
            summary.put("generatedAt", java.time.Instant.now());
            summary.put("tenantCount", tenantCount);
            summary.put("trialCount", trial);
        summary.put("activeCount", active);
            summary.put("pastDueCount", pastDue);
            summary.put("mrr", mrr);
            summary.put("currency", "INR");
            summary.put("distribution", planDistribution);
            return summary;
        });
    }

    // ------------------------------------------------------------------
    // Mapping
    // ------------------------------------------------------------------

    private FeatureResponse toFeature(SysFeature feature) {
        return new FeatureResponse(
                feature.getFeatureId(),
                feature.getFeatureCode(),
                feature.getName(),
                feature.getDescription(),
                feature.getDefaultLimit(),
                feature.isMetered(),
                feature.getSortOrder(),
                feature.isActive());
    }

    private PlanResponse toPlan(SysSubscriptionPlan plan, List<PlanFeatureResponse> features) {
        return new PlanResponse(
                plan.getPlanId(),
                plan.getCode(),
                plan.getName(),
                plan.getDescription(),
                plan.getMonthlyPrice(),
                plan.getAnnualPrice(),
                plan.getCurrencyCode(),
                plan.getTrialDays(),
                plan.isPublicPlan(),
                plan.getSortOrder(),
                plan.isActive(),
                features);
    }

    private List<PlanFeatureResponse> planFeatures(UUID planId) {
        List<?> rows = entityManager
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
        List<PlanFeatureResponse> features = new ArrayList<>();
        for (Object row : rows) {
            Object[] columns = (Object[]) row;
            Long limit = columns[2] == null ? null : ((Number) columns[2]).longValue();
            features.add(new PlanFeatureResponse(
                    columns[0].toString(), columns[1].toString(), limit, limit == null));
        }
        return features;
    }

    private BigDecimal valueOrZero(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    private String normalizeCurrency(String currencyCode) {
        return currencyCode == null || currencyCode.isBlank()
                ? "INR"
                : currencyCode.trim().toUpperCase(Locale.ROOT);
    }

    private String normalizeCode(String code) {
        return code.trim().toUpperCase(Locale.ROOT);
    }

    private BusinessException conflict(String code, String message) {
        return new BusinessException(HttpStatus.CONFLICT, code, message);
    }

    private BusinessException notFound(String label) {
        return new BusinessException(HttpStatus.NOT_FOUND, "NOT_FOUND", label + " was not found");
    }
}
