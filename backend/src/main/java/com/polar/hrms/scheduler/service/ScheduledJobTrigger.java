package com.polar.hrms.scheduler.service;

import com.polar.hrms.billing.BillingService;
import com.polar.hrms.scheduler.entity.JobRun;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Cron dispatch. Only registered when app.scheduler.enabled=true; the default
 * is disabled until an operator verifies backups in production (D-56).
 */
@Component
@ConditionalOnProperty(
        prefix = "app.scheduler",
        name = "enabled",
        havingValue = "true")
public class ScheduledJobTrigger {

    private static final Logger log = LoggerFactory.getLogger(ScheduledJobTrigger.class);

    private final TenantJobRunner runner;
    private final BillingService billingService;

    public ScheduledJobTrigger(TenantJobRunner runner, BillingService billingService) {
        this.runner = runner;
        this.billingService = billingService;
    }

    @Scheduled(cron = "${app.scheduler.auto-absent-cron:0 15 2 * * *}")
    public void autoAbsent() {
        log.info("Triggering scheduled job {}", JobRun.AUTO_ABSENT_MARKER);
        runner.runForAllTenants(JobRun.AUTO_ABSENT_MARKER);
    }

    @Scheduled(cron = "${app.scheduler.leave-accrual-cron:0 30 2 1 * *}")
    public void leaveAccrual() {
        log.info("Triggering scheduled job {}", JobRun.LEAVE_ACCRUAL);
        runner.runForAllTenants(JobRun.LEAVE_ACCRUAL);
    }

    @Scheduled(cron = "${app.scheduler.retention-cron:0 0 3 * * *}")
    public void auditRetention() {
        log.info("Triggering scheduled job {}", JobRun.AUDIT_RETENTION);
        runner.runForAllTenants(JobRun.AUDIT_RETENTION);
    }

    @Scheduled(cron = "${app.scheduler.breach-reminder-cron:0 0 8 * * *}")
    public void breachDeadlineReminder() {
        log.info("Triggering scheduled job {}", JobRun.BREACH_DEADLINE_REMINDER);
        runner.runForAllTenants(JobRun.BREACH_DEADLINE_REMINDER);
    }

    @Scheduled(cron = "${app.scheduler.data-retention-cron:0 30 3 * * *}")
    public void dataRetention() {
        log.info("Triggering scheduled job {}", JobRun.DATA_RETENTION);
        runner.runForAllTenants(JobRun.DATA_RETENTION);
    }

    @Scheduled(cron = "${app.scheduler.leave-carry-forward-cron:0 45 2 1 1 *}")
    public void leaveCarryForward() {
        log.info("Triggering scheduled job {}", JobRun.LEAVE_CARRY_FORWARD);
        runner.runForAllTenants(JobRun.LEAVE_CARRY_FORWARD);
    }

    @Scheduled(cron = "${app.scheduler.overtime-calculation-cron:0 10 1 * * *}")
    public void overtimeCalculation() {
        log.info("Triggering scheduled job {}", JobRun.OVERTIME_CALCULATION);
        runner.runForAllTenants(JobRun.OVERTIME_CALCULATION);
    }

    @Scheduled(cron = "${app.scheduler.missing-punch-detection-cron:0 5 1 * * *}")
    public void missingPunchDetection() {
        log.info("Triggering scheduled job {}", JobRun.MISSING_PUNCH_DETECTION);
        runner.runForAllTenants(JobRun.MISSING_PUNCH_DETECTION);
    }

    @Scheduled(cron = "${app.scheduler.notification-retry-cron:0 */15 * * * *}")
    public void notificationRetry() {
        log.info("Triggering scheduled job {}", JobRun.NOTIFICATION_RETRY);
        runner.runForAllTenants(JobRun.NOTIFICATION_RETRY);
    }

    @Scheduled(cron = "${app.scheduler.document-expiry-cron:0 0 7 * * *}")
    public void documentExpiryAlerts() {
        log.info("Triggering scheduled job {}", JobRun.DOCUMENT_EXPIRY_ALERTS);
        runner.runForAllTenants(JobRun.DOCUMENT_EXPIRY_ALERTS);
    }

    @Scheduled(cron = "${app.scheduler.leave-escalation-cron:0 */30 * * * *}")
    public void leaveEscalationScan() {
        log.info("Triggering scheduled job {}", JobRun.LEAVE_ESCALATION_SCAN);
        runner.runForAllTenants(JobRun.LEAVE_ESCALATION_SCAN);
    }

    @Scheduled(cron = "${app.scheduler.report-schedule-cron:0 0 * * * *}")
    public void reportScheduleRun() {
        log.info("Triggering scheduled job {}", JobRun.REPORT_SCHEDULE_RUN);
        runner.runForAllTenants(JobRun.REPORT_SCHEDULE_RUN);
    }

    @Scheduled(cron = "${app.scheduler.offboarding-grace-expiry-cron:0 5 0 * * *}")
    public void offboardingGraceExpiry() {
        log.info("Triggering scheduled job {}", JobRun.OFFBOARDING_GRACE_EXPIRY);
        runner.runForAllTenants(JobRun.OFFBOARDING_GRACE_EXPIRY);
    }

    @Scheduled(cron = "${app.scheduler.subscription-trial-reminder-cron:0 0 9 * * *}")
    public void subscriptionTrialReminder() {
        log.info("Triggering scheduled job {}", JobRun.SUBSCRIPTION_TRIAL_REMINDER);
        runner.runForAllTenants(JobRun.SUBSCRIPTION_TRIAL_REMINDER);
    }

    @Scheduled(cron = "${app.scheduler.billing-reconcile-cron:0 */15 * * * *}")
    public void billingReconcile() {
        log.info("Triggering scheduled job {}", JobRun.BILLING_RECONCILE);
        try {
            billingService.reconcileGatewaySettlements();
        } catch (RuntimeException ex) {
            log.warn("Scheduled settlement reconciliation failed: {}",
                    ex.getClass().getSimpleName());
        }
        runner.runForAllTenants(JobRun.BILLING_RECONCILE);
    }
}
