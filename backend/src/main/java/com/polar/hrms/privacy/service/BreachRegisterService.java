package com.polar.hrms.privacy.service;

import com.polar.hrms.audit.service.AuditService;
import com.polar.hrms.common.audit.AuditActor;
import com.polar.hrms.exception.BusinessException;
import com.polar.hrms.privacy.config.BreachNotificationProperties;
import com.polar.hrms.privacy.dto.BreachDtos.BreachEvidenceResponse;
import com.polar.hrms.privacy.dto.BreachDtos.BreachIncidentResponse;
import com.polar.hrms.privacy.dto.BreachDtos.BreachTimelineEvent;
import com.polar.hrms.privacy.dto.BreachDtos.CreateBreachRequest;
import com.polar.hrms.privacy.dto.BreachDtos.UpdateBreachRequest;
import com.polar.hrms.privacy.entity.BreachIncident;
import com.polar.hrms.privacy.repository.BreachIncidentRepository;
import com.polar.hrms.security.AuthenticatedUser;
import com.polar.hrms.tenant.PlatformAdminTransactionCallback;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * GAP-M10-05: personal-data breach register with tenant/platform scope,
 * status transitions, deadline reminders and audit trail.
 */
@Service
public class BreachRegisterService {

    private static final Set<String> CATEGORIES =
            Set.of("CONFIDENTIALITY", "INTEGRITY", "AVAILABILITY");
    private static final Set<String> SEVERITIES =
            Set.of("LOW", "MEDIUM", "HIGH", "CRITICAL");
    private static final Map<String, Set<String>> TRANSITIONS = Map.of(
            "DETECTED", Set.of("ASSESSED", "CONTAINED"),
            "ASSESSED", Set.of("CONTAINED", "NOTIFIED"),
            "CONTAINED", Set.of("NOTIFIED", "CLOSED"),
            "NOTIFIED", Set.of("CLOSED"),
            "CLOSED", Set.of());
    private static final DateTimeFormatter REFERENCE_DATE =
            DateTimeFormatter.ofPattern("yyyyMMdd").withZone(ZoneOffset.UTC);
    /**
     * PADM-018 wording checked against official sources on 2026-12-28. A change
     * here changes the compliance wording hash and returns any recorded legal
     * sign-off to pending review.
     */
    public static final String LEGAL_NOTICE =
            "Clocks checked against official sources on 28 December 2026; legal "
            + "applicability is pending counsel sign-off. CERT-In Directions No. "
            + "20(3)/2022-CERT-In dated 28 April 2022 (effective 60 days after issue, "
            + "June 2022): report listed cyber incidents to CERT-In within 6 hours of "
            + "noticing, and keep ICT logs securely for a rolling 180 days within India. "
            + "DPDP Rules 2025, G.S.R. 846(E), notified 13 November 2025, Rule 7 (in "
            + "force 13 May 2027): intimate the Data Protection Board and each affected "
            + "Data Principal without delay, and send a detailed report within 72 hours. "
            + "The 30-day detailed report default is not used.";

    private final BreachIncidentRepository repository;
    private final TenantAwareTransactionCallback transactionCallback;
    private final PlatformAdminTransactionCallback platformAdminCallback;
    private final AuditActor auditActor;
    private final AuditService auditService;
    private final BreachNotificationProperties properties;
    private final JdbcTemplate jdbcTemplate;

    public BreachRegisterService(
            BreachIncidentRepository repository,
            TenantAwareTransactionCallback transactionCallback,
            PlatformAdminTransactionCallback platformAdminCallback,
            AuditActor auditActor,
            AuditService auditService,
            BreachNotificationProperties properties,
            JdbcTemplate jdbcTemplate) {
        this.repository = repository;
        this.transactionCallback = transactionCallback;
        this.platformAdminCallback = platformAdminCallback;
        this.auditActor = auditActor;
        this.auditService = auditService;
        this.properties = properties;
        this.jdbcTemplate = jdbcTemplate;
    }

