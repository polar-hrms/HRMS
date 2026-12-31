package com.polar.hrms.att.controller;

import com.polar.hrms.att.dto.AttendanceRegularizationCreateRequest;
import com.polar.hrms.att.dto.AttendanceRegularizationResponse;
import com.polar.hrms.att.dto.AttendanceRegularizationReviewRequest;
import com.polar.hrms.att.service.AttendanceRegularizationService;
import com.polar.hrms.common.dto.PageResponse;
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
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/attendance/regularization")
public class AttendanceRegularizationController {

    private static final int MAX_PAGE_SIZE = 100;

    private final AttendanceRegularizationService regularizationService;

    public AttendanceRegularizationController(
            AttendanceRegularizationService regularizationService) {
        this.regularizationService = regularizationService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('ATTENDANCE_REGULARIZATION_SELF_CREATE')")
    public AttendanceRegularizationResponse create(
            @Valid @RequestBody AttendanceRegularizationCreateRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return regularizationService.create(request, principal);
    }

    @GetMapping("/me")
    @PreAuthorize("""
            hasAnyAuthority(
                'ATTENDANCE_REGULARIZATION_SELF_CREATE',
                'ATTENDANCE_REGULARIZATION_READ',
                'ATTENDANCE_REGULARIZATION_REVIEW')
            """)
    public List<AttendanceRegularizationResponse> mine(
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return regularizationService.mine(principal);
    }

    @GetMapping
    @PreAuthorize("""
            hasAnyAuthority(
                'ATTENDANCE_REGULARIZATION_READ',
                'ATTENDANCE_REGULARIZATION_REVIEW')
            """)
    public PageResponse<AttendanceRegularizationResponse> list(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) UUID employeeId,
            @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return regularizationService.list(
                status,
                employeeId,
                from,
                to,
                PageRequest.of(
                        Math.max(page, 0),
                        Math.min(Math.max(size, 1), MAX_PAGE_SIZE),
                        Sort.by(Sort.Direction.DESC, "attendanceDate")
                                .and(Sort.by(Sort.Direction.DESC, "createdAt"))),
                principal);
    }

    @GetMapping("/{requestId}")
    @PreAuthorize("""
            hasAnyAuthority(
                'ATTENDANCE_REGULARIZATION_SELF_CREATE',
                'ATTENDANCE_REGULARIZATION_READ',
                'ATTENDANCE_REGULARIZATION_REVIEW')
            """)
    public AttendanceRegularizationResponse get(
            @PathVariable UUID requestId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return regularizationService.get(requestId, principal);
    }

    @PostMapping("/{requestId}/approve")
    @PreAuthorize("hasAuthority('ATTENDANCE_REGULARIZATION_REVIEW')")
    public AttendanceRegularizationResponse approve(
            @PathVariable UUID requestId,
            @RequestBody(required = false) AttendanceRegularizationReviewRequest reviewRequest,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return regularizationService.approve(requestId, reviewRequest, principal);
    }

    @PostMapping("/{requestId}/reject")
    @PreAuthorize("hasAuthority('ATTENDANCE_REGULARIZATION_REVIEW')")
    public AttendanceRegularizationResponse reject(
            @PathVariable UUID requestId,
            @RequestBody(required = false) AttendanceRegularizationReviewRequest reviewRequest,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return regularizationService.reject(requestId, reviewRequest, principal);
    }

    @PostMapping("/{requestId}/cancel")
    @PreAuthorize("hasAuthority('ATTENDANCE_REGULARIZATION_SELF_CREATE')")
    public AttendanceRegularizationResponse cancel(
            @PathVariable UUID requestId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return regularizationService.cancel(requestId, principal);
    }
}
