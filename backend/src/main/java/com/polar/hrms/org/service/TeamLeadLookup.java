package com.polar.hrms.org.service;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * WF-ORG-002 / WF-LEAVE-003: one read-only lookup for "is this employee a team
 * lead of that employee" and "which employees are in the teams this employee
 * leads". Reuses the existing org_teams / org_team_members rows; it does not
 * define a second team model.
 *
 * <p>A team lead is either {@code org_teams.lead_employee_id} or an open team
 * membership with {@code role = 'LEAD'} on an active team. A membership is open
 * on the tenant-local day when {@code effective_from <= today} and
 * {@code effective_to} is null or on/after today.</p>
 */
@Component
public class TeamLeadLookup {

    @PersistenceContext
    private EntityManager entityManager;

    /** Employees that belong to an active team led by the given employee. */
    public Set<UUID> ledMemberIds(UUID tenantId, UUID leadEmployeeId) {
        if (tenantId == null || leadEmployeeId == null) {
            return Set.of();
        }
        LocalDate today = tenantToday(tenantId);
        List<?> rows = entityManager.createNativeQuery("""
                SELECT DISTINCT m.employee_id
                  FROM polar_org.org_teams t
                  JOIN polar_org.org_team_members m
                    ON m.team_id = t.team_id
                   AND m.tenant_id = t.tenant_id
                   AND m.is_deleted = FALSE
                   AND m.effective_from <= ?3
                   AND (m.effective_to IS NULL OR m.effective_to >= ?3)
                 WHERE t.tenant_id = ?1
                   AND t.is_deleted = FALSE
                   AND t.is_active = TRUE
                   AND m.employee_id <> ?2
                   AND (t.lead_employee_id = ?2
                        OR EXISTS (
                            SELECT 1
                              FROM polar_org.org_team_members l
                             WHERE l.team_id = t.team_id
                               AND l.tenant_id = t.tenant_id
                               AND l.employee_id = ?2
                               AND l.role = 'LEAD'
                               AND l.is_deleted = FALSE
                               AND l.effective_from <= ?3
                               AND (l.effective_to IS NULL OR l.effective_to >= ?3)))
                """)
                .setParameter(1, tenantId)
                .setParameter(2, leadEmployeeId)
                .setParameter(3, today)
                .getResultList();
        return toUuidSet(rows);
    }

    /** Active members of one team on the tenant-local day. */
    public Set<UUID> memberIds(UUID tenantId, UUID teamId) {
        if (tenantId == null || teamId == null) {
            return Set.of();
        }
        LocalDate today = tenantToday(tenantId);
        List<?> rows = entityManager.createNativeQuery("""
                SELECT DISTINCT m.employee_id
                  FROM polar_org.org_team_members m
                 WHERE m.tenant_id = ?1
                   AND m.team_id = ?2
                   AND m.is_deleted = FALSE
                   AND m.effective_from <= ?3
                   AND (m.effective_to IS NULL OR m.effective_to >= ?3)
                """)
                .setParameter(1, tenantId)
                .setParameter(2, teamId)
                .setParameter(3, today)
                .getResultList();
        return toUuidSet(rows);
    }

    /** True when the lead employee leads an active team that has the member. */
    public boolean isLeadOf(UUID tenantId, UUID leadEmployeeId, UUID memberEmployeeId) {
        if (tenantId == null || leadEmployeeId == null || memberEmployeeId == null
                || leadEmployeeId.equals(memberEmployeeId)) {
            return false;
        }
        return ledMemberIds(tenantId, leadEmployeeId).contains(memberEmployeeId);
    }

    /** Active team leads of the teams the given employee belongs to. */
    public Set<UUID> leadEmployeeIds(UUID tenantId, UUID memberEmployeeId) {
        if (tenantId == null || memberEmployeeId == null) {
            return Set.of();
        }
        LocalDate today = tenantToday(tenantId);
        List<?> rows = entityManager.createNativeQuery("""
                SELECT DISTINCT t.lead_employee_id
                  FROM polar_org.org_teams t
                  JOIN polar_org.org_team_members m
                    ON m.team_id = t.team_id
                   AND m.tenant_id = t.tenant_id
                   AND m.is_deleted = FALSE
                   AND m.effective_from <= ?3
                   AND (m.effective_to IS NULL OR m.effective_to >= ?3)
                 WHERE t.tenant_id = ?1
                   AND t.is_deleted = FALSE
                   AND t.is_active = TRUE
                   AND m.employee_id = ?2
                   AND t.lead_employee_id IS NOT NULL
                   AND t.lead_employee_id <> ?2
                UNION
                SELECT DISTINCT l.employee_id
                  FROM polar_org.org_teams t
                  JOIN polar_org.org_team_members m
                    ON m.team_id = t.team_id
                   AND m.tenant_id = t.tenant_id
                   AND m.is_deleted = FALSE
                   AND m.effective_from <= ?3
                   AND (m.effective_to IS NULL OR m.effective_to >= ?3)
                  JOIN polar_org.org_team_members l
                    ON l.team_id = t.team_id
                   AND l.tenant_id = t.tenant_id
                   AND l.role = 'LEAD'
                   AND l.is_deleted = FALSE
                   AND l.effective_from <= ?3
                   AND (l.effective_to IS NULL OR l.effective_to >= ?3)
                 WHERE t.tenant_id = ?1
                   AND t.is_deleted = FALSE
                   AND t.is_active = TRUE
                   AND m.employee_id = ?2
                   AND l.employee_id <> ?2
                """)
                .setParameter(1, tenantId)
                .setParameter(2, memberEmployeeId)
                .setParameter(3, today)
                .getResultList();
        return toUuidSet(rows);
    }

    private LocalDate tenantToday(UUID tenantId) {
        try {
            Object zone = entityManager.createNativeQuery("""
                    SELECT timezone
                      FROM polar_org.org_organization_profiles
                     WHERE tenant_id = ?1
                    """)
                    .setParameter(1, tenantId)
                    .getResultStream()
                    .findFirst()
                    .orElse(null);
            if (zone != null) {
                return LocalDate.now(ZoneId.of(zone.toString()));
            }
        } catch (RuntimeException ignored) {
            // Fall back to the platform default zone below.
        }
        return LocalDate.now(ZoneId.of("Asia/Kolkata"));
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
}
