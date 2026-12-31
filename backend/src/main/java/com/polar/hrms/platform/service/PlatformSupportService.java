package com.polar.hrms.platform.service;

import com.polar.hrms.audit.service.AuditService;
import com.polar.hrms.exception.BusinessException;
import com.polar.hrms.platform.dto.PlatformSupportDtos.AnnouncementDelivery;
import com.polar.hrms.platform.dto.PlatformSupportDtos.AnnouncementRequest;
import com.polar.hrms.platform.dto.PlatformSupportDtos.AnnouncementResponse;
import com.polar.hrms.platform.dto.PlatformSupportDtos.ContactLogRequest;
import com.polar.hrms.platform.dto.PlatformSupportDtos.ContactLogResponse;
import com.polar.hrms.platform.dto.PlatformSupportDtos.SupportRequestCreate;
import com.polar.hrms.platform.dto.PlatformSupportDtos.SupportRequestNote;
import com.polar.hrms.platform.dto.PlatformSupportDtos.SupportRequestResponse;
import com.polar.hrms.platform.dto.PlatformSupportDtos.SupportRequestUpdate;
import com.polar.hrms.tenant.PlatformAdminTransactionCallback;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * PADM-023: announcements, tenant contact log and support requests.
 *
 * <p>These tools are for operational metadata only. They must never contain
 * employee, attendance, leave or document content; the API and UI show this
 * personal-data warning on every response.</p>
 */
@Service
public class PlatformSupportService {

    public static final String PERSONAL_DATA_WARNING =
            "Do not enter employee, attendance, leave, document or other personal data here. "
            + "This log is visible to platform operators and may be retained for audit.";
    private static final Set<String> CONTACT_TYPES = Set.of("CALL", "EMAIL", "MEETING", "NOTE");
    private static final Set<String> PRIORITIES = Set.of("LOW", "MEDIUM", "HIGH", "URGENT");
    private static final Set<String> STATUSES =
            Set.of("OPEN", "IN_PROGRESS", "WAITING_TENANT", "RESOLVED", "CLOSED");
    private static final DateTimeFormatter REF_DATE =
            DateTimeFormatter.ofPattern("yyyyMMdd").withZone(ZoneOffset.UTC);

    private final JdbcTemplate jdbc;
    private final AuditService auditService;
    private final PlatformAdminTransactionCallback platformAdminCallback;
    private final TenantAwareTransactionCallback tenantTransactionCallback;

    public PlatformSupportService(JdbcTemplate jdbc, AuditService auditService,
                                  PlatformAdminTransactionCallback platformAdminCallback,
                                  TenantAwareTransactionCallback tenantTransactionCallback) {
        this.jdbc = jdbc;
        this.auditService = auditService;
        this.platformAdminCallback = platformAdminCallback;
        this.tenantTransactionCallback = tenantTransactionCallback;
    }

    private <T> T platform(Supplier<T> action) {
        return platformAdminCallback.execute(action);
    }

    private <T> T tenant(UUID tenantId, Supplier<T> action) {
        return tenantTransactionCallback.executeInTenant(tenantId, action);
    }

    // ------------------------------------------------------------------
    // Announcements
    // ------------------------------------------------------------------

    public List<AnnouncementResponse> listAnnouncements() {
        return platform(() -> jdbc.query("""
                SELECT * FROM polar_sys.platform_announcements
                 WHERE is_deleted = FALSE ORDER BY created_at DESC
                """, (rs, i) -> mapAnnouncement(rs, false)));
    }

    public AnnouncementResponse getAnnouncement(UUID id) {
        return platform(() -> {
            List<AnnouncementResponse> rows = jdbc.query("""
                    SELECT * FROM polar_sys.platform_announcements
                     WHERE announcement_id = ? AND is_deleted = FALSE
                    """, (rs, i) -> mapAnnouncement(rs, true), id);
            if (rows.isEmpty()) {
                throw notFound("Announcement was not found");
            }
            return rows.get(0);
        });
    }

    public AnnouncementResponse createAnnouncement(AnnouncementRequest request, UUID actorId) {
        return platform(() -> createAnnouncementInternal(request, actorId));
    }

