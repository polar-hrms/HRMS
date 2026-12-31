package com.polar.hrms.att.controller;

import com.polar.hrms.att.dto.MissingPunchRegularizeRequest;
import com.polar.hrms.att.dto.MissingPunchResponse;
import com.polar.hrms.att.service.MissingPunchService;
import com.polar.hrms.security.AuthenticatedUser;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/attendance/missing-punches")
public class MissingPunchController {

    private final MissingPunchService missingPunchService;

    public MissingPunchController(MissingPunchService missingPunchService) {
        this.missingPunchService = missingPunchService;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('ATTENDANCE_READ')")
    public List<MissingPunchResponse> list(
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) UUID employeeId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return missingPunchService.list(from, to, status, employeeId, principal);
    }

    @PostMapping("/{missingPunchId}/regularize")
    @PreAuthorize("hasAuthority('ATTENDANCE_WRITE')")
    public MissingPunchResponse regularize(
            @PathVariable UUID missingPunchId,
            @Valid @RequestBody MissingPunchRegularizeRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return missingPunchService.regularize(missingPunchId, request, principal);
    }
}