    public BreachIncidentResponse createTenantIncident(
            CreateBreachRequest request, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        return transactionCallback.executeInTenant(tenantId, () -> {
            BreachIncident incident = newIncident(tenantId, request, actorId);
            List<UUID> affected = request.affectedTenantIds() != null
                    ? validateAffectedTenants(tenantId, request.affectedTenantIds()) : null;
            repository.saveAndFlush(incident);
            if (affected != null) {
                replaceAffectedTenants(incident.getIncidentId(), affected, actorId);
            }
            auditService.record("BREACH_INCIDENT_RECORDED", "BREACH_INCIDENT",
                    incident.getIncidentId(),
                    Map.of("referenceNumber", incident.getReferenceNumber(),
                            "severity", incident.getSeverity(),
                            "category", incident.getCategory()));
            notifySecurityContacts(tenantId, incident, "BREACH_INCIDENT_RECORDED",
                    "Personal-data breach recorded",
                    "Breach " + incident.getReferenceNumber() + " was recorded: "
                            + incident.getTitle());
            return toResponse(incident, Instant.now());
        });
    }

    public List<BreachIncidentResponse> listTenantIncidents(AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        return transactionCallback.executeInTenant(tenantId, () -> {
            Instant now = Instant.now();
            return repository.findByTenantIdAndIsDeletedFalseOrderByDetectedAtDesc(tenantId)
                    .stream().map(incident -> toResponse(incident, now)).toList();
        });
    }

    public BreachIncidentResponse getTenantIncident(
            UUID incidentId, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        return transactionCallback.executeInTenant(tenantId, () -> toResponse(
                requireTenantIncident(incidentId, tenantId), Instant.now()));
    }

    public BreachIncidentResponse updateTenantIncident(
            UUID incidentId, UpdateBreachRequest request, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        return transactionCallback.executeInTenant(tenantId, () -> {
            BreachIncident incident = requireTenantIncident(incidentId, tenantId);
            boolean affectedChanged = request != null && request.affectedTenantIds() != null;
            List<UUID> affected = affectedChanged
                    ? validateAffectedTenants(tenantId, request.affectedTenantIds()) : null;
            applyUpdate(incident, request, actorId, affectedChanged);
            repository.saveAndFlush(incident);
            if (affectedChanged) {
                replaceAffectedTenants(incident.getIncidentId(), affected, actorId);
            }
            recordTenantTransitionAudit(tenantId, incident, request, actorId);
            return toResponse(incident, Instant.now());
        });
    }

    public BreachIncidentResponse createPlatformIncident(
            CreateBreachRequest request, AuthenticatedUser principal) {
        UUID actorId = principal.userId();
        return platformAdminCallback.execute(() -> {
            BreachIncident incident = newIncident(null, request, actorId);
            List<UUID> affected = request.affectedTenantIds() != null
                    ? validateAffectedTenants(null, request.affectedTenantIds()) : null;
            repository.saveAndFlush(incident);
            if (affected != null) {
                replaceAffectedTenants(incident.getIncidentId(), affected, actorId);
            }
            auditService.recordPlatformEvent(actorId, "BREACH_INCIDENT_RECORDED",
                    "BREACH_INCIDENT", incident.getIncidentId(),
                    Map.of("referenceNumber", incident.getReferenceNumber(),
                            "severity", incident.getSeverity(),
                            "category", incident.getCategory(),
                            "scope", "PLATFORM"));
            return toResponse(incident, Instant.now());
        });
    }

    public List<BreachIncidentResponse> listPlatformIncidents(AuthenticatedUser principal) {
        return platformAdminCallback.execute(() -> {
            Instant now = Instant.now();
            return repository.findByIsDeletedFalseOrderByDetectedAtDesc()
                    .stream().map(incident -> toResponse(incident, now)).toList();
        });
    }

    public BreachIncidentResponse getPlatformIncident(
            UUID incidentId, AuthenticatedUser principal) {
        return platformAdminCallback.execute(() -> toResponse(
                requirePlatformIncident(incidentId), Instant.now()));
    }

    public BreachEvidenceResponse exportTenantEvidence(
            UUID incidentId, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        return transactionCallback.executeInTenant(tenantId, () -> {
            BreachIncident incident = requireTenantIncident(incidentId, tenantId);
            Instant now = Instant.now();
            BreachEvidenceResponse evidence = buildEvidence(incident, now);
            auditService.record("BREACH_EVIDENCE_EXPORTED", "BREACH_INCIDENT",
                    incident.getIncidentId(),
                    Map.of("referenceNumber", incident.getReferenceNumber(),
                            "format", "JSON", "scope", "TENANT"));
            return evidence;
        });
    }

