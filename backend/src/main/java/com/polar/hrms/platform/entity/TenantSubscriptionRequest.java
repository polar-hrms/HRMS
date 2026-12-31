package com.polar.hrms.platform.entity;

import com.polar.hrms.common.persistence.BaseTenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/**
 * Tenant plan subscription request. RLS-protected; tenant reads and writes run
 * inside a tenant transaction, platform reads run with the platform flag.
 */
@Entity
@Table(name = "tenant_subscription_requests", schema = "polar_tenant")
public class TenantSubscriptionRequest extends BaseTenantEntity {

    public static final String STATUS_PENDING = "PENDING";
    public static final String STATUS_APPROVED = "APPROVED";
    public static final String STATUS_REJECTED = "REJECTED";
    public static final String STATUS_CANCELLED = "CANCELLED";

    @Id
    @Column(name = "request_id", nullable = false, updatable = false)
    private UUID requestId;

    @Column(name = "plan_id", nullable = false)
    private UUID planId;

    @Column(name = "request_status", nullable = false, length = 20)
    private String requestStatus;

    @Column(name = "note", length = 500)
    private String note;

    @Column(name = "decision_note", length = 500)
    private String decisionNote;

    @Column(name = "decided_by")
    private UUID decidedBy;

    @Column(name = "decided_at")
    private Instant decidedAt;

    @Column(name = "subscription_id")
    private UUID subscriptionId;

    protected TenantSubscriptionRequest() {
    }

    public TenantSubscriptionRequest(UUID tenantId, UUID planId, String note, UUID actorId) {
        this.requestId = UUID.randomUUID();
        initializeCommon(tenantId, actorId);
        this.planId = planId;
        this.requestStatus = STATUS_PENDING;
        this.note = note;
    }

    public void approve(UUID actorId, String decisionNote, UUID subscriptionId) {
        this.requestStatus = STATUS_APPROVED;
        this.decisionNote = decisionNote;
        this.decidedBy = actorId;
        this.decidedAt = Instant.now();
        this.subscriptionId = subscriptionId;
        touch(actorId);
    }

    public void reject(UUID actorId, String decisionNote) {
        this.requestStatus = STATUS_REJECTED;
        this.decisionNote = decisionNote;
        this.decidedBy = actorId;
        this.decidedAt = Instant.now();
        touch(actorId);
    }

    public void cancel(UUID actorId) {
        this.requestStatus = STATUS_CANCELLED;
        this.decidedBy = actorId;
        this.decidedAt = Instant.now();
        touch(actorId);
    }

    public UUID getRequestId() {
        return requestId;
    }

    public UUID getPlanId() {
        return planId;
    }

    public String getRequestStatus() {
        return requestStatus;
    }

    public String getNote() {
        return note;
    }

    public String getDecisionNote() {
        return decisionNote;
    }

    public UUID getDecidedBy() {
        return decidedBy;
    }

    public Instant getDecidedAt() {
        return decidedAt;
    }

    public UUID getSubscriptionId() {
        return subscriptionId;
    }
}
