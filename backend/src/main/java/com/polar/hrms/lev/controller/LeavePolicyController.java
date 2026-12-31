package com.polar.hrms.lev.controller;

import com.polar.hrms.lev.dto.LeavePolicyRequest;
import com.polar.hrms.lev.dto.LeavePolicyResponse;
import com.polar.hrms.lev.service.LeavePolicyService;
import com.polar.hrms.security.AuthenticatedUser;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/leave/policies")
public class LeavePolicyController {

    private final LeavePolicyService policyService;

    public LeavePolicyController(LeavePolicyService policyService) {
        this.policyService = policyService;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('LEAVE_POLICY_READ')")
    public List<LeavePolicyResponse> list(
            @RequestParam(required = false) UUID leaveTypeId,
            @RequestParam(required = false) UUID workLocationId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return policyService.list(leaveTypeId, workLocationId, principal);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('LEAVE_POLICY_WRITE')")
    public LeavePolicyResponse create(
            @Valid @RequestBody LeavePolicyRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return policyService.create(request, principal);
    }

    @PutMapping("/{leavePolicyId}")
    @PreAuthorize("hasAuthority('LEAVE_POLICY_WRITE')")
    public LeavePolicyResponse update(
            @PathVariable UUID leavePolicyId,
            @Valid @RequestBody LeavePolicyRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return policyService.update(leavePolicyId, request, principal);
    }

    @DeleteMapping("/{leavePolicyId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAuthority('LEAVE_POLICY_WRITE')")
    public void delete(
            @PathVariable UUID leavePolicyId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        policyService.delete(leavePolicyId, principal);
    }
}
