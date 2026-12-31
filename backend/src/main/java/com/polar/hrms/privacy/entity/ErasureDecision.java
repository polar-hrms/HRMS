package com.polar.hrms.privacy.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "priv_erasure_decisions", schema = "polar_priv")
public class ErasureDecision {

    @Id
    @Column(name = "decision_id", nullable = false, updatable = false)
    private UUID decisionId;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "erasure_request_id", nullable = false, updatable = false)
    private UUID erasureRequestId;

    @Column(name = "actor_user_id", nullable = false, updatable = false)
    private UUID actorUserId;

    @Column(name = "decision", nullable = false, length = 20)
    private String decision;

    @Column(name = "remarks", length = 2000)
    private String remarks;

    @Column(name = "legal_hold", nullable = false)
    private boolean legalHold;

    @Column(name = "legal_hold_reason", length = 500)
    private String legalHoldReason;

    @Column(name = "decided_at", nullable = false)
    private Instant decidedAt;

    @Column(name = "status", nullable = false)
    private short status;

    @Column(name = "is_active", nullable = false)
    private boolean isActive;

    @Column(name = "is_deleted", nullable = false)
    private boolean isDeleted;

    @Column(name = "created_by", nullable = false, updatable = false)
    private UUID createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_by", nullable = false)
    private UUID updatedBy;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "deleted_by")
    private UUID deletedBy;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    @Column(name = "row_version", nullable = false)
    private long rowVersion;

    @Column(name = "remarks_extra")
    private String remarksExtra;

    protected ErasureDecision() {
    }

    public ErasureDecision(
            UUID tenantId,
            UUID erasureRequestId,
            UUID actorUserId,
            String decision,
            String remarks,
            boolean legalHold,
            String legalHoldReason) {
        Instant now = Instant.now();
        this.decisionId = UUID.randomUUID();
        this.tenantId = tenantId;
        this.erasureRequestId = erasureRequestId;
        this.actorUserId = actorUserId;
        this.decision = decision;
        this.remarks = remarks;
        this.legalHold = legalHold;
        this.legalHoldReason = legalHoldReason;
        this.decidedAt = now;
        this.status = 1;
        this.isActive = true;
        this.isDeleted = false;
        this.createdBy = actorUserId;
        this.createdAt = now;
        this.updatedBy = actorUserId;
        this.updatedAt = now;
        this.rowVersion = 1;
    }

    public UUID getDecisionId() {
        return decisionId;
    }

    public UUID getActorUserId() {
        return actorUserId;
    }

    public String getDecision() {
        return decision;
    }

    public String getRemarks() {
        return remarks;
    }

    public boolean isLegalHold() {
        return legalHold;
    }

    public String getLegalHoldReason() {
        return legalHoldReason;
    }

    public Instant getDecidedAt() {
        return decidedAt;
    }
}
