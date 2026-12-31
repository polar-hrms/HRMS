package com.polar.hrms.lev.controller;

import com.polar.hrms.lev.dto.LeaveWorkflowResponse;
import com.polar.hrms.lev.dto.LeaveWorkflowUpdateRequest;
import com.polar.hrms.lev.service.LeaveWorkflowService;
import com.polar.hrms.security.AuthenticatedUser;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/leave/policies/{leavePolicyId}/workflow")
public class LeaveWorkflowController {

    private final LeaveWorkflowService workflowService;

    public LeaveWorkflowController(LeaveWorkflowService workflowService) {
        this.workflowService = workflowService;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('LEAVE_POLICY_READ')")
    public LeaveWorkflowResponse get(
            @PathVariable UUID leavePolicyId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return workflowService.get(leavePolicyId, principal);
    }

    @PutMapping
    @PreAuthorize("hasAuthority('LEAVE_POLICY_WRITE')")
    public LeaveWorkflowResponse update(
            @PathVariable UUID leavePolicyId,
            @Valid @RequestBody LeaveWorkflowUpdateRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return workflowService.update(leavePolicyId, request, principal);
    }
}
