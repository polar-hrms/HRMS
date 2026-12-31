package com.polar.hrms.billing;

import com.polar.hrms.audit.service.AuditService;
import com.polar.hrms.exception.BusinessException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Billing outbox event queue (G-05): retries with backoff, dead-letter state,
 * replay, and operational alerts. Events are idempotent by event_key.
 */
@Service
public class BillingEventService {

    private static final UUID SYSTEM_ACTOR =
            UUID.fromString("00000000-0000-0000-0000-000000000000");
    private static final int MAX_ATTEMPTS = 5;

    private final JdbcTemplate jdbc;
    private final AuditService auditService;
    private final JsonMapper objectMapper;

    public BillingEventService(JdbcTemplate jdbc, AuditService auditService,
                               JsonMapper objectMapper) {
        this.jdbc = jdbc;
        this.auditService = auditService;
        this.objectMapper = objectMapper;
    }

    public UUID enqueue(String eventType, String eventKey, UUID tenantId, UUID aggregateId,
                        Map<String, Object> payload, String bookMode) {
        String book = "LIVE".equalsIgnoreCase(bookMode) ? "LIVE" : "DEMO";
        String json;
        try {
            json = objectMapper.writeValueAsString(payload == null ? Map.of() : payload);
        } catch (RuntimeException ex) {
            json = "{}";
        }
        List<UUID> rows = jdbc.query("""
                INSERT INTO polar_sys.billing_events
                    (event_id, event_key, event_type, tenant_id, aggregate_id, payload,
                     book_mode, event_status, attempts, max_attempts, next_attempt_at)
                VALUES (gen_random_uuid(), ?, ?, ?, ?, ?::jsonb, ?, 'PENDING', 0, ?, CURRENT_TIMESTAMP)
                ON CONFLICT (event_key) DO NOTHING
                RETURNING event_id
                """, (rs, rowNum) -> rs.getObject(1, UUID.class),
                eventKey, eventType, tenantId, aggregateId, json, book, MAX_ATTEMPTS);
        UUID id = rows.isEmpty() ? null : rows.get(0);
        if (id != null) {
            try {
                auditService.recordPlatformSystemEvent("BILLING_EVENT_RECORDED", "BILLING_EVENT",
                        id, Map.of("eventType", eventType, "eventKey", eventKey,
                                "tenantId", tenantId == null ? "" : tenantId.toString()));
            } catch (RuntimeException ignored) {
            }
        }
        return id;
    }

    /** Processes due events for one tenant. Returns the number of events handled. */
    public int processDueForTenant(UUID tenantId) {
        List<Map<String, Object>> due = jdbc.queryForList("""
                SELECT * FROM polar_sys.billing_events
                WHERE event_status IN ('PENDING', 'FAILED', 'PROCESSING')
                  AND next_attempt_at <= CURRENT_TIMESTAMP
                  AND (tenant_id = ? OR (?::uuid IS NULL AND tenant_id IS NULL))
                ORDER BY created_at
                LIMIT 100
                """, tenantId, tenantId);
        int processed = 0;
        for (Map<String, Object> event : due) {
            processed += processEvent(event);
        }
        return processed;
    }

    public int processAllDue() {
        List<Map<String, Object>> due = jdbc.queryForList("""
                SELECT * FROM polar_sys.billing_events
                WHERE event_status IN ('PENDING', 'FAILED', 'PROCESSING')
                  AND next_attempt_at <= CURRENT_TIMESTAMP
                ORDER BY created_at
                LIMIT 100
                """);
        int processed = 0;
        for (Map<String, Object> event : due) {
            processed += processEvent(event);
        }
        return processed;
    }

    private int processEvent(Map<String, Object> event) {
        UUID eventId = uuid(event.get("event_id"));
        UUID tenantId = uuid(event.get("tenant_id"));
        String eventType = str(event.get("event_type"));
        int attempts = ((Number) event.get("attempts")).intValue() + 1;
        int maxAttempts = ((Number) event.get("max_attempts")).intValue();
        String payload = str(event.get("payload"));
        // The 5-minute lease in next_attempt_at lets the scheduler reclaim an
        // event left in PROCESSING by a crash. A running worker keeps the claim
        // because it completes or fails the row before the lease expires.
        int claimed = jdbc.update("""
                UPDATE polar_sys.billing_events
                SET event_status = 'PROCESSING', attempts = ?, last_error = NULL,
                    next_attempt_at = CURRENT_TIMESTAMP + INTERVAL '5 minutes'
                WHERE event_id = ?
                  AND event_status IN ('PENDING', 'FAILED', 'PROCESSING')
                  AND next_attempt_at <= CURRENT_TIMESTAMP
                """, attempts, eventId);
        if (claimed == 0) {
            return 0;
        }
        try {
            dispatch(eventType, tenantId, payload);
            jdbc.update("""
                    UPDATE polar_sys.billing_events
                    SET event_status = 'DONE', processed_at = CURRENT_TIMESTAMP, last_error = NULL
                    WHERE event_id = ?
                    """, eventId);
            if (attempts > 1) {
                auditSystemAction("BILLING_EVENT_RETRIED", eventId,
                        Map.of("eventType", eventType, "attempts", attempts));
            }
            return 1;
        } catch (RuntimeException ex) {
            String error = ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage();
            if (error.length() > 900) {
                error = error.substring(0, 900);
            }
            if (attempts >= maxAttempts) {
                jdbc.update("""
                        UPDATE polar_sys.billing_events
                        SET event_status = 'DEAD', last_error = ?, processed_at = CURRENT_TIMESTAMP
                        WHERE event_id = ?
                        """, error, eventId);
                raiseAlert("EVENT_DEAD", "ERROR", tenantId,
                        "Billing event " + eventType + " moved to dead-letter after "
                                + attempts + " attempts: " + error,
                        Map.of("eventId", eventId.toString(), "eventType", eventType));
                auditSystemAction("BILLING_EVENT_DEAD", eventId,
                        Map.of("eventType", eventType, "attempts", attempts, "error", error));
            } else {
                long delaySeconds = Math.min(300, (long) Math.pow(2, attempts));
                jdbc.update("""
                        UPDATE polar_sys.billing_events
                        SET event_status = 'FAILED', last_error = ?,
                            next_attempt_at = ? 
                        WHERE event_id = ?
                        """, error, Timestamp.from(Instant.now().plusSeconds(delaySeconds)), eventId);
            }
            return 1;
        }
    }

