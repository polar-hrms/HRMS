package com.polar.hrms.privacy.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "priv_consent_records", schema = "polar_priv")
public class PrivacyConsentRecord {

    @Id
    @Column(name = "consent_id", nullable = false, updatable = false)
    private UUID consentId;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Column(name = "employee_id", updatable = false)
    private UUID employeeId;

    @Column(name = "notice_id", nullable = false, updatable = false)
    private UUID noticeId;

    @Column(name = "notice_version", nullable = false, length = 40, updatable = false)
    private String noticeVersion;

    @Column(name = "purpose", nullable = false, length = 64, updatable = false)
    private String purpose;

    @Column(name = "action", nullable = false, length = 20, updatable = false)
    private String action;

    @Column(name = "ip_address", length = 45, updatable = false)
    private String ipAddress;

    @Column(name = "user_agent", length = 500, updatable = false)
    private String userAgent;

    @Column(name = "recorded_at", nullable = false, updatable = false)
    private Instant recordedAt;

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

    protected PrivacyConsentRecord() {
    }

    public PrivacyConsentRecord(
            UUID tenantId,
            UUID userId,
            UUID employeeId,
            UUID noticeId,
            String noticeVersion,
            String purpose,
            String action,
            String ipAddress,
            String userAgent,
            UUID actorId) {
        Instant now = Instant.now();
        this.consentId = UUID.randomUUID();
        this.tenantId = tenantId;
        this.userId = userId;
        this.employeeId = employeeId;
        this.noticeId = noticeId;
        this.noticeVersion = noticeVersion;
        this.purpose = purpose;
        this.action = action;
        this.ipAddress = ipAddress;
        this.userAgent = userAgent == null ? null
                : userAgent.substring(0, Math.min(userAgent.length(), 500));
        this.recordedAt = now;
        this.status = 1;
        this.isActive = true;
        this.isDeleted = false;
        this.createdBy = actorId;
        this.createdAt = now;
        this.updatedBy = actorId;
        this.updatedAt = now;
        this.rowVersion = 1;
    }

    public UUID getConsentId() {
        return consentId;
    }

    public UUID getNoticeId() {
        return noticeId;
    }

    public String getNoticeVersion() {
        return noticeVersion;
    }

    public String getPurpose() {
        return purpose;
    }

    public String getAction() {
        return action;
    }

    public String getIpAddress() {
        return ipAddress;
    }

    public String getUserAgent() {
        return userAgent;
    }

    public Instant getRecordedAt() {
        return recordedAt;
    }
}
