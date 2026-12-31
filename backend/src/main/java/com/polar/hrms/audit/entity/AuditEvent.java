package com.polar.hrms.audit.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * Append-only audit event. Reduced common columns only: no updated/deleted or
 * active columns, and the database trigger rejects UPDATE and DELETE.
 */
@Entity
@Table(name = "audit_events", schema = "polar_audit")
public class AuditEvent {

    public static final String ACTOR_USER = "USER";
    public static final String ACTOR_SYSTEM = "SYSTEM";
    public static final String ACTOR_PLATFORM_ADMIN = "PLATFORM_ADMIN";

    @Id
    @Column(name = "audit_id", nullable = false, updatable = false)
    private UUID auditId;

    @Column(name = "tenant_id", updatable = false)
    private UUID tenantId;

    @Column(name = "actor_user_id", updatable = false)
    private UUID actorUserId;

    @Column(name = "actor_type", nullable = false, length = 20, updatable = false)
    private String actorType;

    @Column(name = "action", nullable = false, length = 80, updatable = false)
    private String action;

    @Column(name = "entity_type", length = 60, updatable = false)
    private String entityType;

    @Column(name = "entity_id", updatable = false)
    private UUID entityId;

    @Column(name = "request_id", length = 100, updatable = false)
    private String requestId;

    @Column(name = "ip_address", length = 45, updatable = false)
    private String ipAddress;

    @Column(name = "user_agent", length = 500, updatable = false)
    private String userAgent;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "safe_metadata", columnDefinition = "jsonb", updatable = false)
    private Map<String, Object> safeMetadata;

    @Column(name = "occurred_at", nullable = false, updatable = false)
    private Instant occurredAt;

    @Column(name = "created_by", nullable = false, updatable = false)
    private UUID createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "row_version", nullable = false, updatable = false)
    private long rowVersion;

    @Column(name = "remarks")
    private String remarks;

    protected AuditEvent() {
    }

    public AuditEvent(
            UUID tenantId,
            UUID actorUserId,
            String actorType,
            String action,
            String entityType,
            UUID entityId,
            String requestId,
            String ipAddress,
            String userAgent,
            Map<String, Object> safeMetadata) {
        Instant now = Instant.now();
        this.auditId = UUID.randomUUID();
        this.tenantId = tenantId;
        this.actorUserId = actorUserId;
        this.actorType = actorType;
        this.action = action;
        this.entityType = entityType;
        this.entityId = entityId;
        this.requestId = requestId;
        this.ipAddress = ipAddress;
        this.userAgent = userAgent;
        this.safeMetadata = safeMetadata;
        this.occurredAt = now;
        this.createdBy = actorUserId == null
                ? UUID.fromString("00000000-0000-0000-0000-000000000000")
                : actorUserId;
        this.createdAt = now;
        this.rowVersion = 1;
    }

    public UUID getAuditId() {
        return auditId;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public UUID getActorUserId() {
        return actorUserId;
    }

    public String getActorType() {
        return actorType;
    }

    public String getAction() {
        return action;
    }

    public String getEntityType() {
        return entityType;
    }

    public UUID getEntityId() {
        return entityId;
    }

    public String getRequestId() {
        return requestId;
    }

    public String getIpAddress() {
        return ipAddress;
    }

    public String getUserAgent() {
        return userAgent;
    }

    public Map<String, Object> getSafeMetadata() {
        return safeMetadata;
    }

    public Instant getOccurredAt() {
        return occurredAt;
    }

    public UUID getCreatedBy() {
        return createdBy;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public long getRowVersion() {
        return rowVersion;
    }

    public String getRemarks() {
        return remarks;
    }
}
