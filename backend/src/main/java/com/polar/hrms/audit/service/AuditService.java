package com.polar.hrms.audit.service;

import com.polar.hrms.audit.dto.AuditEventResponse;
import com.polar.hrms.audit.entity.AuditEvent;
import com.polar.hrms.audit.repository.AuditEventRepository;
import com.polar.hrms.common.dto.PageResponse;
import com.polar.hrms.security.AuthenticatedUser;
import com.polar.hrms.tenant.PlatformAdminTransactionCallback;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import com.polar.hrms.platform.repository.PlatformUserRepository;
import com.polar.hrms.tenant.repository.TenantUserRepository;
import org.springframework.data.domain.PageImpl;
import org.springframework.jdbc.core.JdbcTemplate;
import jakarta.persistence.criteria.Predicate;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.MDC;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Records append-only audit events (D-54).
 *
 * <p>Every call made from a state-changing service runs in that service's
 * transaction. The insert therefore commits with the business write and rolls
 * back with it; a failed audit insert fails the business operation.</p>
 *
 * <p>Safe metadata is filtered: credential, token, contact and address-like
 * keys never reach the database. Callers should still pass the smallest useful
 * snapshot.</p>
 */
@Service
public class AuditService {

    private static final int MAX_METADATA_VALUE_LENGTH = 500;
    private static final String PLATFORM_AUDIT_SELECT = "SELECT audit_id, tenant_id, actor_user_id, actor_type, action, entity_type, entity_id, request_id, ip_address, user_agent, safe_metadata::text AS safe_metadata, occurred_at FROM polar_audit.audit_events ";
    private static final Set<String> FORBIDDEN_METADATA_KEYS = Set.of(
            "password",
            "passwordhash",
            "password_hash",
            "token",
            "accesstoken",
            "refreshtoken",
            "authorization",
            "cookie",
            "secret",
            "email",
            "personalemail",
            "officialemail",
            "contactnumber",
            "phone",
            "phonenumber",
            "address",
            "addressline1",
            "addressline2",
            "dateofbirth",
            "salary",
            "aadhaar",
            "pan",
            "tokenhash",
            "rawtoken"
    );

    private final AuditEventRepository repository;
    private final TenantAwareTransactionCallback transactionCallback;
    private final PlatformAdminTransactionCallback platformAdminCallback;
    private final TenantUserRepository tenantUserRepository;
    private final PlatformUserRepository platformUserRepository;
    private final JdbcTemplate jdbcTemplate;

    public AuditService(
            AuditEventRepository repository,
            TenantAwareTransactionCallback transactionCallback,
            PlatformAdminTransactionCallback platformAdminCallback,
            TenantUserRepository tenantUserRepository,
            PlatformUserRepository platformUserRepository,
            JdbcTemplate jdbcTemplate) {
        this.repository = repository;
        this.transactionCallback = transactionCallback;
        this.platformAdminCallback = platformAdminCallback;
        this.tenantUserRepository = tenantUserRepository;
        this.platformUserRepository = platformUserRepository;
        this.jdbcTemplate = jdbcTemplate;
    }

    /**
     * Records an event for the current authenticated actor. Tenant users write
     * tenant events; platform administrators write platform events.
     */
    public void record(
            String action,
            String entityType,
            UUID entityId,
            Map<String, Object> metadata) {
        AuthenticatedUser principal = currentPrincipal();
        if (principal == null) {
            throw new IllegalStateException(
                    "AuditService.record requires an authenticated actor; use recordSystem or recordPlatformTenantEvent");
        }
        if (principal.tenantId() != null) {
            save(principal.tenantId(), principal.userId(), AuditEvent.ACTOR_USER,
                    action, entityType, entityId, metadata);
        } else {
            // Platform events live behind the platform-admin RLS policy (V27),
            // so the write must opt in transaction-locally.
            platformAdminCallback.execute(() -> {
                save(null, principal.userId(), AuditEvent.ACTOR_PLATFORM_ADMIN,
                        action, entityType, entityId, metadata);
                return null;
            });
        }
    }

    /**
     * Records a scheduled/system event in the same transaction as the batch
     * work. The actor is never a human user.
     */
    public void recordSystem(
            UUID tenantId,
            String action,
            String entityType,
            UUID entityId,
            Map<String, Object> metadata) {
        save(tenantId, null, AuditEvent.ACTOR_SYSTEM,
                action, entityType, entityId, metadata);
    }

