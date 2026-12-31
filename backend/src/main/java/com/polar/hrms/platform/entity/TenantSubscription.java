package com.polar.hrms.platform.entity;

import com.polar.hrms.common.persistence.BaseTenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Tenant-owned subscription. RLS is enabled and forced on the table, so every
 * read and write must run inside a tenant context.
 */
@Entity
@Table(name = "tenant_subscriptions", schema = "polar_tenant")
public class TenantSubscription extends BaseTenantEntity {

    public static final String STATUS_TRIAL = "TRIAL";
    public static final String STATUS_ACTIVE = "ACTIVE";
    public static final String STATUS_PAST_DUE = "PAST_DUE";
    public static final String STATUS_CANCELLED = "CANCELLED";

    @Id
    @Column(name = "subscription_id", nullable = false, updatable = false)
    private UUID subscriptionId;

    @Column(name = "plan_id", nullable = false)
    private UUID planId;

    @Column(name = "subscription_status", nullable = false, length = 20)
    private String subscriptionStatus;

    @Column(name = "current_period_start", nullable = false)
    private LocalDate currentPeriodStart;

    @Column(name = "current_period_end", nullable = false)
    private LocalDate currentPeriodEnd;

    @Column(name = "trial_ends_at")
    private Instant trialEndsAt;

    @Column(name = "payment_ref", length = 120)
    private String paymentRef;

    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    @Column(name = "trial_reminder_stage", nullable = false)
    private short trialReminderStage;

    @Column(name = "trial_expiry_recorded", nullable = false)
    private boolean trialExpiryRecorded;

    @Column(name = "billing_cycle", nullable = false, length = 10)
    private String billingCycle = "MONTHLY";

    @Column(name = "scheduled_plan_id")
    private UUID scheduledPlanId;

    @Column(name = "scheduled_plan_effective_date")
    private LocalDate scheduledPlanEffectiveDate;

    @Column(name = "past_due_recorded", nullable = false)
    private boolean pastDueRecorded;

    @Column(name = "period_reminder_stage", nullable = false)
    private short periodReminderStage;

    @Column(name = "test_mode", nullable = false)
    private boolean testMode;

    @Column(name = "scheduled_billing_cycle", length = 10)
    private String scheduledBillingCycle;

    @Column(name = "cancel_at_period_end", nullable = false)
    private boolean cancelAtPeriodEnd;

    @Column(name = "cancellation_reason", length = 500)
    private String cancellationReason;

    @Column(name = "cancellation_requested_at")
    private Instant cancellationRequestedAt;

    @Column(name = "subscription_price_paise")
    private Long subscriptionPricePaise;

    @Column(name = "dunning_stage", nullable = false)
    private short dunningStage;

    protected TenantSubscription() {
    }

    public TenantSubscription(UUID tenantId, UUID planId, String status, LocalDate periodStart,
                              LocalDate periodEnd, Instant trialEndsAt, UUID actorId) {
        this.subscriptionId = UUID.randomUUID();
        initializeCommon(tenantId, actorId);
        this.planId = planId;
        this.subscriptionStatus = status;
        this.currentPeriodStart = periodStart;
        this.currentPeriodEnd = periodEnd;
        this.trialEndsAt = trialEndsAt;
        this.trialReminderStage = 0;
    }

    public void changePlan(UUID planId, LocalDate periodStart, LocalDate periodEnd,
                           String status, Instant trialEndsAt, UUID actorId) {
        this.planId = planId;
        this.currentPeriodStart = periodStart;
        this.currentPeriodEnd = periodEnd;
        this.subscriptionStatus = status;
        this.trialEndsAt = trialEndsAt;
        this.trialReminderStage = 0;
        this.trialExpiryRecorded = false;
        this.pastDueRecorded = false;
        this.periodReminderStage = 0;
        this.scheduledPlanId = null;
        this.scheduledPlanEffectiveDate = null;
        this.scheduledBillingCycle = null;
        this.cancelAtPeriodEnd = false;
        this.cancellationReason = null;
        this.cancellationRequestedAt = null;
        this.cancelledAt = null;
        this.dunningStage = 0;
        touch(actorId);
    }

