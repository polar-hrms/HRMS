package com.polar.hrms.audit.controller;

import com.polar.hrms.security.PlatformRoles;
import com.polar.hrms.audit.dto.AuditEventResponse;
import com.polar.hrms.audit.service.AuditService;
import com.polar.hrms.common.audit.AuditActor;
import com.polar.hrms.common.dto.PageResponse;
import com.polar.hrms.report.service.ExportService;
import com.polar.hrms.security.AuthenticatedUser;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Audit reads. The tenant endpoint requires AUDIT_LOG_READ (TENANT_ADMIN,
 * HR_ADMIN). The platform endpoint requires the PLATFORM_ADMIN role and only
 * returns platform events. Neither audience can read the other's rows (D-55).
 */
@RestController
@RequestMapping("/api/v1")
public class AuditController {

    private static final int MAX_PAGE_SIZE = 100;
    private static final int EXPORT_ROW_CAP = 5000;

    private final AuditService auditService;
    private final AuditActor auditActor;
    private final ExportService exportService;
    private final TenantAwareTransactionCallback transactionCallback;

    public AuditController(
            AuditService auditService,
            AuditActor auditActor,
            ExportService exportService,
            TenantAwareTransactionCallback transactionCallback) {
        this.auditService = auditService;
        this.auditActor = auditActor;
        this.exportService = exportService;
        this.transactionCallback = transactionCallback;
    }

    @GetMapping("/audit/events")
    @PreAuthorize("hasAuthority('AUDIT_LOG_READ')")
    public PageResponse<AuditEventResponse> tenantEvents(
            @RequestParam(required = false) String action,
            @RequestParam(required = false) String entityType,
            @RequestParam(required = false) UUID entityId,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        return auditService.tenantEvents(
                tenantId, action, entityType, entityId, from, to, pageable(page, size));
    }

