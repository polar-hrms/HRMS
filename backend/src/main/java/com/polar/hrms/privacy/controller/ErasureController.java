package com.polar.hrms.privacy.controller;

import com.polar.hrms.privacy.dto.ErasureDtos.CreateErasureRequest;
import com.polar.hrms.privacy.dto.ErasureDtos.ErasureDecisionRequest;
import com.polar.hrms.privacy.dto.ErasureDtos.ErasureDryRunResponse;
import com.polar.hrms.privacy.dto.ErasureDtos.ErasureRequestResponse;
import com.polar.hrms.privacy.service.PersonalDataErasureService;
import com.polar.hrms.security.AuthenticatedUser;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/privacy/erasure-requests")
public class ErasureController {

    private final PersonalDataErasureService erasureService;

    public ErasureController(PersonalDataErasureService erasureService) {
        this.erasureService = erasureService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ErasureRequestResponse create(
            @Valid @RequestBody CreateErasureRequest body,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return erasureService.createRequest(body, principal);
    }

    @GetMapping
    public List<ErasureRequestResponse> list(
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return erasureService.listRequests(principal);
    }

    @GetMapping("/{requestId}")
    public ErasureRequestResponse get(
            @PathVariable UUID requestId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return erasureService.getRequest(requestId, principal);
    }

    @PostMapping("/{requestId}/approve")
    @PreAuthorize("hasAuthority('PRIVACY_ERASURE_MANAGE')")
    public ErasureRequestResponse approve(
            @PathVariable UUID requestId,
            @Valid @RequestBody(required = false) ErasureDecisionRequest body,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return erasureService.approve(requestId, body, principal);
    }

    @PostMapping("/{requestId}/reject")
    @PreAuthorize("hasAuthority('PRIVACY_ERASURE_MANAGE')")
    public ErasureRequestResponse reject(
            @PathVariable UUID requestId,
            @Valid @RequestBody(required = false) ErasureDecisionRequest body,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return erasureService.reject(requestId, body, principal);
    }

    @PostMapping("/{requestId}/execute")
    @PreAuthorize("hasAuthority('PRIVACY_ERASURE_MANAGE')")
    public ErasureRequestResponse execute(
            @PathVariable UUID requestId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return erasureService.execute(requestId, principal);
    }

    @GetMapping("/{requestId}/dry-run")
    @PreAuthorize("hasAuthority('PRIVACY_ERASURE_MANAGE')")
    public ErasureDryRunResponse dryRun(
            @PathVariable UUID requestId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return erasureService.dryRun(requestId, principal);
    }
}