    public void applyScheduledPlan(UUID planId, LocalDate periodStart, LocalDate periodEnd, UUID actorId) {
        this.planId = planId;
        this.currentPeriodStart = periodStart;
        this.currentPeriodEnd = periodEnd;
        this.subscriptionStatus = STATUS_ACTIVE;
        this.trialEndsAt = null;
        this.trialReminderStage = 0;
        this.trialExpiryRecorded = false;
        this.pastDueRecorded = false;
        this.periodReminderStage = 0;
        this.scheduledPlanId = null;
        this.scheduledPlanEffectiveDate = null;
        this.scheduledBillingCycle = null;
        touch(actorId);
    }

    public void schedulePlanChange(UUID planId, String billingCycle, LocalDate effectiveDate, UUID actorId) {
        this.scheduledPlanId = planId;
        this.scheduledBillingCycle = billingCycle;
        this.scheduledPlanEffectiveDate = effectiveDate;
        touch(actorId);
    }

    public void requestCancellation(String reason, UUID actorId) {
        this.cancelAtPeriodEnd = true;
        this.cancellationReason = reason;
        this.cancellationRequestedAt = Instant.now();
        touch(actorId);
    }

    public void cancel(String reason, Instant when, UUID actorId) {
        this.subscriptionStatus = STATUS_CANCELLED;
        this.cancelledAt = when;
        if (reason != null) {
            this.cancellationReason = reason;
        }
        this.scheduledPlanId = null;
        this.scheduledPlanEffectiveDate = null;
        this.scheduledBillingCycle = null;
        touch(actorId);
    }

    public void setSubscriptionPricePaise(Long subscriptionPricePaise) {
        this.subscriptionPricePaise = subscriptionPricePaise;
    }

    public void advanceDunningStage(int stage, UUID actorId) {
        this.dunningStage = (short) stage;
        touch(actorId);
    }

    public String getScheduledBillingCycle() {
        return scheduledBillingCycle;
    }

    public boolean isCancelAtPeriodEnd() {
        return cancelAtPeriodEnd;
    }

    public String getCancellationReason() {
        return cancellationReason;
    }

    public Instant getCancellationRequestedAt() {
        return cancellationRequestedAt;
    }

    public Long getSubscriptionPricePaise() {
        return subscriptionPricePaise;
    }

    public int getDunningStage() {
        return dunningStage;
    }

    public void recordPastDue(UUID actorId) {
        this.subscriptionStatus = STATUS_PAST_DUE;
        this.pastDueRecorded = true;
        touch(actorId);
    }

    public void setBillingCycle(String billingCycle) {
        this.billingCycle = billingCycle;
    }

    public boolean isTestMode() {
        return testMode;
    }

    public void setTestMode(boolean testMode) {
        this.testMode = testMode;
    }

    public void advancePeriodReminderStage(int stage, UUID actorId) {
        this.periodReminderStage = (short) stage;
        touch(actorId);
    }

    public String getBillingCycle() {
        return billingCycle;
    }

    public UUID getScheduledPlanId() {
        return scheduledPlanId;
    }

    public LocalDate getScheduledPlanEffectiveDate() {
        return scheduledPlanEffectiveDate;
    }

    public boolean isPastDueRecorded() {
        return pastDueRecorded;
    }

    public int getPeriodReminderStage() {
        return periodReminderStage;
    }

    public void markTrialExpiryRecorded(UUID actorId) {
        this.trialExpiryRecorded = true;
        touch(actorId);
    }

    public boolean isTrialExpiryRecorded() {
        return trialExpiryRecorded;
    }

    public void advanceTrialReminderStage(int stage, UUID actorId) {
        this.trialReminderStage = (short) stage;
        touch(actorId);
    }

    public int getTrialReminderStage() {
        return trialReminderStage;
    }

    public UUID getSubscriptionId() {
        return subscriptionId;
    }

    public UUID getPlanId() {
        return planId;
    }

    public String getSubscriptionStatus() {
        return subscriptionStatus;
    }

    public LocalDate getCurrentPeriodStart() {
        return currentPeriodStart;
    }

    public LocalDate getCurrentPeriodEnd() {
        return currentPeriodEnd;
    }

    public Instant getTrialEndsAt() {
        return trialEndsAt;
    }

    public void markActive(UUID planId, LocalDate periodStart, LocalDate periodEnd,
                           UUID actorId) {
        changePlan(planId, periodStart, periodEnd, STATUS_ACTIVE, null, actorId);
    }

    public String getPaymentRef() {
        return paymentRef;
    }

    public Instant getCancelledAt() {
        return cancelledAt;
    }
}
