package com.polar.hrms.notif.service;

import com.polar.hrms.auth.service.EmailService;
import com.polar.hrms.platform.service.NotificationTemplateResolver;
import jakarta.persistence.EntityManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Emits workflow notifications from inside the caller's tenant transaction.
 *
 * <p>Every event produces one in-app inbox row per eligible recipient and one
 * outbox email row per recipient that has an EMAIL template. Idempotency is
 * enforced by the dedupe indexes on both tables: emitting the same event twice
 * (retry, double click, concurrent path) inserts nothing the second time and
 * does not re-send the email.</p>
 *
 * <p>Recipient resolution never leaves the tenant: employee-to-user links come
 * from the employee row, managers from the reporting chain, and HR/tenant admin
 * recipients from the tenant role assignments. Inactive and soft-deleted users
 * are skipped. Platform administrators are never recipients of tenant events.</p>
 */
@Component
public class WorkflowNotifier {

    private static final Logger log = LoggerFactory.getLogger(WorkflowNotifier.class);
    private static final String HR_ROLE_FILTER = "('HR_ADMIN', 'TENANT_ADMIN')";

    private final EntityManager entityManager;
    private final NotificationTemplateResolver templateResolver;
    private final EmailService emailService;
    private final NotificationPreferencesService preferencesService;

    public WorkflowNotifier(
            EntityManager entityManager,
            NotificationTemplateResolver templateResolver,
            EmailService emailService,
            NotificationPreferencesService preferencesService) {
        this.entityManager = entityManager;
        this.templateResolver = templateResolver;
        this.emailService = emailService;
        this.preferencesService = preferencesService;
    }

    /** Notify a single employee (by employee id) if the employee has a login. */
    public void notifyEmployee(
            UUID tenantId,
            UUID employeeId,
            String templateCode,
            String entityType,
            UUID entityId,
            String actionUrl,
            Map<String, String> placeholders) {
        notifyUsersInTenant(tenantId, employeeUserIds(tenantId, employeeId),
                templateCode, entityType, entityId, actionUrl, placeholders);
    }

    /** Notify the employee, the reporting manager, and HR/tenant administrators. */
    public void notifyEmployeeManagerHr(
            UUID tenantId,
            UUID employeeId,
            String templateCode,
            String entityType,
            UUID entityId,
            String actionUrl,
            Map<String, String> placeholders) {
        Set<UUID> recipients = new LinkedHashSet<>(employeeUserIds(tenantId, employeeId));
        recipients.addAll(managerUserIds(tenantId, employeeId));
        recipients.addAll(hrUserIds(tenantId));
        notifyUsersInTenant(tenantId, recipients, templateCode, entityType, entityId,
                actionUrl, placeholders);
    }

    /**
     * Notify the reviewers of a stage: reporting manager, active team leads of
     * the employee's teams, and HR/tenant administrators (WF-LEAVE-003).
     */
    public void notifyReviewers(
            UUID tenantId,
            UUID employeeId,
            String templateCode,
            String entityType,
            UUID entityId,
            String actionUrl,
            Map<String, String> placeholders) {
        Set<UUID> recipients = new LinkedHashSet<>(managerUserIds(tenantId, employeeId));
        recipients.addAll(teamLeadUserIds(tenantId, employeeId));
        recipients.addAll(hrUserIds(tenantId));
        notifyUsersInTenant(tenantId, recipients, templateCode, entityType, entityId,
                actionUrl, placeholders);
    }

    /** Notify the reporting manager and HR/tenant administrators (reviewers). */
    public void notifyManagersAndHr(
            UUID tenantId,
            UUID employeeId,
            String templateCode,
            String entityType,
            UUID entityId,
            String actionUrl,
            Map<String, String> placeholders) {
        Set<UUID> recipients = new LinkedHashSet<>(managerUserIds(tenantId, employeeId));
        recipients.addAll(hrUserIds(tenantId));
        notifyUsersInTenant(tenantId, recipients, templateCode, entityType, entityId,
                actionUrl, placeholders);
    }