    public BreachEvidenceResponse exportPlatformEvidence(
            UUID incidentId, AuthenticatedUser principal) {
        UUID actorId = principal.userId();
        return platformAdminCallback.execute(() -> {
            BreachIncident incident = requirePlatformIncident(incidentId);
            Instant now = Instant.now();
            BreachEvidenceResponse evidence = buildEvidence(incident, now);
            auditService.recordPlatformEvent(actorId, "BREACH_EVIDENCE_EXPORTED",
                    "BREACH_INCIDENT", incident.getIncidentId(),
                    Map.of("referenceNumber", incident.getReferenceNumber(),
                            "format", "JSON", "scope", "PLATFORM"));
            return evidence;
        });
    }

    public BreachIncidentResponse updatePlatformIncident(
            UUID incidentId, UpdateBreachRequest request, AuthenticatedUser principal) {
        UUID actorId = principal.userId();
        return platformAdminCallback.execute(() -> {
            BreachIncident incident = requirePlatformIncident(incidentId);
            boolean affectedChanged = request != null && request.affectedTenantIds() != null;
            List<UUID> affected = affectedChanged
                    ? validateAffectedTenants(null, request.affectedTenantIds()) : null;
            applyUpdate(incident, request, actorId, affectedChanged);
            repository.saveAndFlush(incident);
            if (affectedChanged) {
                replaceAffectedTenants(incident.getIncidentId(), affected, actorId);
            }
            String action = "CLOSED".equals(incident.getStatus())
                    ? "BREACH_INCIDENT_CLOSED"
                    : "NOTIFIED".equals(incident.getStatus())
                    ? "BREACH_INCIDENT_NOTIFIED"
                    : "BREACH_INCIDENT_UPDATED";
            auditService.recordPlatformEvent(actorId, action, "BREACH_INCIDENT",
                    incident.getIncidentId(),
                    Map.of("status", incident.getStatus(),
                            "referenceNumber", incident.getReferenceNumber(),
                            "scope", "PLATFORM"));
            return toResponse(incident, Instant.now());
        });
    }

    /**
     * Runs inside the tenant transaction for the scheduled reminder job.
     * Notifies tenant security contacts when an open incident's board
     * notification or detailed report deadline is within 24 hours, at most
     * once per 20 hours per incident.
     */
    public int runRemindersForTenant(UUID tenantId) {
        Instant now = Instant.now();
        List<BreachIncident> open = repository
                .findByTenantIdAndStatusNotAndIsDeletedFalseOrderByDetectedAtDesc(
                        tenantId, "CLOSED");
        int sent = 0;
        for (BreachIncident incident : open) {
            List<String> clocks = new ArrayList<>();
            int level = 0;
            level = Math.max(level, clockState(incident.getCertInDueAt(),
                    incident.getCertInReportedAt(), now, "CERT_IN_6H", clocks));
            level = Math.max(level, clockState(incident.getBoardNotificationDeadline(),
                    incident.getNotifiedBoardAt(), now, "DPDP_BOARD", clocks));
            level = Math.max(level, clockState(incident.getDpdpDetailedDueAt(),
                    incident.getDpdpDetailedReportedAt(), now, "DPDP_DETAILED_72H", clocks));
            if (incident.getNotifiedAffectedAt() == null) {
                clocks.add("DPDP_AFFECTED_PENDING");
                level = Math.max(level, 1);
            }
            if (level == 0) {
                continue;
            }
            boolean sameLevelSuppressed = incident.getLastReminderSentAt() != null
                    && incident.getLastReminderSentAt()
                    .isAfter(now.minus(Duration.ofHours(20)))
                    && level <= incident.getLastReminderLevel();
            if (sameLevelSuppressed) {
                continue;
            }
            String clockText = String.join(", ", clocks);
            String escalation = level == 3 ? "OVERDUE" : level == 2 ? "DUE_SOON_6H" : "DUE_SOON_24H";
            notifySecurityContacts(tenantId, incident, "BREACH_DEADLINE_REMINDER",
                    "Breach notification escalation: " + escalation,
                    "Breach " + incident.getReferenceNumber()
                            + " requires action. Clocks: " + clockText
                            + ". CERT-In due " + incident.getCertInDueAt()
                            + "; board due " + incident.getBoardNotificationDeadline()
                            + "; DPDP detailed report due " + incident.getDpdpDetailedDueAt() + ".");
            incident.markReminderSent(now, level);
            repository.saveAndFlush(incident);
            Map<String, Object> metadata = new java.util.LinkedHashMap<>();
            metadata.put("referenceNumber", incident.getReferenceNumber());
            metadata.put("escalationLevel", escalation);
            metadata.put("clocks", clockText);
            metadata.put("certInDueAt", incident.getCertInDueAt().toString());
            metadata.put("boardNotificationDeadline",
                    incident.getBoardNotificationDeadline().toString());
            metadata.put("dpdpDetailedDueAt", incident.getDpdpDetailedDueAt().toString());
            auditService.recordSystem(tenantId, "BREACH_DEADLINE_REMINDER_SENT",
                    "BREACH_INCIDENT", incident.getIncidentId(), metadata);
            sent++;
        }
        return sent;
    }