    @GetMapping("/audit/events/export")
    @PreAuthorize("hasAuthority('AUDIT_LOG_READ')")
    public ResponseEntity<byte[]> exportTenantEvents(
            @RequestParam(required = false) String action,
            @RequestParam(required = false) String entityType,
            @RequestParam(required = false) UUID entityId,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        // WF-AUDIT-005 / GAP-M9-02: bounded, formula-safe export of the same
        // filtered tenant feed. Scope and permission match the list endpoint.
        List<AuditEventResponse> events = auditService.tenantEvents(
                        tenantId, action, entityType, entityId, from, to,
                        PageRequest.of(0, EXPORT_ROW_CAP, Sort.by(Sort.Direction.DESC, "occurredAt")))
                .content();
        List<String> headers = List.of(
                "auditId", "occurredAt", "actorType", "actorUserId", "actorName",
                "action", "entityType", "entityId", "requestId", "safeMetadata");
        List<List<?>> rows = new ArrayList<>();
        for (AuditEventResponse event : events) {
            List<Object> row = new ArrayList<>();
            row.add(event.auditId());
            row.add(event.occurredAt());
            row.add(event.actorType());
            row.add(event.actorUserId());
            row.add(event.actorName());
            row.add(event.action());
            row.add(event.entityType());
            row.add(event.entityId());
            row.add(event.requestId());
            row.add(json(event.safeMetadata()));
            rows.add(row);
        }
        ExportService.ExportFile file = exportService.export(
                "csv", "audit-events", "Audit Events", headers, rows, EXPORT_ROW_CAP);
        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("rowCount", events.size());
        metadata.put("format", "csv");
        if (action != null && !action.isBlank()) {
            metadata.put("action", action.trim());
        }
        if (entityType != null && !entityType.isBlank()) {
            metadata.put("entityType", entityType.trim());
        }
        if (entityId != null) {
            metadata.put("entityId", entityId.toString());
        }
        if (from != null) {
            metadata.put("from", from.toString());
        }
        if (to != null) {
            metadata.put("to", to.toString());
        }
        transactionCallback.executeInTenant(tenantId, () -> {
            auditService.record("AUDIT_EXPORTED", "AUDIT_EVENT", null, metadata);
            return null;
        });
        return ResponseEntity.ok()
                .contentType(new MediaType("text", "csv", java.nio.charset.StandardCharsets.UTF_8))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"" + file.filename() + "\"")
                .body(file.body());
    }

    private static String json(Map<String, Object> metadata) {
        if (metadata == null || metadata.isEmpty()) {
            return "";
        }
        try {
            return new tools.jackson.databind.json.JsonMapper()
                    .writeValueAsString(metadata);
        } catch (tools.jackson.core.JacksonException exception) {
            return metadata.toString();
        }
    }

    @GetMapping("/platform/audit/events")
    @PreAuthorize(PlatformRoles.HAS_ANY_PLATFORM_ROLE)
    public PageResponse<AuditEventResponse> platformEvents(
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(required = false) String action,
            @RequestParam(required = false) String entityType,
            @RequestParam(required = false) UUID entityId,
            @RequestParam(required = false) UUID actorUserId,
            @RequestParam(required = false) UUID tenantId,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return auditService.platformEvents(from, to, action, entityType,
                entityId, actorUserId, tenantId, q, pageable(page, size));
    }

    @GetMapping("/platform/audit/events/export")
    @PreAuthorize(PlatformRoles.HAS_ANY_PLATFORM_ROLE)
    public ResponseEntity<byte[]> exportPlatformEvents(
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(required = false) String action,
            @RequestParam(required = false) String entityType,
            @RequestParam(required = false) UUID entityId,
            @RequestParam(required = false) UUID actorUserId,
            @RequestParam(required = false) UUID tenantId,
            @RequestParam(required = false) String q,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        List<AuditEventResponse> events = auditService.platformEvents(
                from, to, action, entityType, entityId, actorUserId, tenantId, q,
                PageRequest.of(0, EXPORT_ROW_CAP,
                        Sort.by(Sort.Direction.DESC, "occurredAt"))).content();
        List<String> headers = List.of(
                "auditId", "occurredAt", "actorType", "actorUserId", "actorName",
                "action", "entityType", "entityId", "requestId", "safeMetadata");
        List<List<?>> rows = new ArrayList<>();
        for (AuditEventResponse event : events) {
            List<Object> row = new ArrayList<>();
            row.add(event.auditId());
            row.add(event.occurredAt());
            row.add(event.actorType());
            row.add(event.actorUserId());
            row.add(event.actorName());
            row.add(event.action());
            row.add(event.entityType());
            row.add(event.entityId());
            row.add(event.requestId());
            row.add(json(event.safeMetadata()));
            rows.add(row);
        }
        ExportService.ExportFile file = exportService.export(
                "csv", "platform-audit-events", "Platform Audit Events", headers, rows,
                EXPORT_ROW_CAP);
        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("rowCount", events.size());
        metadata.put("format", "csv");
        if (from != null) {
            metadata.put("from", from.toString());
        }
        if (to != null) {
            metadata.put("to", to.toString());
        }
        if (action != null && !action.isBlank()) {
            metadata.put("action", action.trim());
        }
        if (entityType != null && !entityType.isBlank()) {
            metadata.put("entityType", entityType.trim());
        }
        if (q != null && !q.isBlank()) {
            metadata.put("q", q.trim());
        }
        auditService.recordPlatformEvent(principal.userId(), "AUDIT_EXPORTED",
                "AUDIT_EVENT", null, metadata);
        return ResponseEntity.ok()
                .contentType(new MediaType("text", "csv", java.nio.charset.StandardCharsets.UTF_8))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"" + file.filename() + "\"")
                .body(file.body());
    }

    private Pageable pageable(int page, int size) {
        int safeSize = Math.max(1, Math.min(size, MAX_PAGE_SIZE));
        return PageRequest.of(Math.max(0, page), safeSize,
                Sort.by(Sort.Direction.DESC, "occurredAt"));
    }
}
