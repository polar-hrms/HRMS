package com.polar.hrms.privacy.controller;

import com.polar.hrms.security.PlatformRoles;
import com.polar.hrms.privacy.dto.BreachDtos.BreachEvidenceResponse;
import com.polar.hrms.privacy.dto.BreachDtos.BreachIncidentResponse;
import com.polar.hrms.privacy.dto.BreachDtos.CreateBreachRequest;
import com.polar.hrms.privacy.dto.BreachDtos.UpdateBreachRequest;
import com.polar.hrms.privacy.service.BreachRegisterService;
import com.polar.hrms.security.AuthenticatedUser;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
public class BreachRegisterController {

    private final BreachRegisterService service;

    public BreachRegisterController(BreachRegisterService service) {
        this.service = service;
    }

    @PostMapping("/privacy/breach-incidents")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('BREACH_REGISTER_MANAGE')")
    public BreachIncidentResponse createTenantIncident(
            @Valid @RequestBody CreateBreachRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return service.createTenantIncident(request, principal);
    }

    @GetMapping("/privacy/breach-incidents")
    @PreAuthorize("hasAuthority('BREACH_REGISTER_MANAGE')")
    public List<BreachIncidentResponse> listTenantIncidents(
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return service.listTenantIncidents(principal);
    }

    @GetMapping("/privacy/breach-incidents/{incidentId}")
    @PreAuthorize("hasAuthority('BREACH_REGISTER_MANAGE')")
    public BreachIncidentResponse getTenantIncident(
            @PathVariable UUID incidentId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return service.getTenantIncident(incidentId, principal);
    }

    @PatchMapping("/privacy/breach-incidents/{incidentId}")
    @PreAuthorize("hasAuthority('BREACH_REGISTER_MANAGE')")
    public BreachIncidentResponse updateTenantIncident(
            @PathVariable UUID incidentId,
            @Valid @RequestBody UpdateBreachRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return service.updateTenantIncident(incidentId, request, principal);
    }

    @GetMapping("/privacy/breach-incidents/{incidentId}/evidence")
    @PreAuthorize("hasAuthority('BREACH_REGISTER_MANAGE')")
    public ResponseEntity<BreachEvidenceResponse> exportTenantEvidence(
            @PathVariable UUID incidentId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        BreachEvidenceResponse evidence = service.exportTenantEvidence(incidentId, principal);
        return evidenceResponse(evidence);
    }

    @PostMapping("/platform/privacy/breach-incidents")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(PlatformRoles.HAS_ANY_PLATFORM_ROLE)
    public BreachIncidentResponse createPlatformIncident(
            @Valid @RequestBody CreateBreachRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return service.createPlatformIncident(request, principal);
    }

    @GetMapping("/platform/privacy/breach-incidents")
    @PreAuthorize(PlatformRoles.HAS_ANY_PLATFORM_ROLE)
    public List<BreachIncidentResponse> listPlatformIncidents(
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return service.listPlatformIncidents(principal);
    }

    @GetMapping("/platform/privacy/breach-incidents/{incidentId}")
    @PreAuthorize(PlatformRoles.HAS_ANY_PLATFORM_ROLE)
    public BreachIncidentResponse getPlatformIncident(
            @PathVariable UUID incidentId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return service.getPlatformIncident(incidentId, principal);
    }

    @GetMapping("/platform/privacy/breach-incidents/{incidentId}/evidence")
    @PreAuthorize(PlatformRoles.HAS_ANY_PLATFORM_ROLE)
    public ResponseEntity<BreachEvidenceResponse> exportPlatformEvidence(
            @PathVariable UUID incidentId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        BreachEvidenceResponse evidence = service.exportPlatformEvidence(incidentId, principal);
        return evidenceResponse(evidence);
    }

    private ResponseEntity<BreachEvidenceResponse> evidenceResponse(BreachEvidenceResponse evidence) {
        String reference = evidence.incident().referenceNumber();
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_JSON)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"breach-evidence-" + reference + ".json\"")
                .body(evidence);
    }

    @PatchMapping("/platform/privacy/breach-incidents/{incidentId}")
    @PreAuthorize(PlatformRoles.HAS_ANY_PLATFORM_ROLE)
    public BreachIncidentResponse updatePlatformIncident(
            @PathVariable UUID incidentId,
            @Valid @RequestBody UpdateBreachRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return service.updatePlatformIncident(incidentId, request, principal);
    }
}
