package com.polar.hrms.platform.controller;

import com.polar.hrms.platform.dto.PlatformSupportDtos.AnnouncementRequest;
import com.polar.hrms.platform.dto.PlatformSupportDtos.AnnouncementResponse;
import com.polar.hrms.platform.dto.PlatformSupportDtos.ContactLogRequest;
import com.polar.hrms.platform.dto.PlatformSupportDtos.ContactLogResponse;
import com.polar.hrms.platform.dto.PlatformSupportDtos.SupportRequestCreate;
import com.polar.hrms.platform.dto.PlatformSupportDtos.SupportRequestResponse;
import com.polar.hrms.platform.dto.PlatformSupportDtos.SupportRequestUpdate;
import com.polar.hrms.platform.service.PlatformSupportService;
import com.polar.hrms.security.AuthenticatedUser;
import com.polar.hrms.security.PlatformRoles;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/platform")
@PreAuthorize(PlatformRoles.HAS_ANY_PLATFORM_ROLE)
public class PlatformSupportController {

    private final PlatformSupportService service;

    public PlatformSupportController(PlatformSupportService service) {
        this.service = service;
    }

    @GetMapping("/announcements")
    public List<AnnouncementResponse> announcements() {
        return service.listAnnouncements();
    }

    @GetMapping("/announcements/{id}")
    public AnnouncementResponse announcement(@PathVariable UUID id) {
        return service.getAnnouncement(id);
    }

    @PostMapping("/announcements")
    @ResponseStatus(HttpStatus.CREATED)
    public AnnouncementResponse createAnnouncement(
            @Valid @RequestBody AnnouncementRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return service.createAnnouncement(request, principal.userId());
    }

    @PostMapping("/announcements/{id}/send")
    public AnnouncementResponse sendAnnouncement(
            @PathVariable UUID id,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return service.sendAnnouncement(id, principal.userId());
    }

    @GetMapping("/contact-log")
    public List<ContactLogResponse> contactLog(@RequestParam(required = false) UUID tenantId) {
        return service.listContactLog(tenantId);
    }

    @PostMapping("/contact-log")
    @ResponseStatus(HttpStatus.CREATED)
    public ContactLogResponse addContact(
            @Valid @RequestBody ContactLogRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return service.addContactLog(request, principal.userId());
    }

    @GetMapping("/support-requests")
    public List<SupportRequestResponse> supportRequests(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) UUID tenantId) {
        return service.listSupportRequests(status, tenantId);
    }

    @PostMapping("/support-requests")
    @ResponseStatus(HttpStatus.CREATED)
    public SupportRequestResponse createSupportRequest(
            @Valid @RequestBody SupportRequestCreate request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return service.createSupportRequest(request, principal.userId(), null);
    }

    @PatchMapping("/support-requests/{id}")
    public SupportRequestResponse updateSupportRequest(
            @PathVariable UUID id,
            @Valid @RequestBody SupportRequestUpdate request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return service.updateSupportRequest(id, request, principal.userId());
    }

    @PostMapping("/support-requests/{id}/notes")
    public SupportRequestResponse addNote(
            @PathVariable UUID id,
            @RequestBody Map<String, Object> body,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return service.addNote(id, String.valueOf(body.getOrDefault("note", "")),
                Boolean.parseBoolean(String.valueOf(body.getOrDefault("internal", false))),
                principal.userId());
    }
}
