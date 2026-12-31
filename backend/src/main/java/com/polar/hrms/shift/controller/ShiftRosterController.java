package com.polar.hrms.shift.controller;

import com.polar.hrms.security.AuthenticatedUser;
import com.polar.hrms.shift.dto.ShiftRosterDtos.BulkAssignRequest;
import com.polar.hrms.shift.dto.ShiftRosterDtos.BulkAssignResponse;
import com.polar.hrms.shift.dto.ShiftRosterDtos.RosterResponse;
import com.polar.hrms.shift.service.ShiftRosterService;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.UUID;

/**
 * GAP-M7-01: bulk shift assignment and roster grid.
 */
@RestController
@RequestMapping("/api/v1/shifts")
public class ShiftRosterController {

    private final ShiftRosterService rosterService;

    public ShiftRosterController(ShiftRosterService rosterService) {
        this.rosterService = rosterService;
    }

    @PostMapping("/assignments/bulk")
    @PreAuthorize("hasAuthority('SHIFT_ASSIGNMENT_WRITE')")
    public BulkAssignResponse bulkAssign(
            @Valid @RequestBody BulkAssignRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return rosterService.bulkAssign(request, principal);
    }

    @GetMapping("/roster")
    @PreAuthorize("hasAnyAuthority('SHIFT_ASSIGNMENT_READ','SHIFT_ROSTER_TEAM_READ')")
    public RosterResponse roster(
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) UUID employeeId,
            @RequestParam(required = false) UUID departmentId,
            @RequestParam(required = false) UUID workLocationId,
            @RequestParam(required = false) UUID teamId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return rosterService.roster(
                from, to, employeeId, departmentId, workLocationId, teamId, principal);
    }
}