    private AnnouncementResponse createAnnouncementInternal(AnnouncementRequest request, UUID actorId) {
        String title = request.title().trim();
        String body = request.body().trim();
        Instant scheduledAt = request.scheduledAt();
        boolean sendNow = request.sendNow() == null || request.sendNow();
        String status = scheduledAt != null && scheduledAt.isAfter(Instant.now()) && !sendNow
                ? "SCHEDULED" : "DRAFT";
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO polar_sys.platform_announcements
                    (announcement_id, title, body, target_plan_code, target_status,
                     scheduled_at, status, created_by, updated_by)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, id, title, body,
                blankToNull(request.targetPlanCode()), request.targetStatus(),
                scheduledAt == null ? null : Timestamp.from(scheduledAt), status,
                actorId, actorId);
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("announcementId", id.toString());
        meta.put("title", title);
        meta.put("targetPlanCode", blankToNull(request.targetPlanCode()));
        meta.put("scheduledAt", scheduledAt == null ? null : scheduledAt.toString());
        auditService.recordPlatformEvent(actorId, status.equals("SCHEDULED")
                ? "PLATFORM_ANNOUNCEMENT_SCHEDULED" : "PLATFORM_ANNOUNCEMENT_CREATED",
                "PLATFORM_ANNOUNCEMENT", id, meta);
        if (sendNow || scheduledAt == null) {
            return sendAnnouncement(id, actorId);
        }
        return getAnnouncement(id);
    }

    public AnnouncementResponse sendAnnouncement(UUID id, UUID actorId) {
        return platform(() -> sendAnnouncementInternal(id, actorId));
    }

    private AnnouncementResponse sendAnnouncementInternal(UUID id, UUID actorId) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT * FROM polar_sys.platform_announcements WHERE announcement_id = ? AND is_deleted = FALSE", id);
        if (rows.isEmpty()) {
            throw notFound("Announcement was not found");
        }
        Map<String, Object> announcement = rows.get(0);
        String targetPlan = (String) announcement.get("target_plan_code");
        Short targetStatus = announcement.get("target_status") == null ? null
                : ((Number) announcement.get("target_status")).shortValue();
        StringBuilder sql = new StringBuilder("""
                SELECT DISTINCT t.tenant_id
                  FROM polar_tenant.tenant_tenants t
                  LEFT JOIN LATERAL (
                      SELECT s.subscription_status, p.code
                        FROM polar_tenant.tenant_subscriptions s
                        JOIN polar_sys.sys_subscription_plans p ON p.plan_id = s.plan_id
                       WHERE s.tenant_id = t.tenant_id AND s.is_deleted = FALSE
                         AND s.subscription_status IN ('TRIAL', 'ACTIVE', 'PAST_DUE')
                       ORDER BY s.updated_at DESC LIMIT 1
                  ) sub ON TRUE
                 WHERE t.is_deleted = FALSE
                """);
        List<Object> args = new ArrayList<>();
        if (targetStatus != null) {
            sql.append(" AND t.status = ?");
            args.add(targetStatus);
        }
        if (targetPlan != null && !targetPlan.isBlank()) {
            sql.append(" AND upper(sub.code) = ?");
            args.add(targetPlan.trim().toUpperCase(Locale.ROOT));
        }
        List<UUID> tenants = jdbc.query(sql.toString(),
                (rs, i) -> rs.getObject("tenant_id", UUID.class), args.toArray());
        int delivered = 0;
        for (UUID tenantId : tenants) {
            try {
                jdbc.update("""
                        INSERT INTO polar_sys.platform_announcement_deliveries
                            (announcement_id, tenant_id, status)
                        VALUES (?, ?, 'SENT')
                        ON CONFLICT (announcement_id, tenant_id) DO NOTHING
                        """, id, tenantId);
                delivered++;
            } catch (Exception ex) {
                jdbc.update("""
                        INSERT INTO polar_sys.platform_announcement_deliveries
                            (announcement_id, tenant_id, status, error_message)
                        VALUES (?, ?, 'FAILED', ?)
                        ON CONFLICT (announcement_id, tenant_id) DO NOTHING
                        """, id, tenantId, ex.getMessage() == null ? "Delivery failed" : ex.getMessage().substring(0, Math.min(500, ex.getMessage().length())));
            }
        }
        jdbc.update("""
                UPDATE polar_sys.platform_announcements
                   SET status = 'SENT', sent_at = CURRENT_TIMESTAMP,
                       updated_by = ?, updated_at = CURRENT_TIMESTAMP, row_version = row_version + 1
                 WHERE announcement_id = ?
                """, actorId, id);
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("announcementId", id.toString());
        meta.put("targetedTenants", tenants.size());
        meta.put("delivered", delivered);
        auditService.recordPlatformEvent(actorId, "PLATFORM_ANNOUNCEMENT_SENT",
                "PLATFORM_ANNOUNCEMENT", id, meta);
        return getAnnouncement(id);
    }

    public List<AnnouncementResponse> announcementsForTenant(UUID tenantId) {
        return tenant(tenantId, () -> jdbc.query("""
                SELECT a.*, d.tenant_id AS delivered_tenant_id, d.delivery_id,
                       d.status AS delivery_status, d.error_message, d.delivered_at
                  FROM polar_sys.platform_announcements a
                  JOIN polar_sys.platform_announcement_deliveries d
                    ON d.announcement_id = a.announcement_id
                 WHERE d.tenant_id = ? AND a.is_deleted = FALSE AND d.status = 'SENT'
                 ORDER BY a.sent_at DESC NULLS LAST, a.created_at DESC
                """, (rs, i) -> {
                    List<AnnouncementDelivery> delivery = List.of(new AnnouncementDelivery(
                            rs.getObject("delivery_id", UUID.class),
                            rs.getObject("delivered_tenant_id", UUID.class),
                            rs.getString("delivery_status"), rs.getString("error_message"),
                            instant(rs.getTimestamp("delivered_at"))));
                    return mapAnnouncement(rs, false, delivery);
                }, tenantId));
    }

    // ------------------------------------------------------------------
    // Contact log
    // ------------------------------------------------------------------

    public List<ContactLogResponse> listContactLog(UUID tenantId) {
        return platform(() -> listContactLogInternal(tenantId));
    }

    private List<ContactLogResponse> listContactLogInternal(UUID tenantId) {
        String sql = """
                SELECT * FROM polar_sys.platform_tenant_contact_log
                 WHERE is_deleted = FALSE
                """ + (tenantId == null ? " ORDER BY contacted_at DESC" : " AND tenant_id = ? ORDER BY contacted_at DESC");
        Object[] args = tenantId == null ? new Object[0] : new Object[]{tenantId};
        return jdbc.query(sql, (rs, i) -> new ContactLogResponse(
                rs.getObject("contact_id", UUID.class),
                rs.getObject("tenant_id", UUID.class),
                rs.getString("contact_type"), rs.getString("subject"),
                rs.getString("notes"), instant(rs.getTimestamp("contacted_at")),
                rs.getObject("created_by", UUID.class),
                instant(rs.getTimestamp("created_at")), PERSONAL_DATA_WARNING), args);
    }

    public ContactLogResponse addContactLog(ContactLogRequest request, UUID actorId) {
        return platform(() -> addContactLogInternal(request, actorId));
    }

    private ContactLogResponse addContactLogInternal(ContactLogRequest request, UUID actorId) {
        if (request.tenantId() == null) {
            throw bad("Tenant is required");
        }
        Integer exists = jdbc.queryForObject(
                "SELECT count(*) FROM polar_tenant.tenant_tenants WHERE tenant_id = ? AND is_deleted = FALSE",
                Integer.class, request.tenantId());
        if (exists == null || exists == 0) {
            throw bad("Tenant was not found");
        }
        String type = request.contactType().trim().toUpperCase(Locale.ROOT);
        if (!CONTACT_TYPES.contains(type)) {
            throw bad("Contact type must be CALL, EMAIL, MEETING or NOTE");
        }
        UUID id = UUID.randomUUID();
        Instant contactedAt = request.contactedAt() == null ? Instant.now() : request.contactedAt();
        jdbc.update("""
                INSERT INTO polar_sys.platform_tenant_contact_log
                    (contact_id, tenant_id, contact_type, subject, notes, contacted_at, created_by)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """, id, request.tenantId(), type, request.subject().trim(),
                request.notes().trim(), Timestamp.from(contactedAt), actorId);
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("contactId", id.toString());
        meta.put("tenantId", request.tenantId().toString());
        meta.put("contactType", type);
        auditService.recordPlatformEvent(actorId, "PLATFORM_CONTACT_LOGGED",
                "TENANT_CONTACT", id, meta);
        return listContactLog(request.tenantId()).stream()
                .filter(entry -> entry.contactId().equals(id)).findFirst()
                .orElseThrow(() -> notFound("Contact log was not found"));
    }

    // ------------------------------------------------------------------
    // Support requests
    // ------------------------------------------------------------------

    public List<SupportRequestResponse> listSupportRequests(String status, UUID tenantId) {
        return platform(() -> listSupportRequestsInternal(status, tenantId));
    }

    public List<SupportRequestResponse> listTenantSupportRequests(UUID tenantId) {
        return tenant(tenantId, () -> listSupportRequestsInternal(null, tenantId));
    }

    private List<SupportRequestResponse> listSupportRequestsInternal(String status, UUID tenantId) {
        StringBuilder sql = new StringBuilder(
                "SELECT * FROM polar_sys.platform_support_requests WHERE is_deleted = FALSE");
        List<Object> args = new ArrayList<>();
        if (status != null && !status.isBlank()) {
            sql.append(" AND status = ?");
            args.add(status.trim().toUpperCase(Locale.ROOT));
        }
        if (tenantId != null) {
            sql.append(" AND tenant_id = ?");
            args.add(tenantId);
        }
        sql.append(" ORDER BY created_at DESC");
        return jdbc.query(sql.toString(), (rs, i) -> mapRequest(rs, true), args.toArray());
    }

    public SupportRequestResponse createSupportRequest(
            SupportRequestCreate request, UUID actorId, UUID tenantIdFromActor) {
        if (tenantIdFromActor != null) {
            return tenant(tenantIdFromActor, () -> createSupportRequestInternal(request, actorId, tenantIdFromActor));
        }
        return platform(() -> createSupportRequestInternal(request, actorId, null));
    }

    private SupportRequestResponse createSupportRequestInternal(
            SupportRequestCreate request, UUID actorId, UUID tenantIdFromActor) {
        UUID tenantId = tenantIdFromActor != null ? tenantIdFromActor : request.tenantId();
        String priority = request.priority() == null ? "MEDIUM"
                : request.priority().trim().toUpperCase(Locale.ROOT);
        if (!PRIORITIES.contains(priority)) {
            throw bad("Priority must be LOW, MEDIUM, HIGH or URGENT");
        }
        UUID id = UUID.randomUUID();
        String ref = "SR-" + REF_DATE.format(Instant.now()) + "-" + id.toString().substring(0, 6).toUpperCase(Locale.ROOT);
        jdbc.update("""
                INSERT INTO polar_sys.platform_support_requests
                    (request_id, reference_number, tenant_id, subject, description,
                     priority, status, created_by, updated_by)
                VALUES (?, ?, ?, ?, ?, ?, 'OPEN', ?, ?)
                """, id, ref, tenantId, request.subject().trim(), request.description().trim(),
                priority, actorId, actorId);
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("requestId", id.toString());
        meta.put("referenceNumber", ref);
        if (tenantId != null) {
            meta.put("tenantId", tenantId.toString());
        }
        if (tenantIdFromActor != null) {
            auditService.record("SUPPORT_REQUEST_CREATED", "SUPPORT_REQUEST", id, meta);
        } else {
            auditService.recordPlatformEvent(actorId, "SUPPORT_REQUEST_CREATED",
                    "SUPPORT_REQUEST", id, meta);
        }
        return findSupportRequest(id, true);
    }

    public SupportRequestResponse updateSupportRequest(
            UUID id, SupportRequestUpdate update, UUID actorId) {
        return platform(() -> updateSupportRequestInternal(id, update, actorId));
    }

    private SupportRequestResponse updateSupportRequestInternal(
            UUID id, SupportRequestUpdate update, UUID actorId) {
        Map<String, Object> current = jdbc.queryForMap(
                "SELECT * FROM polar_sys.platform_support_requests WHERE request_id = ? AND is_deleted = FALSE", id);
        String priority = update.priority() == null ? (String) current.get("priority")
                : update.priority().trim().toUpperCase(Locale.ROOT);
        if (!PRIORITIES.contains(priority)) {
            throw bad("Priority must be LOW, MEDIUM, HIGH or URGENT");
        }
        String status = update.status() == null ? (String) current.get("status")
                : update.status().trim().toUpperCase(Locale.ROOT);
        if (!STATUSES.contains(status)) {
            throw bad("Unsupported support request status");
        }
        jdbc.update("""
                UPDATE polar_sys.platform_support_requests
                   SET priority = ?, status = ?, updated_by = ?,
                       updated_at = CURRENT_TIMESTAMP, row_version = row_version + 1
                 WHERE request_id = ?
                """, priority, status, actorId, id);
        if (update.note() != null && !update.note().isBlank()) {
            jdbc.update("""
                    INSERT INTO polar_sys.platform_support_request_notes
                        (request_id, note, internal, created_by)
                    VALUES (?, ?, FALSE, ?)
                    """, id, update.note().trim(), actorId);
        }
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("requestId", id.toString());
        meta.put("status", status);
        meta.put("priority", priority);
        auditService.recordPlatformEvent(actorId, "SUPPORT_REQUEST_UPDATED",
                "SUPPORT_REQUEST", id, meta);
        return findSupportRequest(id, true);
    }

    public SupportRequestResponse addNote(UUID id, String note, boolean internal, UUID actorId) {
        return platform(() -> addNoteInternal(id, note, internal, actorId));
    }

    private SupportRequestResponse addNoteInternal(UUID id, String note, boolean internal, UUID actorId) {
        if (note == null || note.isBlank()) {
            throw bad("Note is required");
        }
        Integer exists = jdbc.queryForObject(
                "SELECT count(*) FROM polar_sys.platform_support_requests WHERE request_id = ? AND is_deleted = FALSE",
                Integer.class, id);
        if (exists == null || exists == 0) {
            throw notFound("Support request was not found");
        }
        jdbc.update("""
                INSERT INTO polar_sys.platform_support_request_notes
                    (request_id, note, internal, created_by)
                VALUES (?, ?, ?, ?)
                """, id, note.trim(), internal, actorId);
        return findSupportRequest(id, true);
    }

    private SupportRequestResponse findSupportRequest(UUID id, boolean withNotes) {
        List<SupportRequestResponse> rows = jdbc.query(
                "SELECT * FROM polar_sys.platform_support_requests WHERE request_id = ? AND is_deleted = FALSE",
                (rs, i) -> mapRequest(rs, withNotes), id);
        if (rows.isEmpty()) {
            throw notFound("Support request was not found");
        }
        return rows.get(0);
    }

    private SupportRequestResponse mapRequest(java.sql.ResultSet rs, boolean withNotes) throws java.sql.SQLException {
        UUID id = rs.getObject("request_id", UUID.class);
        List<SupportRequestNote> notes = withNotes ? jdbc.query("""
                SELECT * FROM polar_sys.platform_support_request_notes
                 WHERE request_id = ? ORDER BY created_at ASC
                """, (nrs, i) -> new SupportRequestNote(
                nrs.getObject("note_id", UUID.class), nrs.getString("note"),
                nrs.getBoolean("internal"), nrs.getObject("created_by", UUID.class),
                instant(nrs.getTimestamp("created_at"))), id) : List.of();
        return new SupportRequestResponse(
                id, rs.getString("reference_number"), rs.getObject("tenant_id", UUID.class),
                rs.getString("subject"), rs.getString("description"),
                rs.getString("priority"), rs.getString("status"),
                rs.getObject("created_by", UUID.class),
                instant(rs.getTimestamp("created_at")), instant(rs.getTimestamp("updated_at")),
                notes, PERSONAL_DATA_WARNING);
    }

    private AnnouncementResponse mapAnnouncement(java.sql.ResultSet rs, boolean withDeliveries)
            throws java.sql.SQLException {
        UUID id = rs.getObject("announcement_id", UUID.class);
        List<AnnouncementDelivery> deliveries = withDeliveries ? jdbc.query("""
                SELECT * FROM polar_sys.platform_announcement_deliveries
                 WHERE announcement_id = ? ORDER BY delivered_at ASC
                """, (drs, i) -> new AnnouncementDelivery(
                drs.getObject("delivery_id", UUID.class), drs.getObject("tenant_id", UUID.class),
                drs.getString("status"), drs.getString("error_message"),
                instant(drs.getTimestamp("delivered_at"))), id) : List.of();
        return mapAnnouncement(rs, false, deliveries);
    }

    private AnnouncementResponse mapAnnouncement(java.sql.ResultSet rs, boolean ignored,
            List<AnnouncementDelivery> deliveries) throws java.sql.SQLException {
        return new AnnouncementResponse(
                rs.getObject("announcement_id", UUID.class), rs.getString("title"),
                rs.getString("body"), rs.getString("target_plan_code"),
                rs.getObject("target_status") == null ? null
                        : ((Number) rs.getObject("target_status")).shortValue(),
                instant(rs.getTimestamp("scheduled_at")), rs.getString("status"),
                instant(rs.getTimestamp("sent_at")), instant(rs.getTimestamp("created_at")),
                deliveries, PERSONAL_DATA_WARNING);
    }

    private static Instant instant(Timestamp value) {
        return value == null ? null : value.toInstant();
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim().toUpperCase(Locale.ROOT);
    }

    private BusinessException notFound(String message) {
        return new BusinessException(HttpStatus.NOT_FOUND, "NOT_FOUND", message);
    }

    private BusinessException bad(String message) {
        return new BusinessException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", message);
    }
}
