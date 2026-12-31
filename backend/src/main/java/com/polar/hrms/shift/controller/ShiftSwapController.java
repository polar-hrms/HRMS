package com.polar.hrms.shift.controller;

import com.polar.hrms.security.AuthenticatedUser;
import com.polar.hrms.shift.dto.ShiftSwapCreateRequest;
import com.polar.hrms.shift.dto.ShiftSwapResponse;
import com.polar.hrms.shift.dto.ShiftSwapReviewRequest;
import com.polar.hrms.shift.service.ShiftSwapService;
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
@RequestMapping("/api/v1/shifts/swap")
public class ShiftSwapController {

    private final ShiftSwapService swapService;

    public ShiftSwapController(ShiftSwapService swapService) {
        this.swapService = swapService;
    }

    @GetMapping
    @PreAuthorize("hasAnyAuthority('SHIFT_SWAP_CREATE', 'SHIFT_SWAP_REVIEW')")
    public List<ShiftSwapResponse> list(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) UUID employeeId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return swapService.list(status, employeeId, principal);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('SHIFT_SWAP_CREATE')")
    public ShiftSwapResponse create(
            @Valid @RequestBody ShiftSwapCreateRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return swapService.create(request, principal);
    }

    @PostMapping("/{swapRequestId}/accept")
    @PreAuthorize("hasAuthority('SHIFT_SWAP_CREATE')")
    public ShiftSwapResponse accept(
            @PathVariable UUID swapRequestId,
            @Valid @RequestBody(required = false) ShiftSwapReviewRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return swapService.recordConsent(swapRequestId, request, principal, true);
    }

    @PostMapping("/{swapRequestId}/decline")
    @PreAuthorize("hasAuthority('SHIFT_SWAP_CREATE')")
    public ShiftSwapResponse decline(
            @PathVariable UUID swapRequestId,
            @Valid @RequestBody(required = false) ShiftSwapReviewRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return swapService.recordConsent(swapRequestId, request, principal, false);
    }

    @PostMapping("/{swapRequestId}/approve")
    @PreAuthorize("hasAuthority('SHIFT_SWAP_REVIEW')")
    public ShiftSwapResponse approve(
            @PathVariable UUID swapRequestId,
            @Valid @RequestBody(required = false) ShiftSwapReviewRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return swapService.approve(swapRequestId, request, principal);
    }

    @PostMapping("/{swapRequestId}/reject")
    @PreAuthorize("hasAuthority('SHIFT_SWAP_REVIEW')")
    public ShiftSwapResponse reject(
            @PathVariable UUID swapRequestId,
            @Valid @RequestBody(required = false) ShiftSwapReviewRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return swapService.reject(swapRequestId, request, principal);
    }

    @PostMapping("/{swapRequestId}/cancel")
    @PreAuthorize("hasAuthority('SHIFT_SWAP_CREATE')")
    public ShiftSwapResponse cancel(
            @PathVariable UUID swapRequestId,
            @Valid @RequestBody(required = false) ShiftSwapReviewRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return swapService.cancel(swapRequestId, request, principal);
    }
}
