package com.polar.hrms.emp.controller;

import com.polar.hrms.emp.dto.EmployeeContactRequest;
import com.polar.hrms.emp.dto.EmployeeContactResponse;
import com.polar.hrms.emp.service.EmployeeContactService;
import com.polar.hrms.security.AuthenticatedUser;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/employees/{employeeId}/contacts")
public class EmployeeContactController {

    private static final String READ_AUTHORITIES =
            "hasAnyAuthority('EMPLOYEE_READ','EMPLOYEE_READ_SELF','EMPLOYEE_READ_TEAM')";

    private final EmployeeContactService employeeContactService;

    public EmployeeContactController(EmployeeContactService employeeContactService) {
        this.employeeContactService = employeeContactService;
    }

    @GetMapping
    @PreAuthorize(READ_AUTHORITIES)
    public List<EmployeeContactResponse> list(
            @PathVariable UUID employeeId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return employeeContactService.list(employeeId, principal);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('EMPLOYEE_WRITE')")
    public EmployeeContactResponse create(
            @PathVariable UUID employeeId,
            @Valid @RequestBody EmployeeContactRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return employeeContactService.create(employeeId, request, principal);
    }

    @PutMapping("/{contactId}")
    @PreAuthorize("hasAuthority('EMPLOYEE_WRITE')")
    public EmployeeContactResponse update(
            @PathVariable UUID employeeId,
            @PathVariable UUID contactId,
            @Valid @RequestBody EmployeeContactRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return employeeContactService.update(employeeId, contactId, request, principal);
    }

    @DeleteMapping("/{contactId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAuthority('EMPLOYEE_WRITE')")
    public void delete(
            @PathVariable UUID employeeId,
            @PathVariable UUID contactId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        employeeContactService.delete(employeeId, contactId, principal);
    }
}
