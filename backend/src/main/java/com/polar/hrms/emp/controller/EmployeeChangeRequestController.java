package com.polar.hrms.emp.controller;

import com.polar.hrms.emp.dto.EmployeeChangeRequestDtos.ChangeRequestCreate;
import com.polar.hrms.emp.dto.EmployeeChangeRequestDtos.ChangeRequestDecision;
import com.polar.hrms.emp.dto.EmployeeChangeRequestDtos.ChangeRequestResponse;
import com.polar.hrms.emp.service.EmployeeChangeRequestService;
import com.polar.hrms.security.AuthenticatedUser;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * GAP-M4-05: employee profile change request endpoints.
 */
@RestController
public class EmployeeChangeRequestController {

    private final EmployeeChangeRequestService service;

    public EmployeeChangeRequestController(EmployeeChangeRequestService service) {
        this.service = service;
    }

    @GetMapping("/api/v1/employees/{employeeId}/change-requests")
    @PreAuthorize("""
            hasAnyAuthority('EMPLOYEE_READ','EMPLOYEE_WRITE','EMPLOYEE_READ_SELF',
                'EMPLOYEE_READ_TEAM')
            """)
    public List<ChangeRequestResponse> listForEmployee(
            @PathVariable UUID employeeId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return service.listForEmployee(employeeId, principal);
    }

    @PostMapping("/api/v1/employees/{employeeId}/change-requests")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("""
            hasAnyAuthority('EMPLOYEE_READ','EMPLOYEE_WRITE','EMPLOYEE_READ_SELF',
                'EMPLOYEE_READ_TEAM')
            """)
    public ChangeRequestResponse create(
            @PathVariable UUID employeeId,
            @Valid @RequestBody ChangeRequestCreate request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return service.create(employeeId, request, principal);
    }

    @GetMapping("/api/v1/employee-change-requests")
    @PreAuthorize("hasAnyAuthority('EMPLOYEE_WRITE','EMPLOYEE_CHANGE_REQUEST_REVIEW')")
    public List<ChangeRequestResponse> queue(
            @RequestParam(required = false) String status,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return service.listQueue(status, principal);
    }

    @PostMapping("/api/v1/employee-change-requests/{requestId}/approve")
    @PreAuthorize("hasAnyAuthority('EMPLOYEE_WRITE','EMPLOYEE_CHANGE_REQUEST_REVIEW')")
    public ChangeRequestResponse approve(
            @PathVariable UUID requestId,
            @Valid @RequestBody(required = false) ChangeRequestDecision decision,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return service.approve(requestId, decision, principal);
    }

    @PostMapping("/api/v1/employee-change-requests/{requestId}/reject")
    @PreAuthorize("hasAnyAuthority('EMPLOYEE_WRITE','EMPLOYEE_CHANGE_REQUEST_REVIEW')")
    public ChangeRequestResponse reject(
            @PathVariable UUID requestId,
            @Valid @RequestBody(required = false) ChangeRequestDecision decision,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return service.reject(requestId, decision, principal);
    }

    @PostMapping("/api/v1/employee-change-requests/{requestId}/cancel")
    @PreAuthorize("""
            hasAnyAuthority('EMPLOYEE_READ','EMPLOYEE_WRITE','EMPLOYEE_READ_SELF',
                'EMPLOYEE_READ_TEAM','EMPLOYEE_CHANGE_REQUEST_REVIEW')
            """)
    public ChangeRequestResponse cancel(
            @PathVariable UUID requestId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return service.cancel(requestId, principal);
    }
}
