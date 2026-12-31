package com.polar.hrms.shift.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/** Append-only record of a target employee's consent decision for a swap. */
@Entity
@Table(name = "shift_swap_consent_history", schema = "polar_shift")
public class ShiftSwapConsentHistory {

    public static final String DECISION_ACCEPTED = "ACCEPTED";
    public static final String DECISION_DECLINED = "DECLINED";

    @Id
    @Column(name = "consent_event_id", nullable = false, updatable = false)
    private UUID consentEventId;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "swap_request_id", nullable = false, updatable = false)
    private UUID swapRequestId;

    @Column(name = "decision", nullable = false, updatable = false)
    private String decision;

    @Column(name = "remarks", updatable = false)
    private String remarks;

    @Column(name = "recorded_by", nullable = false, updatable = false)
    private UUID recordedBy;

    @Column(name = "recorded_at", nullable = false, updatable = false)
    private Instant recordedAt;

    @Column(name = "created_by", nullable = false, updatable = false)
    private UUID createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected ShiftSwapConsentHistory() {
    }

    public ShiftSwapConsentHistory(
            UUID tenantId,
            UUID swapRequestId,
            String decision,
            String remarks,
            UUID recordedBy,
            Instant recordedAt) {
        this.consentEventId = UUID.randomUUID();
        this.tenantId = tenantId;
        this.swapRequestId = swapRequestId;
        this.decision = decision;
        this.remarks = remarks;
        this.recordedBy = recordedBy;
        this.recordedAt = recordedAt;
        this.createdBy = recordedBy;
        this.createdAt = recordedAt;
    }

    public UUID getConsentEventId() {
        return consentEventId;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public UUID getSwapRequestId() {
        return swapRequestId;
    }

    public String getDecision() {
        return decision;
    }

    public String getRemarks() {
        return remarks;
    }

    public UUID getRecordedBy() {
        return recordedBy;
    }

    public Instant getRecordedAt() {
        return recordedAt;
    }
}
