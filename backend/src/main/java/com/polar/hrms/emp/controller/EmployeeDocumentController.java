package com.polar.hrms.emp.controller;

import com.polar.hrms.emp.dto.EmployeeDocumentRequest;
import com.polar.hrms.emp.dto.EmployeeDocumentResponse;
import com.polar.hrms.emp.service.EmployeeDocumentService;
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
@RequestMapping("/api/v1/employees/{employeeId}/documents")
public class EmployeeDocumentController {

    private static final String READ_AUTHORITIES =
            "hasAnyAuthority('EMPLOYEE_READ','EMPLOYEE_READ_SELF','EMPLOYEE_READ_TEAM')";

    private final EmployeeDocumentService employeeDocumentService;

    public EmployeeDocumentController(EmployeeDocumentService employeeDocumentService) {
        this.employeeDocumentService = employeeDocumentService;
    }

    @GetMapping
    @PreAuthorize(READ_AUTHORITIES)
    public List<EmployeeDocumentResponse> list(
            @PathVariable UUID employeeId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return employeeDocumentService.list(employeeId, principal);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('EMPLOYEE_WRITE')")
    public EmployeeDocumentResponse create(
            @PathVariable UUID employeeId,
            @Valid @RequestBody EmployeeDocumentRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return employeeDocumentService.create(employeeId, request, principal);
    }

    @PutMapping("/{documentId}")
    @PreAuthorize("hasAuthority('EMPLOYEE_WRITE')")
    public EmployeeDocumentResponse update(
            @PathVariable UUID employeeId,
            @PathVariable UUID documentId,
            @Valid @RequestBody EmployeeDocumentRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return employeeDocumentService.update(employeeId, documentId, request, principal);
    }

    @DeleteMapping("/{documentId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAuthority('EMPLOYEE_WRITE')")
    public void delete(
            @PathVariable UUID employeeId,
            @PathVariable UUID documentId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        employeeDocumentService.delete(employeeId, documentId, principal);
    }
}
