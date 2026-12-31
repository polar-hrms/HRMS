package com.polar.hrms.lev.controller;

import com.polar.hrms.lev.dto.LeaveEncashmentCreateRequest;
import com.polar.hrms.lev.dto.LeaveEncashmentPolicyRequest;
import com.polar.hrms.lev.dto.LeaveEncashmentPolicyResponse;
import com.polar.hrms.lev.dto.LeaveEncashmentResponse;
import com.polar.hrms.lev.dto.LeaveEncashmentReviewRequest;
import com.polar.hrms.lev.service.LeaveEncashmentService;
import com.polar.hrms.security.AuthenticatedUser;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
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
@RequestMapping("/api/v1/leave/encashment")
public class LeaveEncashmentController {

    private final LeaveEncashmentService encashmentService;

    public LeaveEncashmentController(LeaveEncashmentService encashmentService) {
        this.encashmentService = encashmentService;
    }

    @GetMapping("/policies")
    @PreAuthorize("hasAuthority('LEAVE_POLICY_READ')")
    public List<LeaveEncashmentPolicyResponse> listPolicies(
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return encashmentService.listPolicies(principal);
    }

    @PostMapping("/policies")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('LEAVE_POLICY_WRITE')")
    public LeaveEncashmentPolicyResponse createPolicy(
            @Valid @RequestBody LeaveEncashmentPolicyRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return encashmentService.createPolicy(request, principal);
    }

    @PutMapping("/policies/{encashmentPolicyId}")
    @PreAuthorize("hasAuthority('LEAVE_POLICY_WRITE')")
    public LeaveEncashmentPolicyResponse updatePolicy(
            @PathVariable UUID encashmentPolicyId,
            @Valid @RequestBody LeaveEncashmentPolicyRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return encashmentService.updatePolicy(encashmentPolicyId, request, principal);
    }

    @GetMapping
    @PreAuthorize("hasAuthority('LEAVE_BALANCE_ADJUST')")
    public List<LeaveEncashmentResponse> list(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) UUID employeeId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return encashmentService.listRequests(status, employeeId, principal);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('LEAVE_BALANCE_ADJUST')")
    public LeaveEncashmentResponse create(
            @Valid @RequestBody LeaveEncashmentCreateRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return encashmentService.createRequest(request, principal);
    }

    @PostMapping("/{encashmentRequestId}/approve")
    @PreAuthorize("hasAuthority('LEAVE_BALANCE_ADJUST')")
    public LeaveEncashmentResponse approve(
            @PathVariable UUID encashmentRequestId,
            @Valid @RequestBody(required = false) LeaveEncashmentReviewRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return encashmentService.approve(encashmentRequestId, request, principal);
    }

    @PostMapping("/{encashmentRequestId}/reject")
    @PreAuthorize("hasAuthority('LEAVE_BALANCE_ADJUST')")
    public LeaveEncashmentResponse reject(
            @PathVariable UUID encashmentRequestId,
            @Valid @RequestBody(required = false) LeaveEncashmentReviewRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return encashmentService.reject(encashmentRequestId, request, principal);
    }
}
