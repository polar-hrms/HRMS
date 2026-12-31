package com.polar.hrms.att.controller;

import com.polar.hrms.att.dto.AttendancePeriodLockRequest;
import com.polar.hrms.att.dto.AttendancePeriodLockResponse;
import com.polar.hrms.att.service.AttendancePeriodLockService;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/attendance/period-locks")
public class AttendancePeriodLockController {

    private final AttendancePeriodLockService periodLockService;

    public AttendancePeriodLockController(AttendancePeriodLockService periodLockService) {
        this.periodLockService = periodLockService;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('ATTENDANCE_PERIOD_LOCK_WRITE')")
    public List<AttendancePeriodLockResponse> list(
            @RequestParam(required = false) Integer year,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return periodLockService.list(year, principal);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('ATTENDANCE_PERIOD_LOCK_WRITE')")
    public AttendancePeriodLockResponse lock(
            @Valid @RequestBody AttendancePeriodLockRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return periodLockService.lock(request, principal);
    }

    @PostMapping("/{periodLockId}/reopen")
    @PreAuthorize("hasAuthority('ATTENDANCE_PERIOD_LOCK_WRITE')")
    public AttendancePeriodLockResponse reopen(
            @PathVariable UUID periodLockId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return periodLockService.reopen(periodLockId, principal);
    }
}