    /** Notify HR/tenant administrators only. */
    public void notifyHrAndAdmins(
            UUID tenantId,
            String templateCode,
            String entityType,
            UUID entityId,
            String actionUrl,
            Map<String, String> placeholders) {
        notifyUsersInTenant(tenantId, hrUserIds(tenantId), templateCode, entityType, entityId,
                actionUrl, placeholders);
    }

    /** Notify tenant administrators only. */
    public void notifyTenantAdmins(
            UUID tenantId,
            String templateCode,
            String entityType,
            UUID entityId,
            String actionUrl,
            Map<String, String> placeholders) {
        notifyUsersInTenant(tenantId, tenantAdminUserIds(tenantId), templateCode, entityType,
                entityId, actionUrl, placeholders);
    }

    /**
     * Core emitter. Callers inside a tenant transaction (TenantContext open or
     * the tenant set transaction-locally) may pass recipients directly.
     */
    public void notifyUsersInTenant(
            UUID tenantId,
            Collection<UUID> userIds,
            String templateCode,
            String entityType,
            UUID entityId,
            String actionUrl,
            Map<String, String> placeholders) {
        if (tenantId == null || userIds == null || userIds.isEmpty()) {
            return;
        }
        for (UUID userId : new LinkedHashSet<>(userIds)) {
            UserContact user = loadUser(tenantId, userId);
            if (user == null) {
                continue;
            }
            Map<String, String> values = new LinkedHashMap<>();
            if (placeholders != null) {
                values.putAll(placeholders);
            }
            values.putIfAbsent("recipientName", user.displayName());
            values.putIfAbsent("employeeName", user.displayName());

            if (preferencesService.isEnabled(tenantId, userId, templateCode, "IN_APP")) {
                templateResolver.resolve(tenantId, templateCode, "IN_APP", "en", values)
                        .ifPresent(rendered -> insertInbox(
                                tenantId, userId, templateCode, rendered.subject(), rendered.body(),
                                entityType, entityId, actionUrl));
            }

            if (preferencesService.isEnabled(tenantId, userId, templateCode, "EMAIL")) {
                templateResolver.resolve(tenantId, templateCode, "EMAIL", "en", values)
                        .ifPresent(rendered -> insertAndSendEmail(
                                tenantId, userId, user.email(), templateCode, rendered.subject(),
                                rendered.body(), entityType, entityId));
            }
        }
    }

    public Set<UUID> employeeUserIds(UUID tenantId, UUID employeeId) {
        if (employeeId == null) {
            return Set.of();
        }
        // Prefer the explicit employee-to-user link. When it is missing (legacy
        // rows, imported employees), fall back to an active tenant user with
        // the same official email so the employee still receives the event.
        List<?> rows = entityManager.createNativeQuery("""
                SELECT DISTINCT COALESCE(e.tenant_user_id, u.tenant_user_id)
                  FROM polar_emp.emp_employees e
                  LEFT JOIN polar_tenant.tenant_users u
                    ON u.tenant_id = e.tenant_id
                   AND lower(u.email) = lower(e.official_email)
                   AND u.is_active = TRUE AND u.is_deleted = FALSE
                 WHERE e.tenant_id = ?1 AND e.employee_id = ?2
                   AND e.is_deleted = FALSE
                   AND COALESCE(e.tenant_user_id, u.tenant_user_id) IS NOT NULL
                """)
                .setParameter(1, tenantId)
                .setParameter(2, employeeId)
                .getResultList();
        return toUuidSet(rows);
    }

