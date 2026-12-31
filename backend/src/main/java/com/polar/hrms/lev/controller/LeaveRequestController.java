package com.polar.hrms.lev.controller;

import com.polar.hrms.common.dto.PageResponse;
import com.polar.hrms.common.sort.AllowedSort;
import com.polar.hrms.lev.dto.LeaveApplyRequest;
import com.polar.hrms.lev.dto.LeaveCancelRequest;
import com.polar.hrms.lev.dto.LeaveRequestDetailResponse;
import com.polar.hrms.lev.dto.LeaveRequestPreviewResponse;
import com.polar.hrms.lev.dto.LeaveRequestResponse;
import com.polar.hrms.lev.dto.LeaveReviewRequest;
import com.polar.hrms.lev.service.LeaveRequestService;
import com.polar.hrms.security.AuthenticatedUser;
import jakarta.validation.Valid;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/leave/requests")
public class LeaveRequestController {

    private static final int MAX_PAGE_SIZE = 100;
    private static final Map<String, String> SORTABLE_FIELDS = Map.of(
            "startDate", "startDate",
            "endDate", "endDate",
            "status", "requestStatus",
            "days", "totalDays",
            "appliedAt", "appliedAt");

    private final LeaveRequestService requestService;

    public LeaveRequestController(LeaveRequestService requestService) {
        this.requestService = requestService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('LEAVE_REQUEST_SELF_CREATE')")
    public LeaveRequestDetailResponse apply(
            @Valid @RequestBody LeaveApplyRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return requestService.apply(request, principal);
    }

    @GetMapping("/preview")
    @PreAuthorize("hasAuthority('LEAVE_REQUEST_SELF_CREATE')")
    public LeaveRequestPreviewResponse preview(
            @RequestParam UUID leaveTypeId,
            @RequestParam LocalDate startDate,
            @RequestParam LocalDate endDate,
            @RequestParam(defaultValue = "false") boolean halfDay,
            @RequestParam(required = false) String halfDaySide,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return requestService.preview(
                leaveTypeId, startDate, endDate, halfDay, halfDaySide, principal);
    }

    @GetMapping
    @PreAuthorize("""
            hasAnyAuthority(
                'LEAVE_REQUEST_SELF_READ',
                'LEAVE_REQUEST_READ',
                'LEAVE_REQUEST_READ_TEAM',
                'LEAVE_REQUEST_APPROVE')
            """)
    public PageResponse<LeaveRequestResponse> list(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) UUID employeeId,
            @RequestParam(required = false) UUID leaveTypeId,
            @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String sort,
            @RequestParam(required = false) String direction,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return requestService.list(
                status,
                employeeId,
                leaveTypeId,
                from,
                to,
                PageRequest.of(
                        Math.max(page, 0),
                        Math.min(Math.max(size, 1), MAX_PAGE_SIZE),
                        AllowedSort.resolve(
                                sort,
                                direction,
                                SORTABLE_FIELDS,
                                Sort.by(Sort.Direction.DESC, "appliedAt"))),
                principal);
    }

    @GetMapping("/{requestId}")
    @PreAuthorize("""
            hasAnyAuthority(
                'LEAVE_REQUEST_SELF_READ',
                'LEAVE_REQUEST_READ',
                'LEAVE_REQUEST_READ_TEAM',
                'LEAVE_REQUEST_APPROVE')
            """)
    public LeaveRequestDetailResponse get(
            @PathVariable UUID requestId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return requestService.get(requestId, principal);
    }

    @PostMapping("/{requestId}/approve")
    @PreAuthorize("hasAuthority('LEAVE_REQUEST_APPROVE')")
    public LeaveRequestDetailResponse approve(
            @PathVariable UUID requestId,
            @RequestBody(required = false) LeaveReviewRequest reviewRequest,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return requestService.approve(requestId, reviewRequest, principal);
    }

    @PostMapping("/{requestId}/reject")
    @PreAuthorize("hasAuthority('LEAVE_REQUEST_APPROVE')")
    public LeaveRequestDetailResponse reject(
            @PathVariable UUID requestId,
            @RequestBody(required = false) LeaveReviewRequest reviewRequest,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return requestService.reject(requestId, reviewRequest, principal);
    }

    @PostMapping("/{requestId}/cancel")
    @PreAuthorize("hasAuthority('LEAVE_REQUEST_SELF_CREATE')")
    public LeaveRequestDetailResponse cancel(
            @PathVariable UUID requestId,
            @RequestBody(required = false) LeaveCancelRequest cancelRequest,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return requestService.cancel(requestId, cancelRequest, principal);
    }

    @PostMapping("/{requestId}/cancel-approved")
    @PreAuthorize("hasAnyAuthority('LEAVE_REQUEST_SELF_CREATE', 'LEAVE_REQUEST_OVERRIDE')")
    public LeaveRequestDetailResponse cancelApproved(
            @PathVariable UUID requestId,
            @RequestBody(required = false) LeaveCancelRequest cancelRequest,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return requestService.cancelApproved(requestId, cancelRequest, principal);
    }
}
