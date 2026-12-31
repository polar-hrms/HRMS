package com.polar.hrms.emp.controller;

import com.polar.hrms.emp.dto.EmpProfileDtos.FamilyRequest;
import com.polar.hrms.emp.dto.EmpProfileDtos.FamilyResponse;
import com.polar.hrms.emp.service.EmployeeFamilyService;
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
@RequestMapping("/api/v1/employees/{employeeId}/family")
public class EmployeeFamilyController {

    private final EmployeeFamilyService familyService;

    public EmployeeFamilyController(EmployeeFamilyService familyService) {
        this.familyService = familyService;
    }

    @GetMapping
    @PreAuthorize("hasAnyAuthority('EMPLOYEE_READ','EMPLOYEE_READ_SELF',"
            + "'EMPLOYEE_READ_TEAM','EMPLOYEE_WRITE','EMPLOYEE_FAMILY_READ')")
    public List<FamilyResponse> list(@PathVariable UUID employeeId,
                                     @AuthenticationPrincipal AuthenticatedUser principal) {
        return familyService.list(employeeId, principal);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('EMPLOYEE_WRITE')")
    public FamilyResponse create(@PathVariable UUID employeeId,
                                 @Valid @RequestBody FamilyRequest request,
                                 @AuthenticationPrincipal AuthenticatedUser principal) {
        return familyService.create(employeeId, request, principal);
    }

    @PutMapping("/{familyMemberId}")
    @PreAuthorize("hasAuthority('EMPLOYEE_WRITE')")
    public FamilyResponse update(@PathVariable UUID employeeId,
                                 @PathVariable UUID familyMemberId,
                                 @Valid @RequestBody FamilyRequest request,
                                 @AuthenticationPrincipal AuthenticatedUser principal) {
        return familyService.update(employeeId, familyMemberId, request, principal);
    }

    @DeleteMapping("/{familyMemberId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAuthority('EMPLOYEE_WRITE')")
    public void delete(@PathVariable UUID employeeId,
                       @PathVariable UUID familyMemberId,
                       @AuthenticationPrincipal AuthenticatedUser principal) {
        familyService.delete(employeeId, familyMemberId, principal);
    }
}
