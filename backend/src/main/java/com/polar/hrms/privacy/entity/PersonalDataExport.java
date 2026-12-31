package com.polar.hrms.privacy.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "priv_data_exports", schema = "polar_priv")
public class PersonalDataExport {

    @Id
    @Column(name = "export_request_id", nullable = false, updatable = false)
    private UUID exportRequestId;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "employee_id", nullable = false, updatable = false)
    private UUID employeeId;

    @Column(name = "requested_by", nullable = false, updatable = false)
    private UUID requestedBy;

    @Column(name = "requested_for_self", nullable = false, updatable = false)
    private boolean requestedForSelf;

    @Column(name = "format", nullable = false, length = 10)
    private String format;

    @Column(name = "status", nullable = false, length = 20)
    private String status;

    @Column(name = "payload", nullable = false)
    private String payload;

    @Column(name = "row_cap", nullable = false)
    private int rowCap;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "downloaded_at")
    private Instant downloadedAt;

    @Column(name = "download_count", nullable = false)
    private int downloadCount;

    @Column(name = "created_by", nullable = false, updatable = false)
    private UUID createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_by", nullable = false)
    private UUID updatedBy;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "is_deleted", nullable = false)
    private boolean isDeleted;

    protected PersonalDataExport() {
    }

    public PersonalDataExport(
            UUID tenantId,
            UUID employeeId,
            UUID requestedBy,
            boolean requestedForSelf,
            String format,
            String payload,
            int rowCap,
            Instant expiresAt,
            UUID actorId) {
        Instant now = Instant.now();
        this.exportRequestId = UUID.randomUUID();
        this.tenantId = tenantId;
        this.employeeId = employeeId;
        this.requestedBy = requestedBy;
        this.requestedForSelf = requestedForSelf;
        this.format = format;
        this.status = "COMPLETED";
        this.payload = payload;
        this.rowCap = rowCap;
        this.expiresAt = expiresAt;
        this.downloadCount = 0;
        this.createdBy = actorId;
        this.createdAt = now;
        this.updatedBy = actorId;
        this.updatedAt = now;
        this.isDeleted = false;
    }

    public void recordDownload(Instant now, UUID actorId) {
        this.downloadedAt = now;
        this.downloadCount = this.downloadCount + 1;
        this.updatedBy = actorId;
        this.updatedAt = now;
    }

    public UUID getExportRequestId() {
        return exportRequestId;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public UUID getEmployeeId() {
        return employeeId;
    }

    public UUID getRequestedBy() {
        return requestedBy;
    }

    public boolean isRequestedForSelf() {
        return requestedForSelf;
    }

    public String getFormat() {
        return format;
    }

    public String getStatus() {
        return status;
    }

    public String getPayload() {
        return payload;
    }

    public int getRowCap() {
        return rowCap;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public Instant getDownloadedAt() {
        return downloadedAt;
    }

    public int getDownloadCount() {
        return downloadCount;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public boolean isExpired(Instant now) {
        return now.isAfter(expiresAt);
    }
}