    public Set<UUID> managerUserIds(UUID tenantId, UUID employeeId) {
        if (employeeId == null) {
            return Set.of();
        }
        List<?> rows = entityManager.createNativeQuery("""
                SELECT DISTINCT COALESCE(m.tenant_user_id, u.tenant_user_id)
                  FROM polar_emp.emp_employees e
                  JOIN polar_emp.emp_employees m
                    ON m.employee_id = e.reporting_manager_id
                   AND m.tenant_id = e.tenant_id
                  LEFT JOIN polar_tenant.tenant_users u
                    ON u.tenant_id = m.tenant_id
                   AND lower(u.email) = lower(m.official_email)
                   AND u.is_active = TRUE AND u.is_deleted = FALSE
                 WHERE e.tenant_id = ?1 AND e.employee_id = ?2
                   AND e.is_deleted = FALSE AND m.is_deleted = FALSE
                   AND COALESCE(m.tenant_user_id, u.tenant_user_id) IS NOT NULL
                """)
                .setParameter(1, tenantId)
                .setParameter(2, employeeId)
                .getResultList();
        return toUuidSet(rows);
    }

    /** User ids of the active team leads of the teams the employee belongs to. */
    public Set<UUID> teamLeadUserIds(UUID tenantId, UUID employeeId) {
        if (employeeId == null) {
            return Set.of();
        }
        List<?> rows = entityManager.createNativeQuery("""
                SELECT DISTINCT COALESCE(lead.tenant_user_id, u.tenant_user_id)
                  FROM polar_org.org_teams t
                  JOIN polar_org.org_team_members m
                    ON m.team_id = t.team_id AND m.tenant_id = t.tenant_id
                   AND m.is_deleted = FALSE
                   AND m.effective_from <= CURRENT_DATE
                   AND (m.effective_to IS NULL OR m.effective_to >= CURRENT_DATE)
                  JOIN polar_emp.emp_employees lead
                    ON lead.tenant_id = t.tenant_id
                   AND lead.is_deleted = FALSE
                   AND lead.employee_id <> m.employee_id
                   AND (lead.employee_id = t.lead_employee_id
                        OR EXISTS (
                            SELECT 1 FROM polar_org.org_team_members l
                             WHERE l.team_id = t.team_id AND l.tenant_id = t.tenant_id
                               AND l.employee_id = lead.employee_id
                               AND l.role = 'LEAD' AND l.is_deleted = FALSE
                               AND l.effective_from <= CURRENT_DATE
                               AND (l.effective_to IS NULL OR l.effective_to >= CURRENT_DATE)))
                  LEFT JOIN polar_tenant.tenant_users u
                    ON u.tenant_id = lead.tenant_id
                   AND lower(u.email) = lower(lead.official_email)
                   AND u.is_active = TRUE AND u.is_deleted = FALSE
                 WHERE t.tenant_id = ?1
                   AND t.is_deleted = FALSE AND t.is_active = TRUE
                   AND m.employee_id = ?2
                   AND COALESCE(lead.tenant_user_id, u.tenant_user_id) IS NOT NULL
                """)
                .setParameter(1, tenantId)
                .setParameter(2, employeeId)
                .getResultList();
        return toUuidSet(rows);
    }

    public Set<UUID> hrUserIds(UUID tenantId) {
        return roleUserIds(tenantId, HR_ROLE_FILTER);
    }

    public Set<UUID> tenantAdminUserIds(UUID tenantId) {
        return roleUserIds(tenantId, "('TENANT_ADMIN')");
    }

    private Set<UUID> roleUserIds(UUID tenantId, String roleCodeFilter) {
        List<?> rows = entityManager.createNativeQuery("""
                SELECT DISTINCT u.tenant_user_id
                  FROM polar_tenant.tenant_users u
                  JOIN polar_iam.iam_user_role_assignments a
                    ON a.tenant_user_id = u.tenant_user_id
                   AND a.tenant_id = u.tenant_id
                   AND a.is_deleted = FALSE
                  JOIN polar_iam.iam_roles r
                    ON r.role_id = a.role_id
                   AND r.is_deleted = FALSE
                 WHERE u.tenant_id = ?1
                   AND u.is_active = TRUE
                   AND u.is_deleted = FALSE
                   AND r.code IN """ + roleCodeFilter)
                .setParameter(1, tenantId)
                .getResultList();
        return toUuidSet(rows);
    }