    private void dispatch(String eventType, UUID tenantId, String payload) {
        // Synthetic test hook: a payload may ask the handler to fail N times so
        // retry/backoff/DLQ can be verified without a real downstream outage.
        if (payload != null && payload.contains("\"simulateFailure\"")) {
            Map<?, ?> map = null;
            try {
                map = objectMapper.readValue(payload, Map.class);
            } catch (RuntimeException ignored) {
            }
            if (map != null && map.get("simulateFailure") instanceof Boolean b && b) {
                throw new IllegalStateException("Simulated handler failure");
            }
        }
        // Real handlers: notification/alert side effects are already posted in the
        // business transaction; the outbox records delivery and retries failures.
        switch (eventType) {
            case "PAYMENT_CAPTURED", "PAYMENT_FAILED", "REFUND_ISSUED", "REFUND_SYNCED",
                    "ORDER_EXPIRED", "SUBSCRIPTION_CANCELLED", "SETTLEMENT_IMPORTED" -> {
            }
            default -> {
                // Unknown event types are acknowledged so the queue does not stall.
            }
        }
    }

    public List<Map<String, Object>> listEvents(String status, UUID tenantId) {
        StringBuilder sql = new StringBuilder("""
                SELECT event_id, event_key, event_type, tenant_id, aggregate_id, book_mode,
                       event_status, attempts, max_attempts, last_error, next_attempt_at,
                       created_at, processed_at, payload::text AS payload
                FROM polar_sys.billing_events WHERE 1 = 1
                """);
        List<Object> args = new ArrayList<>();
        if (status != null && !status.isBlank()) {
            sql.append(" AND event_status = ?");
            args.add(status.trim().toUpperCase());
        }
        if (tenantId != null) {
            sql.append(" AND tenant_id = ?");
            args.add(tenantId);
        }
        sql.append(" ORDER BY created_at DESC LIMIT 200");
        List<Map<String, Object>> rows = jdbc.queryForList(sql.toString(), args.toArray());
        List<Map<String, Object>> result = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            result.add(mapEvent(row));
        }
        return result;
    }

    private Map<String, Object> mapEvent(Map<String, Object> row) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("eventId", String.valueOf(row.get("event_id")));
        item.put("eventKey", row.get("event_key"));
        item.put("eventType", row.get("event_type"));
        item.put("tenantId", row.get("tenant_id") == null ? null : row.get("tenant_id").toString());
        item.put("aggregateId", row.get("aggregate_id") == null ? null
                : row.get("aggregate_id").toString());
        item.put("bookMode", row.get("book_mode"));
        item.put("status", row.get("event_status"));
        item.put("attempts", row.get("attempts"));
        item.put("maxAttempts", row.get("max_attempts"));
        item.put("lastError", row.get("last_error"));
        item.put("nextAttemptAt", row.get("next_attempt_at"));
        item.put("createdAt", row.get("created_at"));
        item.put("processedAt", row.get("processed_at"));
        return item;
    }

    public Map<String, Object> replayEvent(UUID eventId, UUID actorId) {
        Map<String, Object> row = first("SELECT * FROM polar_sys.billing_events WHERE event_id = ?",
                eventId);
        if (row == null) {
            throw new BusinessException(HttpStatus.NOT_FOUND, "EVENT_NOT_FOUND",
                    "Billing event was not found");
        }
        String status = str(row.get("event_status"));
        if (!"DEAD".equals(status) && !"FAILED".equals(status)) {
            throw new BusinessException(HttpStatus.CONFLICT, "EVENT_NOT_REPLAYABLE",
                    "Only FAILED or DEAD events can be replayed");
        }
        jdbc.update("""
                UPDATE polar_sys.billing_events
                SET event_status = 'PENDING', attempts = 0, last_error = NULL,
                    next_attempt_at = CURRENT_TIMESTAMP, processed_at = NULL
                WHERE event_id = ?
                """, eventId);
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("eventId", eventId.toString());
        meta.put("previousStatus", status);
        meta.put("tenantId", row.get("tenant_id") == null ? ""
                : row.get("tenant_id").toString());
        try {
            auditService.recordPlatformEvent(actorId, "BILLING_EVENT_REPLAYED", "BILLING_EVENT",
                    eventId, meta);
        } catch (RuntimeException ignored) {
        }
        Map<String, Object> updated = first(
                "SELECT * FROM polar_sys.billing_events WHERE event_id = ?", eventId);
        return mapEvent(updated);
    }

    public Map<String, Object> raiseAlert(String alertType, String severity, UUID tenantId,
                                          String message, Map<String, Object> metadata) {
        UUID alertId = UUID.randomUUID();
        String json;
        try {
            json = objectMapper.writeValueAsString(metadata == null ? Map.of() : metadata);
        } catch (RuntimeException ex) {
            json = "{}";
        }
        jdbc.update("""
                INSERT INTO polar_sys.billing_alerts
                    (alert_id, alert_type, severity, tenant_id, message, metadata)
                VALUES (?, ?, ?, ?, ?, ?::jsonb)
                """, alertId, alertType, severity == null ? "WARNING" : severity,
                tenantId, message, json);
        try {
            auditService.recordPlatformSystemEvent("BILLING_ALERT_RAISED", "BILLING_ALERT",
                    alertId, Map.of("alertType", alertType, "tenantId",
                            tenantId == null ? "" : tenantId.toString()));
        } catch (RuntimeException ignored) {
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("alertId", alertId.toString());
        result.put("alertType", alertType);
        result.put("severity", severity == null ? "WARNING" : severity);
        result.put("message", message);
        result.put("status", "OPEN");
        return result;
    }

    public List<Map<String, Object>> listAlerts(boolean includeAcknowledged) {
        String sql = """
                SELECT * FROM polar_sys.billing_alerts
                """ + (includeAcknowledged ? "" : " WHERE alert_status = 'OPEN' ")
                + " ORDER BY created_at DESC LIMIT 200";
        List<Map<String, Object>> rows = jdbc.queryForList(sql);
        List<Map<String, Object>> result = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            result.add(mapAlert(row));
        }
        return result;
    }

    private Map<String, Object> mapAlert(Map<String, Object> row) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("alertId", String.valueOf(row.get("alert_id")));
        item.put("alertType", row.get("alert_type"));
        item.put("severity", row.get("severity"));
        item.put("tenantId", row.get("tenant_id") == null ? null : row.get("tenant_id").toString());
        item.put("message", row.get("message"));
        item.put("status", row.get("alert_status"));
        item.put("createdAt", row.get("created_at"));
        item.put("acknowledgedBy", row.get("acknowledged_by") == null ? null
                : row.get("acknowledged_by").toString());
        item.put("acknowledgedAt", row.get("acknowledged_at"));
        return item;
    }

    public Map<String, Object> acknowledgeAlert(UUID alertId, UUID actorId) {
        int updated = jdbc.update("""
                UPDATE polar_sys.billing_alerts
                SET alert_status = 'ACKNOWLEDGED', acknowledged_by = ?,
                    acknowledged_at = CURRENT_TIMESTAMP
                WHERE alert_id = ? AND alert_status = 'OPEN'
                """, actorId, alertId);
        if (updated == 0) {
            Map<String, Object> existing = first(
                    "SELECT * FROM polar_sys.billing_alerts WHERE alert_id = ?", alertId);
            if (existing == null) {
                throw new BusinessException(HttpStatus.NOT_FOUND, "ALERT_NOT_FOUND",
                        "Billing alert was not found");
            }
        }
        try {
            auditService.recordPlatformEvent(actorId, "BILLING_ALERT_ACKNOWLEDGED", "BILLING_ALERT",
                    alertId, Map.of("alertId", alertId.toString()));
        } catch (RuntimeException ignored) {
        }
        return mapAlert(first("SELECT * FROM polar_sys.billing_alerts WHERE alert_id = ?", alertId));
    }

    public boolean alertExistsOpen(String alertType) {
        Long count = jdbc.queryForObject("""
                SELECT count(*) FROM polar_sys.billing_alerts
                WHERE alert_type = ? AND alert_status = 'OPEN'
                """, Long.class, alertType);
        return count != null && count > 0;
    }

    private void auditSystemAction(String action, UUID entityId, Map<String, Object> meta) {
        try {
            auditService.recordPlatformSystemEvent(action, "BILLING_EVENT", entityId, meta);
        } catch (RuntimeException ignored) {
        }
    }

    private Map<String, Object> first(String sql, Object... args) {
        List<Map<String, Object>> rows = jdbc.queryForList(sql, args);
        return rows.isEmpty() ? null : rows.get(0);
    }

    private static UUID uuid(Object value) {
        if (value == null) return null;
        if (value instanceof UUID u) return u;
        return UUID.fromString(value.toString());
    }

    private static String str(Object value) {
        return value == null ? null : value.toString();
    }
}