    /**
     * Records a platform administrator action against a specific tenant, for
     * example suspending or activating that tenant. The row is a tenant event
     * because it belongs to the tenant's history, while the actor type records
     * that a platform administrator performed it.
     */
    public void recordPlatformTenantEvent(
            UUID tenantId,
            UUID platformAdminUserId,
            String action,
            String entityType,
            UUID entityId,
            Map<String, Object> metadata) {
        save(tenantId, platformAdminUserId, AuditEvent.ACTOR_PLATFORM_ADMIN,
                action, entityType, entityId, metadata);
    }

    /**
     * Records an authentication event from a pre-authentication flow where no
     * SecurityContext principal exists yet (WF-AUTH-001). A tenant id writes a
     * tenant row (the caller must be inside a tenant transaction); a null
     * tenant id writes a platform-scoped row. The identifier is passed as a
     * keyed hash, never as a readable address.
     */
    public void recordAuthEvent(
            UUID tenantId,
            UUID actorUserId,
            String action,
            String entityType,
            UUID entityId,
            Map<String, Object> metadata) {
        if (tenantId == null) {
            platformAdminCallback.execute(() -> {
                String actorType = actorUserId == null
                        ? AuditEvent.ACTOR_SYSTEM
                        : AuditEvent.ACTOR_PLATFORM_ADMIN;
                save(null, actorUserId, actorType, action, entityType, entityId, metadata);
                return null;
            });
            return;
        }
        String actorType = actorUserId == null
                ? AuditEvent.ACTOR_SYSTEM
                : AuditEvent.ACTOR_USER;
        save(tenantId, actorUserId, actorType, action, entityType, entityId, metadata);
    }

    /**
     * Records a platform-scoped event (tenant_id IS NULL) for a platform
     * administrator action such as suspending or activating a tenant. WF-TENANT-002:
     * platform operators need these rows in the platform audit view.
     */
    public void recordPlatformEvent(
            UUID platformAdminUserId,
            String action,
            String entityType,
            UUID entityId,
            Map<String, Object> metadata) {
        // WF-TENANT-002 / VERIFY-B1-01: the platform policy (V27) requires the
        // transaction-local platform flag before a tenant_id IS NULL row can be
        // inserted, including when called from inside a tenant transaction
        // (for example tenant suspend/activate). The flag clears at commit.
        platformAdminCallback.execute(() -> {
            save(null, platformAdminUserId, AuditEvent.ACTOR_PLATFORM_ADMIN,
                    action, entityType, entityId, metadata);
            return null;
        });
    }

    /**
     * Records a platform-scoped event caused by a scheduled system job rather
     * than a human platform administrator. The row is visible in the platform
     * audit view with the System actor label.
     */
    public void recordPlatformSystemEvent(
            String action,
            String entityType,
            UUID entityId,
            Map<String, Object> metadata) {
        platformAdminCallback.execute(() -> {
            save(null, null, AuditEvent.ACTOR_SYSTEM, action, entityType, entityId, metadata);
            return null;
        });
    }

