package com.polar.hrms.org.controller;

import com.polar.hrms.org.dto.OrganizationProfileResponse;
import com.polar.hrms.org.dto.OrganizationProfileUpdateRequest;
import com.polar.hrms.org.service.OrganizationProfileService;
import com.polar.hrms.security.AuthenticatedUser;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/org/profile")
public class OrganizationProfileController {

    private final OrganizationProfileService organizationProfileService;

    public OrganizationProfileController(OrganizationProfileService organizationProfileService) {
        this.organizationProfileService = organizationProfileService;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('ORG_PROFILE_READ')")
    public OrganizationProfileResponse get(
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return organizationProfileService.get(principal);
    }

    @PutMapping
    @PreAuthorize("hasAuthority('ORG_PROFILE_WRITE')")
    public OrganizationProfileResponse update(
            @Valid @RequestBody OrganizationProfileUpdateRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return organizationProfileService.update(request, principal);
    }

    @PostMapping(value = "/logo", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAuthority('ORG_PROFILE_WRITE')")
    public OrganizationProfileResponse uploadLogo(
            @RequestParam("file") MultipartFile file,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return organizationProfileService.uploadLogo(file, principal);
    }

    @GetMapping("/logo/{fileId}")
    @PreAuthorize("hasAuthority('ORG_PROFILE_READ')")
    public ResponseEntity<byte[]> downloadLogo(
            @PathVariable UUID fileId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        OrganizationProfileService.LogoDownload logo =
                organizationProfileService.downloadLogo(fileId, principal);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(logo.contentType()))
                .header(HttpHeaders.CACHE_CONTROL, "private, max-age=300")
                .header("X-Content-Type-Options", "nosniff")
                .body(logo.bytes());
    }
}
