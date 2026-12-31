package com.polar.hrms.compliance;

import com.polar.hrms.compliance.ComplianceReviewService.ComplianceReviewStatus;
import com.polar.hrms.compliance.ComplianceReviewService.SignoffView;
import com.polar.hrms.compliance.ComplianceReviewService.SignedDocument;
import com.polar.hrms.security.AuthenticatedUser;
import com.polar.hrms.security.PlatformRoles;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Owner-only legal review sign-off record. Reads are available to Owner,
 * Compliance and Auditor capability roles; the write is Owner-only and
 * requires step-up (see PlatformRoles).
 */
@RestController
@RequestMapping("/api/v1/platform/compliance/reviews")
@PreAuthorize(PlatformRoles.HAS_ANY_PLATFORM_ROLE)
public class ComplianceReviewController {

    private final ComplianceReviewService service;

    public ComplianceReviewController(ComplianceReviewService service) {
        this.service = service;
    }

    @GetMapping("/status")
    public ComplianceReviewStatus status() {
        return service.status();
    }

    @GetMapping
    public List<SignoffView> history() {
        return service.history();
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN','PLATFORM_OWNER')")
    public SignoffView signOff(
            @RequestParam String reviewerName,
            @RequestParam String organisation,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate reviewDate,
            @RequestParam String versionReviewed,
            @RequestParam("document") MultipartFile document,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return service.signOff(principal.userId(), reviewerName, organisation,
                reviewDate, versionReviewed, document);
    }

    @GetMapping("/{signoffId}/document")
    public ResponseEntity<byte[]> download(@PathVariable UUID signoffId) {
        SignedDocument document = service.download(signoffId);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(document.contentType()))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename(document.filename(), StandardCharsets.UTF_8).build().toString())
                .body(document.content());
    }
}