    /** Tenant viewer: explicit tenant filter is part of the query, not only RLS. */
    public PageResponse<AuditEventResponse> tenantEvents(
            UUID tenantId,
            String action,
            String entityType,
            UUID entityId,
            Instant from,
            Instant to,
            Pageable pageable) {
        Specification<AuditEvent> specification = (root, query, builder) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(builder.equal(root.get("tenantId"), tenantId));
            if (hasText(action)) {
                predicates.add(builder.equal(root.get("action"), action.trim().toUpperCase(Locale.ROOT)));
            }
            if (hasText(entityType)) {
                predicates.add(builder.equal(
                        root.get("entityType"), entityType.trim().toUpperCase(Locale.ROOT)));
            }
            if (entityId != null) {
                predicates.add(builder.equal(root.get("entityId"), entityId));
            }
            if (from != null) {
                predicates.add(builder.greaterThanOrEqualTo(root.get("occurredAt"), from));
            }
            if (to != null) {
                predicates.add(builder.lessThanOrEqualTo(root.get("occurredAt"), to));
            }
            return builder.and(predicates.toArray(Predicate[]::new));
        };
        // RLS requires app.tenant_id on the reading connection. Reads from the
        // controller arrive outside a tenant transaction, so establish one for
        // the duration of the query; writes already inherit the business
        // transaction.
        return transactionCallback.executeInTenant(tenantId, () -> {
            Page<AuditEvent> page = repository.findAll(specification, pageable);
            return PageResponse.of(page, page.getContent().stream()
                    .map(this::toResponse)
                    .toList());
        });
    }

    /** Platform viewer: only tenant_id IS NULL rows, with full filters and metadata search. */
    public PageResponse<AuditEventResponse> platformEvents(
            Instant from, Instant to, Pageable pageable) {
        return platformEvents(from, to, null, null, null, null, null, null, pageable);
    }

    public PageResponse<AuditEventResponse> platformEvents(
            Instant from, Instant to, String action, String entityType,
            UUID entityId, UUID actorUserId, UUID tenantRef, String q,
            Pageable pageable) {
        StringBuilder where = new StringBuilder(" WHERE tenant_id IS NULL");
        List<Object> args = new ArrayList<>();
        if (from != null) {
            where.append(" AND occurred_at >= ?");
            args.add(java.sql.Timestamp.from(from));
        }
        if (to != null) {
            where.append(" AND occurred_at <= ?");
            args.add(java.sql.Timestamp.from(to));
        }
        if (hasText(action)) {
            where.append(" AND action = ?");
            args.add(action.trim().toUpperCase(Locale.ROOT));
        }
        if (hasText(entityType)) {
            where.append(" AND entity_type = ?");
            args.add(entityType.trim().toUpperCase(Locale.ROOT));
        }
        if (entityId != null) {
            where.append(" AND entity_id = ?");
            args.add(entityId);
        }
        if (actorUserId != null) {
            where.append(" AND actor_user_id = ?");
            args.add(actorUserId);
        }
        if (tenantRef != null) {
            where.append(" AND (entity_id = ? OR safe_metadata->>'tenantId' = ?)");
            args.add(tenantRef);
            args.add(tenantRef.toString());
        }
        if (hasText(q)) {
            String pattern = "%" + q.trim().toLowerCase(Locale.ROOT) + "%";
            where.append(" AND (lower(action) LIKE ? OR lower(COALESCE(entity_type,'')) LIKE ? OR lower(COALESCE(actor_type,'')) LIKE ? OR lower(COALESCE(safe_metadata::text,'')) LIKE ?)");
            args.add(pattern);
            args.add(pattern);
            args.add(pattern);
            args.add(pattern);
        }
        String countSql = "SELECT count(*) FROM polar_audit.audit_events" + where;
        String sql = PLATFORM_AUDIT_SELECT + where + " ORDER BY occurred_at DESC LIMIT ? OFFSET ?";
        List<Object> pageArgs = new ArrayList<>(args);
        pageArgs.add(pageable.getPageSize());
        pageArgs.add(pageable.getOffset());
        return platformAdminCallback.execute(() -> {
            Long total = jdbcTemplate.queryForObject(countSql, Long.class, args.toArray());
            List<AuditEventResponse> rows = jdbcTemplate.query(sql, (rs, i) -> {
                UUID actorId = rs.getObject("actor_user_id", UUID.class);
                String actorType = rs.getString("actor_type");
                return new AuditEventResponse(
                        rs.getObject("audit_id", UUID.class),
                        rs.getObject("tenant_id", UUID.class),
                        actorId,
                        actorType,
                        platformActorName(actorId, actorType),
                        rs.getString("action"),
                        rs.getString("entity_type"),
                        rs.getObject("entity_id", UUID.class),
                        rs.getString("request_id"),
                        rs.getString("ip_address"),
                        rs.getString("user_agent"),
                        parseMetadata(rs.getString("safe_metadata")),
                        rs.getTimestamp("occurred_at").toInstant());
            }, pageArgs.toArray());
            long safeTotal = total == null ? 0 : total;
            return PageResponse.of(new PageImpl<>(rows, pageable, safeTotal), rows);
        });
    }

    private String platformActorName(UUID actorId, String actorType) {
        if (AuditEvent.ACTOR_SYSTEM.equals(actorType)) {
            return "System";
        }
        if (actorId != null) {
            return platformUserRepository.findById(actorId)
                    .map(user -> user.getDisplayName() != null && !user.getDisplayName().isBlank()
                            ? user.getDisplayName() : user.getEmail())
                    .orElse(AuditEvent.ACTOR_PLATFORM_ADMIN.equals(actorType)
                            ? "Platform Administrator" : null);
        }
        return AuditEvent.ACTOR_PLATFORM_ADMIN.equals(actorType)
                ? "Platform Administrator" : null;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> parseMetadata(String json) {
        if (json == null || json.isBlank() || "null".equals(json)) {
            return Map.of();
        }
        try {
            return new tools.jackson.databind.json.JsonMapper().readValue(json, Map.class);
        } catch (Exception exception) {
            return Map.of();
        }
    }

    private void save(
            UUID tenantId,
            UUID actorUserId,
            String actorType,
            String action,
            String entityType,
            UUID entityId,
            Map<String, Object> metadata) {
        RequestInfo request = requestInfo();
        repository.save(new AuditEvent(
                tenantId,
                actorUserId,
                actorType,
                action,
                entityType,
                entityId,
                request.requestId(),
                request.ipAddress(),
                request.userAgent(),
                sanitizeMetadata(metadata)));
    }

    private AuditEventResponse toResponse(AuditEvent event) {
        return new AuditEventResponse(
                event.getAuditId(),
                event.getTenantId(),
                event.getActorUserId(),
                event.getActorType(),
                actorName(event),
                event.getAction(),
                event.getEntityType(),
                event.getEntityId(),
                event.getRequestId(),
                event.getIpAddress(),
                event.getUserAgent(),
                event.getSafeMetadata(),
                event.getOccurredAt());
    }

    private String actorName(AuditEvent event) {
        if (AuditEvent.ACTOR_SYSTEM.equals(event.getActorType())) {
            return "System";
        }
        if (AuditEvent.ACTOR_PLATFORM_ADMIN.equals(event.getActorType())) {
            return "Platform Administrator";
        }
        if (event.getActorUserId() == null) {
            return null;
        }
        return tenantUserRepository.findById(event.getActorUserId())
                .map(user -> user.getDisplayName())
                .orElse(null);
    }

    /**
     * Removes credential, token, contact and address fields and truncates long
     * values. Nested maps are filtered recursively. A null input becomes an
     * empty map so the column is consistently JSONB.
     */
    public static Map<String, Object> sanitizeMetadata(Map<String, Object> metadata) {
        Map<String, Object> sanitized = new LinkedHashMap<>();
        if (metadata == null) {
            return sanitized;
        }
        metadata.forEach((key, value) -> {
            if (key == null || isForbiddenKey(key)) {
                return;
            }
            Object safeValue = safeValue(value);
            if (safeValue != null) {
                sanitized.put(key, safeValue);
            }
        });
        return sanitized;
    }

    private static boolean isForbiddenKey(String key) {
        String normalized = key.trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_]", "");
        if (FORBIDDEN_METADATA_KEYS.contains(normalized)) {
            return true;
        }
        return normalized.contains("password")
                || normalized.contains("token")
                || normalized.contains("secret")
                || normalized.contains("email")
                || normalized.contains("phone")
                || normalized.contains("address");
    }

    private static Object safeValue(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Map<?, ?> nested) {
            Map<String, Object> filteredNested = new LinkedHashMap<>();
            nested.forEach((key, nestedValue) -> {
                if (key != null && !isForbiddenKey(key.toString())) {
                    Object safeNested = safeValue(nestedValue);
                    if (safeNested != null) {
                        filteredNested.put(key.toString(), safeNested);
                    }
                }
            });
            return filteredNested;
        }
        if (value instanceof Iterable<?> iterable) {
            List<Object> safeValues = new ArrayList<>();
            for (Object item : iterable) {
                Object safeItem = safeValue(item);
                if (safeItem != null) {
                    safeValues.add(safeItem);
                }
            }
            return safeValues;
        }
        String text = value.toString();
        return text.length() <= MAX_METADATA_VALUE_LENGTH
                ? text
                : text.substring(0, MAX_METADATA_VALUE_LENGTH);
    }

    private AuthenticatedUser currentPrincipal() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof AuthenticatedUser user) {
            return user;
        }
        return null;
    }

    private RequestInfo requestInfo() {
        String requestId = MDC.get("requestId");
        if (requestId == null || requestId.isBlank()) {
            requestId = MDC.get("request_id");
        }
        if (!(RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes)) {
            return new RequestInfo(requestId, null, null);
        }
        HttpServletRequest request = attributes.getRequest();
        if (requestId == null || requestId.isBlank()) {
            requestId = request.getHeader("X-Request-Id");
        }
        String forwarded = request.getHeader("X-Forwarded-For");
        String ip = forwarded == null || forwarded.isBlank()
                ? request.getRemoteAddr()
                : forwarded.split(",")[0].trim();
        String userAgent = request.getHeader("User-Agent");
        return new RequestInfo(limit(requestId, 100), limit(ip, 45), limit(userAgent, 500));
    }

    private static String limit(String value, int max) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private record RequestInfo(String requestId, String ipAddress, String userAgent) {
    }
}
