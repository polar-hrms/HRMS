package com.polar.hrms.privacy.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "priv_privacy_notices", schema = "polar_priv")
public class PrivacyNotice {

    @Id
    @Column(name = "notice_id", nullable = false, updatable = false)
    private UUID noticeId;

    @Column(name = "tenant_id")
    private UUID tenantId;

    @Column(name = "version", nullable = false, length = 40)
    private String version;

    @Column(name = "title", nullable = false, length = 200)
    private String title;

    @Column(name = "content", nullable = false)
    private String content;

    @Column(name = "purpose_summary", nullable = false)
    private String purposeSummary;

    @Column(name = "effective_from", nullable = false)
    private Instant effectiveFrom;

    @Column(name = "published_at", nullable = false)
    private Instant publishedAt;

    @Column(name = "published_by", nullable = false)
    private UUID publishedBy;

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

    protected PrivacyNotice() {
    }

    public PrivacyNotice(
            UUID tenantId,
            String version,
            String title,
            String content,
            String purposeSummary,
            Instant effectiveFrom,
            UUID publishedBy) {
        Instant now = Instant.now();
        this.noticeId = UUID.randomUUID();
        this.tenantId = tenantId;
        this.version = version;
        this.title = title;
        this.content = content;
        this.purposeSummary = purposeSummary;
        this.effectiveFrom = effectiveFrom == null ? now : effectiveFrom;
        this.publishedAt = now;
        this.publishedBy = publishedBy;
        this.status = 1;
        this.isActive = true;
        this.isDeleted = false;
        this.createdBy = publishedBy;
        this.createdAt = now;
        this.updatedBy = publishedBy;
        this.updatedAt = now;
        this.rowVersion = 1;
    }

    public UUID getNoticeId() {
        return noticeId;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public String getVersion() {
        return version;
    }

    public String getTitle() {
        return title;
    }

    public String getContent() {
        return content;
    }

    public String getPurposeSummary() {
        return purposeSummary;
    }

    public Instant getEffectiveFrom() {
        return effectiveFrom;
    }

    public Instant getPublishedAt() {
        return publishedAt;
    }

    public UUID getPublishedBy() {
        return publishedBy;
    }
}
