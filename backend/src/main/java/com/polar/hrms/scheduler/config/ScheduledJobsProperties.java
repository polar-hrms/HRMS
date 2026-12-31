package com.polar.hrms.scheduler.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.scheduler")
public class ScheduledJobsProperties {

    /**
     * Cron dispatch is disabled until an operator explicitly enables it after
     * backups are verified in production (D-56). Manual triggers remain
     * available to tenant administrators.
     */
    private boolean enabled = false;

    /** 02:15 tenant-local daily. */
    private String autoAbsentCron = "0 15 2 * * *";

    /** 02:30 tenant-local on the first day of each month. */
    private String leaveAccrualCron = "0 30 2 1 * *";

    /** 03:00 daily on the application clock; it only deletes expired rows. */
    private String retentionCron = "0 0 3 * * *";

    /** 03:30 daily; data-category retention job (dry-run by default). */
    private String dataRetentionCron = "0 30 3 * * *";

    /** 08:00 daily; breach deadline reminders. */
    private String breachReminderCron = "0 0 8 * * *";

    /** 07:00 daily; employee document expiry alerts. */
    private String documentExpiryCron = "0 0 7 * * *";

    public String getDocumentExpiryCron() {
        return documentExpiryCron;
    }

    public void setDocumentExpiryCron(String documentExpiryCron) {
        this.documentExpiryCron = documentExpiryCron;
    }

    public String getBreachReminderCron() {
        return breachReminderCron;
    }

    public void setBreachReminderCron(String breachReminderCron) {
        this.breachReminderCron = breachReminderCron;
    }

    public String getDataRetentionCron() {
        return dataRetentionCron;
    }

    public void setDataRetentionCron(String dataRetentionCron) {
        this.dataRetentionCron = dataRetentionCron;
    }

    /** 02:45 every 1 January, tenant-local. */
    private String leaveCarryForwardCron = "0 45 2 1 1 *";

    /** 01:10 daily, tenant-local, after the previous day closes. */
    private String overtimeCalculationCron = "0 10 1 * * *";

    /** 01:05 daily, tenant-local. */
    private String missingPunchDetectionCron = "0 5 1 * * *";

    /** Every 15 minutes; retries failed workflow email outbox rows. */
    private String notificationRetryCron = "0 */15 * * * *";

    /** Every 30 minutes; escalates overdue leave approval stages. */
    private String leaveEscalationCron = "0 */30 * * * *";

    /** Every hour; runs due scheduled reports. */
    private String reportScheduleCron = "0 0 * * * *";

    public String getReportScheduleCron() {
        return reportScheduleCron;
    }

    public void setReportScheduleCron(String reportScheduleCron) {
        this.reportScheduleCron = reportScheduleCron;
    }

    public String getLeaveEscalationCron() {
        return leaveEscalationCron;
    }

    public void setLeaveEscalationCron(String leaveEscalationCron) {
        this.leaveEscalationCron = leaveEscalationCron;
    }

    /** 00:05 daily; suspends tenants whose offboarding grace period ended. */
    private String offboardingGraceExpiryCron = "0 5 0 * * *";

    /** 09:00 IST daily; reminds tenant admins 7, 3 and 1 days before trial expiry. */
    private String subscriptionTrialReminderCron = "0 0 9 * * *";

    public String getSubscriptionTrialReminderCron() {
        return subscriptionTrialReminderCron;
    }

    public void setSubscriptionTrialReminderCron(String subscriptionTrialReminderCron) {
        this.subscriptionTrialReminderCron = subscriptionTrialReminderCron;
    }

    public String getOffboardingGraceExpiryCron() {
        return offboardingGraceExpiryCron;
    }

    public void setOffboardingGraceExpiryCron(String offboardingGraceExpiryCron) {
        this.offboardingGraceExpiryCron = offboardingGraceExpiryCron;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public String getAutoAbsentCron() {
        return autoAbsentCron;
    }

    public void setAutoAbsentCron(String autoAbsentCron) {
        this.autoAbsentCron = autoAbsentCron;
    }

    public String getLeaveAccrualCron() {
        return leaveAccrualCron;
    }

    public void setLeaveAccrualCron(String leaveAccrualCron) {
        this.leaveAccrualCron = leaveAccrualCron;
    }

    public String getRetentionCron() {
        return retentionCron;
    }

    public void setRetentionCron(String retentionCron) {
        this.retentionCron = retentionCron;
    }

    public String getLeaveCarryForwardCron() {
        return leaveCarryForwardCron;
    }

    public void setLeaveCarryForwardCron(String leaveCarryForwardCron) {
        this.leaveCarryForwardCron = leaveCarryForwardCron;
    }

    public String getOvertimeCalculationCron() {
        return overtimeCalculationCron;
    }

    public void setOvertimeCalculationCron(String overtimeCalculationCron) {
        this.overtimeCalculationCron = overtimeCalculationCron;
    }

    public String getMissingPunchDetectionCron() {
        return missingPunchDetectionCron;
    }

    public void setMissingPunchDetectionCron(String missingPunchDetectionCron) {
        this.missingPunchDetectionCron = missingPunchDetectionCron;
    }

    public String getNotificationRetryCron() {
        return notificationRetryCron;
    }

    public void setNotificationRetryCron(String notificationRetryCron) {
        this.notificationRetryCron = notificationRetryCron;
    }
}
