package com.polar.hrms.privacy.controller;

import com.polar.hrms.privacy.dto.PrivacyDtos.PrivacyConsentRecordResponse;
import com.polar.hrms.privacy.dto.PrivacyDtos.PrivacyNoticeCatalogResponse;
import com.polar.hrms.privacy.dto.PrivacyDtos.PrivacyNoticeResponse;
import com.polar.hrms.privacy.dto.PrivacyDtos.PublishPrivacyNoticeRequest;
import com.polar.hrms.privacy.dto.PrivacyDtos.WithdrawConsentRequest;
import com.polar.hrms.privacy.service.PrivacyService;
import com.polar.hrms.security.AuthenticatedUser;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/privacy")
public class PrivacyController {

    private final PrivacyService privacyService;

    public PrivacyController(PrivacyService privacyService) {
        this.privacyService = privacyService;
    }

    @GetMapping("/notice")
    public PrivacyNoticeResponse currentNotice(
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return privacyService.currentNotice(principal);
    }

    @PostMapping("/notice/accept")
    public PrivacyNoticeResponse acceptNotice(
            @AuthenticationPrincipal AuthenticatedUser principal,
            HttpServletRequest request) {
        return privacyService.acceptNotice(principal, request);
    }

    @PostMapping("/consent/withdraw")
    @ResponseStatus(HttpStatus.OK)
    public PrivacyConsentRecordResponse withdrawConsent(
            @Valid @RequestBody WithdrawConsentRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal,
            HttpServletRequest httpRequest) {
        return privacyService.withdrawConsent(principal, request, httpRequest);
    }

    @GetMapping("/consent/history")
    public List<PrivacyConsentRecordResponse> consentHistory(
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return privacyService.consentHistory(principal);
    }

    @GetMapping("/notices")
    @PreAuthorize("hasAuthority('TENANT_SETTINGS_MANAGE')")
    public PrivacyNoticeCatalogResponse catalog(
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return privacyService.tenantCatalog(principal);
    }

    @PostMapping("/notices")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('TENANT_SETTINGS_MANAGE')")
    public PrivacyNoticeResponse publish(
            @Valid @RequestBody PublishPrivacyNoticeRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return privacyService.publishTenantNotice(principal, request);
    }
}
