package com.polar.hrms.audit.dto;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public record AuditEventResponse(
        UUID auditId,
        UUID tenantId,
        UUID actorUserId,
        String actorType,
        String actorName,
        String action,
        String entityType,
        UUID entityId,
        String requestId,
        String ipAddress,
        String userAgent,
        Map<String, Object> safeMetadata,
        Instant occurredAt) {
}
