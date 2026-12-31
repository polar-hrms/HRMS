package com.polar.hrms.scheduler.service;

import com.polar.hrms.audit.service.AuditService;
import com.polar.hrms.platform.entity.TenantSubscription;
import com.polar.hrms.platform.repository.SysSubscriptionPlanRepository;
import com.polar.hrms.platform.repository.TenantSubscriptionRepository;
import com.polar.hrms.platform.service.TenantSubscriptionService;
import com.polar.hrms.platform.service.TenantSubscriptionService.SubscriptionAccess;
import com.polar.hrms.scheduler.entity.JobRun;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Task 2: sends trial reminders 7, 3 and 1 days before expiry to tenant
 * administrators. The enforcement itself does not depend on this job; this
 * job only creates the in-app reminder, advances the stage and writes audit.
 */
@Component
public class SubscriptionTrialReminderJob implements TenantJob {

    private static final UUID SYSTEM_ACTOR =
            UUID.fromString("00000000-0000-0000-0000-000000000000");
    private static final List<String> TRIAL_ONLY = List.of(TenantSubscription.STATUS_TRIAL);
    private static final List<String> PAID_ONLY = List.of(
            TenantSubscription.STATUS_ACTIVE, TenantSubscription.STATUS_PAST_DUE);

    private final TenantSubscriptionService subscriptionService;
    private final TenantSubscriptionRepository subscriptionRepository;
    private final SysSubscriptionPlanRepository planRepository;
    private final AuditService auditService;
    private final JdbcTemplate jdbcTemplate;