    private UserContact loadUser(UUID tenantId, UUID userId) {
        List<?> rows = entityManager.createNativeQuery("""
                SELECT email, display_name
                  FROM polar_tenant.tenant_users
                 WHERE tenant_id = ?1 AND tenant_user_id = ?2
                   AND is_active = TRUE AND is_deleted = FALSE
                """)
                .setParameter(1, tenantId)
                .setParameter(2, userId)
                .getResultList();
        if (rows.isEmpty()) {
            return null;
        }
        Object[] row = (Object[]) rows.get(0);
        return new UserContact((String) row[0], (String) row[1]);
    }

    private void insertInbox(
            UUID tenantId,
            UUID userId,
            String templateCode,
            String title,
            String body,
            String entityType,
            UUID entityId,
            String actionUrl) {
        entityManager.createNativeQuery("""
                INSERT INTO polar_notif.notif_notifications
                    (tenant_id, user_id, template_code, title, body, entity_type, entity_id, action_url)
                VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8)
                ON CONFLICT (tenant_id, user_id, template_code, entity_type, entity_id) DO NOTHING
                """)
                .setParameter(1, tenantId)
                .setParameter(2, userId)
                .setParameter(3, templateCode)
                .setParameter(4, title == null || title.isBlank() ? templateCode : title)
                .setParameter(5, body == null ? "" : body)
                .setParameter(6, entityType)
                .setParameter(7, entityId)
                .setParameter(8, actionUrl)
                .executeUpdate();
    }

    private void insertAndSendEmail(
            UUID tenantId,
            UUID userId,
            String email,
            String templateCode,
            String subject,
            String body,
            String entityType,
            UUID entityId) {
        if (email == null || email.isBlank()) {
            return;
        }
        int inserted = entityManager.createNativeQuery("""
                INSERT INTO polar_notif.notif_outbox
                    (tenant_id, user_id, template_code, entity_type, entity_id, subject, body)
                VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7)
                ON CONFLICT (tenant_id, user_id, template_code, entity_type, entity_id) DO NOTHING
                """)
                .setParameter(1, tenantId)
                .setParameter(2, userId)
                .setParameter(3, templateCode)
                .setParameter(4, entityType)
                .setParameter(5, entityId)
                .setParameter(6, subject == null ? templateCode : subject)
                .setParameter(7, body == null ? "" : body)
                .executeUpdate();
        if (inserted == 0) {
            return;
        }
        String status = "SENT";
        String error = null;
        Instant now = Instant.now();
        try {
            emailService.sendWorkflowEmail(tenantId, email, templateCode, subject, body);
        } catch (RuntimeException ex) {
            status = "FAILED";
            error = ex.getClass().getSimpleName();
            log.warn("Workflow email delivery failed: tenant={} template={}",
                    tenantId, templateCode);
        }
        entityManager.createNativeQuery("""
                UPDATE polar_notif.notif_outbox
                   SET status = ?1, attempts = attempts + 1,
                       last_error = ?2, updated_at = ?3,
                       sent_at = CASE WHEN ?1 = 'SENT' THEN ?3 ELSE sent_at END
                 WHERE tenant_id = ?4 AND user_id = ?5 AND template_code = ?6
                   AND entity_type = ?7 AND entity_id = ?8
                """)
                .setParameter(1, status)
                .setParameter(2, error)
                .setParameter(3, now)
                .setParameter(4, tenantId)
                .setParameter(5, userId)
                .setParameter(6, templateCode)
                .setParameter(7, entityType)
                .setParameter(8, entityId)
                .executeUpdate();
    }

    private Set<UUID> toUuidSet(List<?> rows) {
        Set<UUID> result = new LinkedHashSet<>();
        for (Object row : rows) {
            if (row != null) {
                result.add(row instanceof UUID uuid ? uuid : UUID.fromString(row.toString()));
            }
        }
        return result;
    }

    private record UserContact(String email, String displayName) {
    }
}
