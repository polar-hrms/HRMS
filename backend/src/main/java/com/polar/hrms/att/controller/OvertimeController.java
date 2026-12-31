package com.polar.hrms.att.controller;

import com.polar.hrms.att.dto.OvertimeEntryResponse;
import com.polar.hrms.att.dto.OvertimePolicyRequest;
import com.polar.hrms.att.dto.OvertimePolicyResponse;
import com.polar.hrms.att.dto.OvertimeReviewRequest;
import com.polar.hrms.att.service.OvertimeService;
import com.polar.hrms.security.AuthenticatedUser;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/attendance")
public class OvertimeController {

    private final OvertimeService overtimeService;

    public OvertimeController(OvertimeService overtimeService) {
        this.overtimeService = overtimeService;
    }

    @GetMapping("/policies/overtime")
    @PreAuthorize("hasAuthority('ATTENDANCE_POLICY_READ')")
    public OvertimePolicyResponse currentPolicy(
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return overtimeService.currentPolicy(principal);
    }

    @PutMapping("/policies/overtime")
    @PreAuthorize("hasAuthority('ATTENDANCE_POLICY_WRITE')")
    public OvertimePolicyResponse updatePolicy(
            @Valid @RequestBody OvertimePolicyRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return overtimeService.updatePolicy(request, principal);
    }

    @GetMapping("/overtime")
    @PreAuthorize("hasAuthority('ATTENDANCE_READ')")
    public List<OvertimeEntryResponse> list(
            @RequestParam(required = false) UUID employeeId,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String status,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return overtimeService.list(employeeId, from, to, status, principal);
    }

    @PostMapping("/overtime/{overtimeEntryId}/approve")
    @PreAuthorize("hasAnyAuthority('ATTENDANCE_WRITE','ATTENDANCE_REGULARIZATION_REVIEW')")
    public OvertimeEntryResponse approve(
            @PathVariable UUID overtimeEntryId,
            @Valid @RequestBody(required = false) OvertimeReviewRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return overtimeService.approve(overtimeEntryId, request, principal);
    }

    @PostMapping("/overtime/{overtimeEntryId}/reject")
    @PreAuthorize("hasAnyAuthority('ATTENDANCE_WRITE','ATTENDANCE_REGULARIZATION_REVIEW')")
    public OvertimeEntryResponse reject(
            @PathVariable UUID overtimeEntryId,
            @Valid @RequestBody(required = false) OvertimeReviewRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return overtimeService.reject(overtimeEntryId, request, principal);
    }
}
