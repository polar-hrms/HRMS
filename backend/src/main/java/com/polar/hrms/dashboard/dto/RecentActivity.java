package com.polar.hrms.dashboard.dto;

import java.time.Instant;
import java.util.UUID;

/**
 * One recent audit event shown on the administration dashboard. Phase 9
 * (D-50/D-62) sources this from polar_audit.audit_events.
 */
public record RecentActivity(
        String eventType,
        Instant occurredAt,
        UUID actorUserId,
        String actorName,
        String summary,
        UUID referenceId,
        String referenceType) {
}