    public SubscriptionTrialReminderJob(
            TenantSubscriptionService subscriptionService,
            TenantSubscriptionRepository subscriptionRepository,
            SysSubscriptionPlanRepository planRepository,
            AuditService auditService,
            JdbcTemplate jdbcTemplate) {
        this.subscriptionService = subscriptionService;
        this.subscriptionRepository = subscriptionRepository;
        this.planRepository = planRepository;
        this.auditService = auditService;
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public String name() {
        return JobRun.SUBSCRIPTION_TRIAL_REMINDER;
    }

    @Override
    public int execute(UUID tenantId) {
        SubscriptionAccess access = subscriptionService.evaluateAccess(tenantId);
        if (TenantSubscription.STATUS_ACTIVE.equals(access.status()) && !access.locked()
                && access.planId() != null) {
            return paymentReminder(tenantId, access);
        }
        if (TenantSubscription.STATUS_PAST_DUE.equals(access.status())) {
            return dunningReminder(tenantId, access);
        }
        if (!TenantSubscription.STATUS_TRIAL.equals(access.status()) || access.locked()) {
            return 0;
        }
        long days = access.trialDaysRemaining();
        int threshold;
        int stage;
        if (days <= 1) {
            threshold = 1;
            stage = 3;
        } else if (days <= 3) {
            threshold = 3;
            stage = 2;
        } else if (days <= 7) {
            threshold = 7;
            stage = 1;
        } else {
            return 0;
        }
        List<TenantSubscription> live =
                subscriptionRepository.findLiveForUpdate(tenantId, TRIAL_ONLY);
        if (live.isEmpty()) {
            return 0;
        }
        TenantSubscription subscription = live.get(0);
        if (subscription.getTrialReminderStage() >= stage) {
            return 0;
        }
        int inserted = notifyAdmins(tenantId, threshold, days, subscription.getSubscriptionId());
        subscription.advanceTrialReminderStage(stage, SYSTEM_ACTOR);
        subscriptionRepository.saveAndFlush(subscription);
        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("subscriptionId", subscription.getSubscriptionId().toString());
        metadata.put("thresholdDays", threshold);
        metadata.put("daysRemaining", days);
        auditService.recordSystem(tenantId, "SUBSCRIPTION_TRIAL_REMINDER_SENT",
                "TENANT", tenantId, metadata);
        return inserted;
    }

    /**
     * Part A: paid-period renewal reminders at 7, 3 and 1 days before the
     * period end. The lock itself is enforced by the request filter.
     */
    private int paymentReminder(UUID tenantId, SubscriptionAccess access) {
        LocalDate today = LocalDate.now(TenantSubscriptionService.BILLING_ZONE);
        long days = ChronoUnit.DAYS.between(today, access.currentPeriodEnd());
        int threshold;
        int stage;
        if (days <= 1) {
            threshold = 1;
            stage = 3;
        } else if (days <= 3) {
            threshold = 3;
            stage = 2;
        } else if (days <= 7) {
            threshold = 7;
            stage = 1;
        } else {
            return 0;
        }
        List<TenantSubscription> live =
                subscriptionRepository.findLiveForUpdate(tenantId, PAID_ONLY);
        if (live.isEmpty()) {
            return 0;
        }
        TenantSubscription subscription = live.get(0);
        if (!TenantSubscription.STATUS_ACTIVE.equals(subscription.getSubscriptionStatus())
                || subscription.getPeriodReminderStage() >= stage) {
            return 0;
        }
        String templateCode = "SUBSCRIPTION_PAYMENT_REMINDER_" + threshold;
        String dayLabel = days == 1 ? "1 day" : days + " days";
        int inserted = 0;
        List<UUID> admins = adminIds(tenantId);
        for (UUID adminId : admins) {
            inserted += jdbcTemplate.update("""
                    INSERT INTO polar_notif.notif_notifications
                        (notification_id, tenant_id, user_id, template_code, title, body,
                         entity_type, entity_id, action_url, is_read, created_at)
                    VALUES (gen_random_uuid(), ?, ?, ?, ?, ?, 'SUBSCRIPTION',
                            ?, '/dashboard/settings/subscription', FALSE, CURRENT_TIMESTAMP)
                    ON CONFLICT DO NOTHING
                    """, tenantId, adminId, templateCode,
                    "Subscription renews in " + dayLabel,
                    "Your paid plan period ends in " + dayLabel
                            + ". Renew from Billing to avoid the 7-day overdue lock.",
                    subscription.getSubscriptionId());
        }
        subscription.advancePeriodReminderStage(stage, SYSTEM_ACTOR);
        subscriptionRepository.saveAndFlush(subscription);
        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("subscriptionId", subscription.getSubscriptionId().toString());
        metadata.put("thresholdDays", threshold);
        metadata.put("daysRemaining", days);
        metadata.put("periodEnd", subscription.getCurrentPeriodEnd().toString());
        auditService.recordSystem(tenantId, "SUBSCRIPTION_PAYMENT_REMINDER_SENT",
                "TENANT", tenantId, metadata);
        return inserted;
    }

    /**
     * G-10: dunning reminders after a paid period ends (day 1, 3 and 7 of the
     * 7-day grace window). Sends in-app notices to tenant admins and advances
     * the stored dunning stage.
     */
    private int dunningReminder(UUID tenantId, SubscriptionAccess access) {
        LocalDate today = LocalDate.now(TenantSubscriptionService.BILLING_ZONE);
        long daysPast = ChronoUnit.DAYS.between(access.currentPeriodEnd(), today);
        if (daysPast < 0) {
            return 0;
        }
        int threshold = daysPast >= 7 ? 7 : (daysPast >= 3 ? 3 : 1);
        int stage = threshold == 7 ? 3 : (threshold == 3 ? 2 : 1);
        List<TenantSubscription> live = subscriptionRepository.findLiveForUpdate(
                tenantId, List.of(TenantSubscription.STATUS_PAST_DUE));
        if (live.isEmpty()) {
            return 0;
        }
        TenantSubscription subscription = live.get(0);
        if (subscription.getDunningStage() >= stage) {
            return 0;
        }
        String templateCode = "BILLING_DUNNING_DAY_" + threshold;
        String title = threshold == 7 ? "Subscription locked"
                : (threshold == 3 ? "Payment overdue - 3 days" : "Payment overdue");
        String body = threshold == 7
                ? "Your grace period has ended. Renew from Billing to restore access."
                : (threshold == 3
                        ? "Your subscription is 3 days overdue. Renew to keep access after the grace period."
                        : "Your paid period has ended. Renew within the 7-day grace period to avoid a lock.");
        int inserted = 0;
        for (UUID adminId : adminIds(tenantId)) {
            inserted += jdbcTemplate.update("""
                    INSERT INTO polar_notif.notif_notifications
                        (notification_id, tenant_id, user_id, template_code, title, body,
                         entity_type, entity_id, action_url, is_read, created_at)
                    VALUES (gen_random_uuid(), ?, ?, ?, ?, ?, 'SUBSCRIPTION',
                            ?, '/dashboard/settings/subscription', FALSE, CURRENT_TIMESTAMP)
                    ON CONFLICT DO NOTHING
                    """, tenantId, adminId, templateCode, title, body,
                    subscription.getSubscriptionId());
        }
        subscription.advanceDunningStage(stage, SYSTEM_ACTOR);
        subscriptionRepository.saveAndFlush(subscription);
        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("subscriptionId", subscription.getSubscriptionId().toString());
        metadata.put("templateCode", templateCode);
        metadata.put("dunningStage", stage);
        metadata.put("daysPastDue", daysPast);
        metadata.put("periodEnd", subscription.getCurrentPeriodEnd().toString());
        auditService.recordSystem(tenantId, "BILLING_DUNNING_SENT", "TENANT", tenantId, metadata);
        return inserted;
    }

    private List<UUID> adminIds(UUID tenantId) {
        return jdbcTemplate.queryForList("""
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
    }

    private int notifyAdmins(UUID tenantId, int threshold, long days, UUID subscriptionId) {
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
        String templateCode = "SUBSCRIPTION_TRIAL_REMINDER_" + threshold;
        String dayLabel = days == 1 ? "1 day" : days + " days";
        String title = days <= 1
                ? "Free trial ends tomorrow"
                : "Free trial ends in " + dayLabel;
        String body = "Your free trial ends in " + dayLabel
                + ". Choose a paid plan from Subscription settings to keep access.";
        int inserted = 0;
        for (UUID adminId : admins) {
            inserted += jdbcTemplate.update("""
                    INSERT INTO polar_notif.notif_notifications
                        (notification_id, tenant_id, user_id, template_code, title, body,
                         entity_type, entity_id, action_url, is_read, created_at)
                    VALUES (gen_random_uuid(), ?, ?, ?, ?, ?, 'SUBSCRIPTION_TRIAL',
                            ?, '/dashboard/settings/subscription', FALSE, CURRENT_TIMESTAMP)
                    ON CONFLICT DO NOTHING
                    """, tenantId, adminId, templateCode, title, body, subscriptionId);
        }
        return inserted;
    }
}
