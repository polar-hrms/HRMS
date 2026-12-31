package com.polar.hrms.notif.service;

import com.polar.hrms.audit.service.AuditService;
import com.polar.hrms.common.audit.AuditActor;
import com.polar.hrms.exception.BusinessException;
import com.polar.hrms.notif.dto.NotificationPreferencesDtos.PreferenceItem;
import com.polar.hrms.notif.dto.NotificationPreferencesDtos.PreferencesResponse;
import com.polar.hrms.notif.dto.NotificationPreferencesDtos.UpdatePreferencesRequest;
import com.polar.hrms.security.AuthenticatedUser;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * GAP-M8-03: resolves delivery channels from user preferences first, then
 * tenant defaults, then the existing enabled-by-default behaviour.
 */
@Service
public class NotificationPreferencesService {

    public static final List<String> CATEGORIES = List.of(
            "LEAVE", "OVERTIME", "ATTENDANCE", "SHIFT", "EMPLOYEE", "ONBOARDING", "WORKFLOW");

    private final JdbcTemplate jdbcTemplate;
    private final TenantAwareTransactionCallback transactionCallback;
    private final AuditActor auditActor;
    private final AuditService auditService;

    public NotificationPreferencesService(
            JdbcTemplate jdbcTemplate,
            TenantAwareTransactionCallback transactionCallback,
            AuditActor auditActor,
            AuditService auditService) {
        this.jdbcTemplate = jdbcTemplate;
        this.transactionCallback = transactionCallback;
        this.auditActor = auditActor;
        this.auditService = auditService;
    }

    public PreferencesResponse getSelf(AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID userId = auditActor.requireActorId();
        return transactionCallback.executeInTenant(tenantId,
                () -> new PreferencesResponse(resolveItems(tenantId, userId)));
    }

    public PreferencesResponse updateSelf(
            UpdatePreferencesRequest request, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID userId = auditActor.requireActorId();
        return transactionCallback.executeInTenant(tenantId, () -> {
            replace(tenantId, userId, request.preferences());
            record(tenantId, userId, "SELF", request.preferences().size());
            return new PreferencesResponse(resolveItems(tenantId, userId));
        });
    }

    public PreferencesResponse getDefaults(AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        return transactionCallback.executeInTenant(tenantId,
                () -> new PreferencesResponse(resolveItems(tenantId, null)));
    }

    public PreferencesResponse updateDefaults(
            UpdatePreferencesRequest request, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        return transactionCallback.executeInTenant(tenantId, () -> {
            replace(tenantId, null, request.preferences());
            record(tenantId, actorId, "TENANT_DEFAULT", request.preferences().size());
            return new PreferencesResponse(resolveItems(tenantId, null));
        });
    }

    /** Resolve whether a user accepts a channel for the category of a template code. */
    public boolean isEnabled(
            UUID tenantId, UUID userId, String templateCode, String channel) {
        Map<String, Boolean> values = loadEffective(tenantId, userId);
        String key = categoryForTemplate(templateCode) + ":" + channel;
        return values.getOrDefault(key, true);
    }

    public static String categoryForTemplate(String templateCode) {
        String code = templateCode == null ? "" : templateCode.toUpperCase(Locale.ROOT);
        if (code.startsWith("OVERTIME_")) {
            return "OVERTIME";
        }
        if (code.startsWith("MISSING_PUNCH_") || code.startsWith("ATTENDANCE_")) {
            return "ATTENDANCE";
        }
        if (code.startsWith("SHIFT_")) {
            return "SHIFT";
        }
        if (code.startsWith("ONBOARDING_")) {
            return "ONBOARDING";
        }
        if (code.startsWith("EMPLOYEE_") || code.startsWith("LETTER_")
                || code.startsWith("EMPLOYEE_CHANGE_REQUEST_")) {
            return "EMPLOYEE";
        }
        if (code.startsWith("LEAVE_")) {
            return "LEAVE";
        }
        return "WORKFLOW";
    }

    private List<PreferenceItem> resolveItems(UUID tenantId, UUID userId) {
        Map<String, Boolean> effective = loadEffective(tenantId, userId);
        List<PreferenceItem> items = new ArrayList<>();
        for (String category : CATEGORIES) {
            items.add(new PreferenceItem(
                    category,
                    effective.getOrDefault(category + ":IN_APP", true),
                    effective.getOrDefault(category + ":EMAIL", true)));
        }
        return items;
    }

    private Map<String, Boolean> loadEffective(UUID tenantId, UUID userId) {
        Map<String, Boolean> defaults = new HashMap<>();
        Map<String, Boolean> user = new HashMap<>();
        jdbcTemplate.query("""
                SELECT user_id, category, channel, enabled
                  FROM polar_notif.notif_preferences
                 WHERE tenant_id = ?
                   AND (user_id IS NULL OR user_id = ?)
                """, rs -> {
            String key = rs.getString("category") + ":" + rs.getString("channel");
            UUID rowUser = (UUID) rs.getObject("user_id");
            if (rowUser == null) {
                defaults.put(key, rs.getBoolean("enabled"));
            } else {
                user.put(key, rs.getBoolean("enabled"));
            }
        }, tenantId, userId);
        Map<String, Boolean> effective = new HashMap<>(defaults);
        effective.putAll(user);
        return effective;
    }

    private void replace(UUID tenantId, UUID userId, List<PreferenceItem> items) {
        Set<String> seen = new LinkedHashSet<>();
        for (PreferenceItem item : items) {
            String category = item.category().trim().toUpperCase(Locale.ROOT);
            if (!CATEGORIES.contains(category) || !seen.add(category)) {
                throw new BusinessException(
                        HttpStatus.BAD_REQUEST,
                        "VALIDATION_ERROR",
                        "Unknown or duplicate notification category: " + item.category());
            }
        }
        if (userId == null) {
            jdbcTemplate.update(
                    "DELETE FROM polar_notif.notif_preferences WHERE tenant_id = ? AND user_id IS NULL",
                    tenantId);
        } else {
            jdbcTemplate.update(
                    "DELETE FROM polar_notif.notif_preferences WHERE tenant_id = ? AND user_id = ?",
                    tenantId, userId);
        }
        UUID actorId = auditActor.requireActorId();
        Timestamp now = Timestamp.from(Instant.now());
        for (PreferenceItem item : items) {
            String category = item.category().trim().toUpperCase(Locale.ROOT);
            insert(tenantId, userId, category, "IN_APP", Boolean.TRUE.equals(item.inApp()),
                    actorId, now);
            insert(tenantId, userId, category, "EMAIL", Boolean.TRUE.equals(item.email()),
                    actorId, now);
        }
    }

    private void insert(
            UUID tenantId, UUID userId, String category, String channel, boolean enabled,
            UUID actorId, Timestamp now) {
        jdbcTemplate.update("""
                INSERT INTO polar_notif.notif_preferences
                    (tenant_id, user_id, category, channel, enabled,
                     created_by, created_at, updated_by, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, tenantId, userId, category, channel, enabled, actorId, now, actorId, now);
    }

    private void record(UUID tenantId, UUID userId, String scope, int count) {
        auditService.record("NOTIFICATION_PREFERENCES_UPDATED", "NOTIFICATION_PREFERENCES",
                userId, Map.of("tenantId", tenantId.toString(), "scope", scope,
                        "categories", String.valueOf(count)));
    }
}
