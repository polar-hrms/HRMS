package com.polar.hrms.approval.controller;

import com.polar.hrms.approval.dto.ApprovalInboxDtos.ApprovalInboxResponse;
import com.polar.hrms.approval.service.ApprovalInboxService;
import com.polar.hrms.security.AuthenticatedUser;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * GAP-M8-02: unified pending approvals inbox.
 */
@RestController
@RequestMapping("/api/v1/approvals")
public class ApprovalInboxController {

    private final ApprovalInboxService service;

    public ApprovalInboxController(ApprovalInboxService service) {
        this.service = service;
    }

    @GetMapping("/pending")
    @PreAuthorize("""
            hasAnyAuthority(
                'LEAVE_REQUEST_APPROVE',
                'ATTENDANCE_REGULARIZATION_REVIEW',
                'ATTENDANCE_WRITE',
                'SHIFT_SWAP_REVIEW')
            """)
    public ApprovalInboxResponse pending(
            @RequestParam(required = false) String type,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String sort,
            @RequestParam(required = false) String direction,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return service.pending(type, page, size, sort, direction, principal);
    }
}
