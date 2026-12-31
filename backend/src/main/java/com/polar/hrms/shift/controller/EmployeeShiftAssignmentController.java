package com.polar.hrms.shift.controller;

import com.polar.hrms.security.AuthenticatedUser;
import com.polar.hrms.shift.dto.CurrentShiftResponse;
import com.polar.hrms.shift.dto.EndShiftAssignmentRequest;
import com.polar.hrms.shift.dto.ShiftAssignmentRequest;
import com.polar.hrms.shift.dto.ShiftAssignmentResponse;
import com.polar.hrms.shift.service.ShiftAssignmentService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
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
@RequestMapping("/api/v1/employees/{employeeId}/shift-assignments")
public class EmployeeShiftAssignmentController {

    private final ShiftAssignmentService assignmentService;

    public EmployeeShiftAssignmentController(ShiftAssignmentService assignmentService) {
        this.assignmentService = assignmentService;
    }

    @GetMapping
    @PreAuthorize("hasAnyAuthority('SHIFT_ASSIGNMENT_READ','SHIFT_SELF_READ')")
    public List<ShiftAssignmentResponse> list(
            @PathVariable UUID employeeId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return assignmentService.list(employeeId, principal);
    }

    @GetMapping("/current")
    @PreAuthorize("hasAnyAuthority('SHIFT_ASSIGNMENT_READ','SHIFT_SELF_READ')")
    public ResponseEntity<CurrentShiftResponse> current(
            @PathVariable UUID employeeId,
            @RequestParam(required = false) LocalDate asOf,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        CurrentShiftResponse current = assignmentService.current(employeeId, asOf, principal);
        return current == null
                ? ResponseEntity.noContent().build()
                : ResponseEntity.ok(current);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('SHIFT_ASSIGNMENT_WRITE')")
    public ShiftAssignmentResponse assign(
            @PathVariable UUID employeeId,
            @Valid @RequestBody ShiftAssignmentRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return assignmentService.assign(employeeId, request, principal);
    }

    @PatchMapping("/{assignmentId}/end")
    @PreAuthorize("hasAuthority('SHIFT_ASSIGNMENT_WRITE')")
    public ShiftAssignmentResponse end(
            @PathVariable UUID employeeId,
            @PathVariable UUID assignmentId,
            @Valid @RequestBody EndShiftAssignmentRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return assignmentService.end(employeeId, assignmentId, request, principal);
    }
}
