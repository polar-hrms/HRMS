package com.polar.hrms.emp.controller;

import com.polar.hrms.emp.dto.EmployeeAddressRequest;
import com.polar.hrms.emp.dto.EmployeeAddressResponse;
import com.polar.hrms.emp.service.EmployeeAddressService;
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
@RequestMapping("/api/v1/employees/{employeeId}/addresses")
public class EmployeeAddressController {

    private static final String READ_AUTHORITIES =
            "hasAnyAuthority('EMPLOYEE_READ','EMPLOYEE_READ_SELF','EMPLOYEE_READ_TEAM')";

    private final EmployeeAddressService employeeAddressService;

    public EmployeeAddressController(EmployeeAddressService employeeAddressService) {
        this.employeeAddressService = employeeAddressService;
    }

    @GetMapping
    @PreAuthorize(READ_AUTHORITIES)
    public List<EmployeeAddressResponse> list(
            @PathVariable UUID employeeId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return employeeAddressService.list(employeeId, principal);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('EMPLOYEE_WRITE')")
    public EmployeeAddressResponse create(
            @PathVariable UUID employeeId,
            @Valid @RequestBody EmployeeAddressRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return employeeAddressService.create(employeeId, request, principal);
    }

    @PutMapping("/{addressId}")
    @PreAuthorize("hasAuthority('EMPLOYEE_WRITE')")
    public EmployeeAddressResponse update(
            @PathVariable UUID employeeId,
            @PathVariable UUID addressId,
            @Valid @RequestBody EmployeeAddressRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return employeeAddressService.update(employeeId, addressId, request, principal);
    }

    @DeleteMapping("/{addressId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAuthority('EMPLOYEE_WRITE')")
    public void delete(
            @PathVariable UUID employeeId,
            @PathVariable UUID addressId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        employeeAddressService.delete(employeeId, addressId, principal);
    }
}