    private int clockState(Instant dueAt, Instant reportedAt, Instant now,
            String clock, List<String> clocks) {
        if (reportedAt != null || dueAt == null) {
            return 0;
        }
        if (now.isAfter(dueAt)) {
            clocks.add(clock + "_OVERDUE");
            return 3;
        }
        Duration remaining = Duration.between(now, dueAt);
        if (remaining.compareTo(Duration.ofHours(6)) <= 0) {
            clocks.add(clock + "_DUE_6H");
            return 2;
        }
        if (remaining.compareTo(Duration.ofHours(24)) <= 0) {
            clocks.add(clock + "_DUE_24H");
            return 1;
        }
        return 0;
    }

    private BreachIncident newIncident(
            UUID tenantId, CreateBreachRequest request, UUID actorId) {
        String category = normalize(request.category(), "category");
        String severity = normalize(request.severity(), "severity");
        if (!CATEGORIES.contains(category)) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
                    "Breach category must be CONFIDENTIALITY, INTEGRITY or AVAILABILITY");
        }
        if (!SEVERITIES.contains(severity)) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
                    "Breach severity must be LOW, MEDIUM, HIGH or CRITICAL");
        }
        Instant detectedAt = request.detectedAt() != null
                ? request.detectedAt() : Instant.now();
        if (detectedAt.isAfter(Instant.now().plus(Duration.ofMinutes(5)))) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
                    "Detected time cannot be in the future");
        }
        Instant boardDeadline = detectedAt.plus(
                properties.getBoardNotificationHours(), ChronoUnit.HOURS);
        Instant reportDeadline = detectedAt.plus(
                properties.getDetailedReportDays(), ChronoUnit.DAYS);
        Instant certInDueAt = detectedAt.plus(
                properties.getCertInHours(), ChronoUnit.HOURS);
        Instant dpdpDetailedDueAt = detectedAt.plus(
                properties.getDpdpDetailedHours(), ChronoUnit.HOURS);
        return new BreachIncident(
                UUID.randomUUID(),
                tenantId,
                reference(detectedAt),
                request.title().trim(),
                request.description().trim(),
                category,
                severity,
                detectedAt,
                boardDeadline,
                reportDeadline,
                certInDueAt,
                dpdpDetailedDueAt,
                actorId);
    }

    private void applyUpdate(
            BreachIncident incident, UpdateBreachRequest request, UUID actorId,
            boolean affectedChanged) {
        if (request == null || request.status() == null || request.status().isBlank()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
                    "Status is required");
        }
        boolean detailsChanged = affectedChanged;
        String title = incident.getTitle();
        String description = incident.getDescription();
        String category = incident.getCategory();
        String severity = incident.getSeverity();
        String rootCause = incident.getRootCause();
        String remediation = incident.getRemediation();
        if (request.title() != null && !request.title().isBlank()) {
            title = request.title().trim();
            detailsChanged = true;
        }
        if (request.description() != null && !request.description().isBlank()) {
            description = request.description().trim();
            detailsChanged = true;
        }
        if (request.category() != null && !request.category().isBlank()) {
            category = normalize(request.category(), "category");
            if (!CATEGORIES.contains(category)) {
                throw new BusinessException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
                        "Breach category must be CONFIDENTIALITY, INTEGRITY or AVAILABILITY");
            }
            detailsChanged = true;
        }
        if (request.severity() != null && !request.severity().isBlank()) {
            severity = normalize(request.severity(), "severity");
            if (!SEVERITIES.contains(severity)) {
                throw new BusinessException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
                        "Breach severity must be LOW, MEDIUM, HIGH or CRITICAL");
            }
            detailsChanged = true;
        }
        if (request.rootCause() != null) {
            rootCause = request.rootCause().trim();
            detailsChanged = true;
        }
        if (request.remediation() != null) {
            remediation = request.remediation().trim();
            detailsChanged = true;
        }
        if (detailsChanged) {
            incident.updateDetails(title, description, category, severity,
                    rootCause, remediation, actorId);
        }
        Instant flagNow = Instant.now();
        boolean flagsChanged = false;
        if (Boolean.TRUE.equals(request.certInReported()) && incident.getCertInReportedAt() == null) {
            incident.markCertInReported(flagNow, actorId);
            flagsChanged = true;
        }
        if (Boolean.TRUE.equals(request.dpdpInitialNotified())
                && incident.getDpdpInitialNotifiedAt() == null) {
            incident.markDpdpInitialNotified(flagNow, actorId);
            flagsChanged = true;
        }
        if (Boolean.TRUE.equals(request.dpdpDetailedReported())
                && incident.getDpdpDetailedReportedAt() == null) {
            incident.markDpdpDetailedReported(flagNow, actorId);
            flagsChanged = true;
        }
        if (Boolean.TRUE.equals(request.boardNotified()) && incident.getNotifiedBoardAt() == null) {
            incident.markBoardNotified(flagNow, actorId);
            flagsChanged = true;
        }
        if (Boolean.TRUE.equals(request.affectedNotified())
                && incident.getNotifiedAffectedAt() == null) {
            incident.markAffectedNotified(flagNow, actorId);
            flagsChanged = true;
        }

        String target = normalize(request.status(), "status");
        String current = incident.getStatus();
        if (target.equals(current)) {
            if ("NOTIFIED".equals(current) && flagsChanged) {
                return;
            }
            if (!detailsChanged && !flagsChanged) {
                throw new BusinessException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
                        "No changes were supplied");
            }
            return;
        }
        if (!TRANSITIONS.getOrDefault(current, Set.of()).contains(target)) {
            throw new BusinessException(HttpStatus.CONFLICT, "INVALID_BREACH_STATUS_TRANSITION",
                    "Cannot move breach incident from " + current + " to " + target);
        }
        Instant now = Instant.now();
        Instant assessedAt = null;
        Instant containedAt = null;
        Instant notifiedBoardAt = null;
        Instant notifiedAffectedAt = null;
        Instant closedAt = null;
        if ("ASSESSED".equals(target)) {
            assessedAt = now;
        } else if ("CONTAINED".equals(target)) {
            containedAt = now;
        } else if ("NOTIFIED".equals(target)) {
            boolean board = Boolean.TRUE.equals(request.boardNotified())
                    || incident.getNotifiedBoardAt() != null;
            boolean affected = Boolean.TRUE.equals(request.affectedNotified())
                    || incident.getNotifiedAffectedAt() != null;
            if (!board && !affected) {
                throw new BusinessException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
                        "Record at least one notification target (board or affected persons)");
            }
            notifiedBoardAt = incident.getNotifiedBoardAt() == null && board ? now : null;
            notifiedAffectedAt = incident.getNotifiedAffectedAt() == null && affected ? now : null;
        } else if ("CLOSED".equals(target)) {
            closedAt = now;
        }
        incident.transition(target, assessedAt, containedAt,
                notifiedBoardAt, notifiedAffectedAt, closedAt, actorId);
    }

    private void recordTenantTransitionAudit(
            UUID tenantId, BreachIncident incident, UpdateBreachRequest request, UUID actorId) {
        String action;
        if ("CLOSED".equals(incident.getStatus())) {
            action = "BREACH_INCIDENT_CLOSED";
        } else if ("NOTIFIED".equals(incident.getStatus())) {
            action = "BREACH_INCIDENT_NOTIFIED";
        } else {
            action = "BREACH_INCIDENT_UPDATED";
        }
        auditService.record(action, "BREACH_INCIDENT", incident.getIncidentId(),
                Map.of("status", incident.getStatus(),
                        "referenceNumber", incident.getReferenceNumber()));
        if ("NOTIFIED".equals(action)) {
            notifySecurityContacts(tenantId, incident, "BREACH_INCIDENT_NOTIFIED",
                    "Personal-data breach notification recorded",
                    "Breach " + incident.getReferenceNumber()
                            + " notification was recorded for the Board and/or affected persons.");
        } else if ("CLOSED".equals(action)) {
            notifySecurityContacts(tenantId, incident, "BREACH_INCIDENT_CLOSED",
                    "Personal-data breach closed",
                    "Breach " + incident.getReferenceNumber() + " was closed.");
        }
    }

    private BreachIncident requireTenantIncident(UUID incidentId, UUID tenantId) {
        return repository.findByIncidentIdAndTenantIdAndIsDeletedFalse(incidentId, tenantId)
                .orElseThrow(() -> new BusinessException(
                        HttpStatus.NOT_FOUND, "BREACH_INCIDENT_NOT_FOUND",
                        "Breach incident not found"));
    }

    private BreachIncident requirePlatformIncident(UUID incidentId) {
        BreachIncident incident = repository.findByIncidentIdAndIsDeletedFalse(incidentId)
                .orElseThrow(() -> new BusinessException(
                        HttpStatus.NOT_FOUND, "BREACH_INCIDENT_NOT_FOUND",
                        "Breach incident not found"));
        if (incident.getTenantId() != null) {
            throw new BusinessException(HttpStatus.NOT_FOUND, "BREACH_INCIDENT_NOT_FOUND",
                    "Breach incident not found");
        }
        return incident;
    }

    private void notifySecurityContacts(
            UUID tenantId,
            BreachIncident incident,
            String templateCode,
            String title,
            String body) {
        List<UUID> recipients = jdbcTemplate.queryForList("""
                SELECT DISTINCT u.tenant_user_id
                FROM polar_tenant.tenant_users u
                JOIN polar_iam.iam_user_role_assignments a
                  ON a.tenant_id = u.tenant_id AND a.tenant_user_id = u.tenant_user_id
                 AND a.is_deleted = FALSE AND a.is_active = TRUE
                JOIN polar_iam.iam_roles r
                  ON r.role_id = a.role_id AND r.is_deleted = FALSE
                WHERE u.tenant_id = ?
                  AND u.is_deleted = FALSE AND u.is_active = TRUE
                  AND r.code IN ('TENANT_ADMIN', 'HR_ADMIN')
                """, UUID.class, tenantId);
        for (UUID userId : recipients) {
            jdbcTemplate.update("""
                    INSERT INTO polar_notif.notif_notifications
                        (notification_id, tenant_id, user_id, template_code, title, body,
                         entity_type, entity_id, action_url, is_read, created_at)
                    VALUES (gen_random_uuid(), ?, ?, ?, ?, ?, 'BREACH_INCIDENT', ?,
                            '/dashboard/privacy/breach-incidents', FALSE, CURRENT_TIMESTAMP)
                    ON CONFLICT DO NOTHING
                    """, tenantId, userId, templateCode, title, body, incident.getIncidentId());
        }
    }

    private List<UUID> validateAffectedTenants(UUID tenantId, List<UUID> requested) {
        List<UUID> ids = requested == null ? List.of()
                : requested.stream().filter(Objects::nonNull).distinct().toList();
        for (UUID affected : ids) {
            if (tenantId != null && !tenantId.equals(affected)) {
                throw new BusinessException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
                        "A tenant breach incident can only list its own tenant as affected");
            }
            Integer exists = jdbcTemplate.queryForObject("""
                    SELECT count(*) FROM polar_tenant.tenant_tenants
                    WHERE tenant_id = ? AND is_deleted = FALSE
                    """, Integer.class, affected);
            if (exists == null || exists == 0) {
                throw new BusinessException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
                        "Unknown affected tenant: " + affected);
            }
        }
        return ids;
    }

    private List<UUID> affectedTenantIds(UUID incidentId) {
        return jdbcTemplate.query("""
                SELECT tenant_id FROM polar_priv.priv_breach_incident_affected_tenants
                WHERE incident_id = ? ORDER BY tenant_id
                """, (rs, rowNum) -> rs.getObject("tenant_id", UUID.class), incidentId);
    }

    private void replaceAffectedTenants(UUID incidentId, List<UUID> tenantIds, UUID actorId) {
        jdbcTemplate.update("""
                DELETE FROM polar_priv.priv_breach_incident_affected_tenants
                WHERE incident_id = ?
                """, incidentId);
        for (UUID tenantId : tenantIds) {
            jdbcTemplate.update("""
                    INSERT INTO polar_priv.priv_breach_incident_affected_tenants
                        (incident_id, tenant_id, created_by)
                    VALUES (?, ?, ?)
                    """, incidentId, tenantId, actorId);
        }
    }

    private BreachIncidentResponse toResponse(BreachIncident incident, Instant now) {
        boolean open = incident.getStatus() != null
                && !"CLOSED".equals(incident.getStatus());
        boolean overdue = open && incident.getNotifiedBoardAt() == null
                && incident.getBoardNotificationDeadline() != null
                && now.isAfter(incident.getBoardNotificationDeadline());
        boolean certInOverdue = open && incident.getCertInReportedAt() == null
                && incident.getCertInDueAt() != null
                && now.isAfter(incident.getCertInDueAt());
        boolean dpdpDetailedOverdue = open && incident.getDpdpDetailedReportedAt() == null
                && incident.getDpdpDetailedDueAt() != null
                && now.isAfter(incident.getDpdpDetailedDueAt());
        return new BreachIncidentResponse(
                incident.getIncidentId(),
                incident.getTenantId(),
                incident.getTenantId() == null ? "PLATFORM" : "TENANT",
                incident.getReferenceNumber(),
                incident.getTitle(),
                incident.getDescription(),
                incident.getCategory(),
                incident.getSeverity(),
                incident.getStatus(),
                incident.getDetectedAt(),
                incident.getAssessedAt(),
                incident.getContainedAt(),
                incident.getNotifiedBoardAt(),
                incident.getNotifiedAffectedAt(),
                incident.getClosedAt(),
                incident.getBoardNotificationDeadline(),
                incident.getDetailedReportDeadline(),
                incident.getCertInDueAt(),
                incident.getCertInReportedAt(),
                incident.getDpdpInitialNotifiedAt(),
                incident.getDpdpDetailedDueAt(),
                incident.getDpdpDetailedReportedAt(),
                overdue,
                certInOverdue,
                dpdpDetailedOverdue,
                incident.getRootCause(),
                incident.getRemediation(),
                affectedTenantIds(incident.getIncidentId()),
                incident.getCreatedAt(),
                incident.getUpdatedAt());
    }

    private BreachEvidenceResponse buildEvidence(BreachIncident incident, Instant now) {
        List<BreachTimelineEvent> timeline = new ArrayList<>();
        addTimeline(timeline, incident.getDetectedAt(), "DETECTED", "Incident detected");
        addTimeline(timeline, incident.getAssessedAt(), "ASSESSED", "Assessment recorded");
        addTimeline(timeline, incident.getContainedAt(), "CONTAINED", "Containment recorded");
        addTimeline(timeline, incident.getCertInReportedAt(), "CERT_IN_REPORTED",
                "Reported to CERT-In (6-hour clock)");
        addTimeline(timeline, incident.getNotifiedBoardAt(), "BOARD_NOTIFIED",
                "Board notification recorded");
        addTimeline(timeline, incident.getDpdpInitialNotifiedAt(), "DPDP_INITIAL_NOTIFIED",
                "DPDP initial intimation recorded (without delay)");
        addTimeline(timeline, incident.getNotifiedAffectedAt(), "AFFECTED_NOTIFIED",
                "Affected Data Principals notified");
        addTimeline(timeline, incident.getDpdpDetailedReportedAt(), "DPDP_DETAILED_REPORTED",
                "DPDP detailed report submitted (72-hour clock)");
        addTimeline(timeline, incident.getClosedAt(), "CLOSED", "Incident closed");
        timeline.sort(Comparator.comparing(BreachTimelineEvent::occurredAt));
        return new BreachEvidenceResponse(toResponse(incident, now), timeline,
                LEGAL_NOTICE, now);
    }

    private void addTimeline(List<BreachTimelineEvent> timeline, Instant at,
            String event, String label) {
        if (at != null) {
            timeline.add(new BreachTimelineEvent(at, event, label));
        }
    }

    private String reference(Instant detectedAt) {
        String suffix = UUID.randomUUID().toString()
                .replace("-", "").substring(0, 6).toUpperCase(Locale.ROOT);
        return "BR-" + REFERENCE_DATE.format(detectedAt) + "-" + suffix;
    }

    private String normalize(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
                    "Breach " + field + " is required");
        }
        return value.trim().toUpperCase(Locale.ROOT);
    }
}
