package com.polar.hrms.notif.dto;

import java.time.Instant;
import java.util.UUID;

public record NotificationResponse(
        UUID notificationId,
        String templateCode,
        String title,
        String body,
        String entityType,
        UUID entityId,
        String actionUrl,
        boolean read,
        Instant readAt,
        Instant createdAt) {
}
