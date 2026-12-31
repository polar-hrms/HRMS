package com.polar.hrms.lev.controller;

import com.polar.hrms.lev.dto.LeaveBalanceAdjustRequest;
import com.polar.hrms.lev.dto.LeaveBalanceInitializeRequest;
import com.polar.hrms.lev.dto.LeaveBalanceInitializeResponse;
import com.polar.hrms.lev.dto.LeaveBalanceResponse;
import com.polar.hrms.lev.dto.LeaveLedgerResponse;
import com.polar.hrms.lev.service.LeaveBalanceService;
import com.polar.hrms.security.AuthenticatedUser;
import jakarta.validation.Valid;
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
@RequestMapping("/api/v1/leave/balances")
public class LeaveBalanceController {

    private static final String READ_AUTHORITIES = """
            hasAnyAuthority(
                'LEAVE_BALANCE_SELF_READ',
                'LEAVE_BALANCE_READ',
                'LEAVE_BALANCE_READ_TEAM',
                'LEAVE_BALANCE_ADJUST',
                'LEAVE_BALANCE_INITIALIZE')
            """;

    private final LeaveBalanceService balanceService;

    public LeaveBalanceController(LeaveBalanceService balanceService) {
        this.balanceService = balanceService;
    }

    @GetMapping
    @PreAuthorize(READ_AUTHORITIES)
    public List<LeaveBalanceResponse> list(
            @RequestParam(required = false) Integer year,
            @RequestParam(required = false) UUID employeeId,
            @RequestParam(required = false) UUID leaveTypeId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return balanceService.list(
                year == null ? LocalDate.now().getYear() : year,
                employeeId,
                leaveTypeId,
                principal);
    }

    @GetMapping("/me")
    @PreAuthorize(READ_AUTHORITIES)
    public List<LeaveBalanceResponse> mine(
            @RequestParam(required = false) Integer year,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return balanceService.my(
                year == null ? LocalDate.now().getYear() : year, principal);
    }

    @GetMapping("/{leaveBalanceId}")
    @PreAuthorize(READ_AUTHORITIES)
    public LeaveBalanceResponse get(
            @PathVariable UUID leaveBalanceId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return balanceService.get(leaveBalanceId, principal);
    }

    @GetMapping("/{leaveBalanceId}/ledger")
    @PreAuthorize(READ_AUTHORITIES)
    public List<LeaveLedgerResponse> ledger(
            @PathVariable UUID leaveBalanceId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return balanceService.ledger(leaveBalanceId, principal);
    }

    @PostMapping("/initialize")
    @PreAuthorize("hasAuthority('LEAVE_BALANCE_INITIALIZE')")
    public LeaveBalanceInitializeResponse initialize(
            @Valid @RequestBody LeaveBalanceInitializeRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return balanceService.initialize(request.year(), principal);
    }

    @PostMapping("/{employeeId}/comp-off")
    @PreAuthorize("hasAuthority('LEAVE_BALANCE_ADJUST')")
    public LeaveBalanceResponse adjustCompOff(
            @PathVariable UUID employeeId,
            @Valid @RequestBody com.polar.hrms.lev.dto.CompOffAdjustRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return balanceService.adjustCompOff(employeeId, request, principal);
    }

    @PostMapping("/{leaveBalanceId}/adjust")
    @PreAuthorize("hasAuthority('LEAVE_BALANCE_ADJUST')")
    public LeaveBalanceResponse adjust(
            @PathVariable UUID leaveBalanceId,
            @Valid @RequestBody LeaveBalanceAdjustRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return balanceService.adjust(leaveBalanceId, request, principal);
    }
}
