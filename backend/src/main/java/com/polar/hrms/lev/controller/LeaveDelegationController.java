package com.polar.hrms.lev.controller;

import com.polar.hrms.lev.dto.LeaveDelegationRequest;
import com.polar.hrms.lev.dto.LeaveDelegationResponse;
import com.polar.hrms.lev.service.LeaveDelegationService;
import com.polar.hrms.security.AuthenticatedUser;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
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
@RequestMapping("/api/v1/leave/delegations")
public class LeaveDelegationController {

    private final LeaveDelegationService delegationService;

    public LeaveDelegationController(LeaveDelegationService delegationService) {
        this.delegationService = delegationService;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('LEAVE_REQUEST_APPROVE')")
    public List<LeaveDelegationResponse> list(
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return delegationService.list(principal);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('LEAVE_REQUEST_APPROVE')")
    public LeaveDelegationResponse create(
            @RequestBody LeaveDelegationRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return delegationService.create(request, principal);
    }

    @DeleteMapping("/{delegationId}")
    @PreAuthorize("hasAuthority('LEAVE_REQUEST_APPROVE')")
    public LeaveDelegationResponse revoke(
            @PathVariable UUID delegationId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return delegationService.revoke(delegationId, principal);
    }
}
