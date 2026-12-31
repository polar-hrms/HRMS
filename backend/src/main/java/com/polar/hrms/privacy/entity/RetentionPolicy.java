package com.polar.hrms.privacy.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "priv_retention_policies", schema = "polar_priv")
public class RetentionPolicy {

    @Id
    @Column(name = "policy_id", nullable = false, updatable = false)
    private UUID policyId;

    @Column(name = "tenant_id", updatable = false)
    private UUID tenantId;

    @Column(name = "category", nullable = false, length = 40, updatable = false)
    private String category;

    @Column(name = "retention_days", nullable = false)
    private int retentionDays;

    @Column(name = "action", nullable = false, length = 20)
    private String action;

    @Column(name = "legal_hold", nullable = false)
    private boolean legalHold;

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

    @Column(name = "remarks")
    private String remarks;

    protected RetentionPolicy() {
    }

    public RetentionPolicy(
            UUID tenantId,
            String category,
            int retentionDays,
            String action,
            boolean legalHold,
            UUID actorId) {
        Instant now = Instant.now();
        this.policyId = UUID.randomUUID();
        this.tenantId = tenantId;
        this.category = category;
        this.retentionDays = retentionDays;
        this.action = action;
        this.legalHold = legalHold;
        this.status = 1;
        this.isActive = true;
        this.isDeleted = false;
        this.createdBy = actorId;
        this.createdAt = now;
        this.updatedBy = actorId;
        this.updatedAt = now;
        this.rowVersion = 1;
    }

    public void update(int retentionDays, String action, boolean legalHold, UUID actorId) {
        this.retentionDays = retentionDays;
        this.action = action;
        this.legalHold = legalHold;
        this.updatedBy = actorId;
        this.updatedAt = Instant.now();
        this.rowVersion = this.rowVersion + 1;
    }

    public UUID getPolicyId() {
        return policyId;
    }

    public String getCategory() {
        return category;
    }

    public int getRetentionDays() {
        return retentionDays;
    }

    public String getAction() {
        return action;
    }

    public boolean isLegalHold() {
        return legalHold;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
