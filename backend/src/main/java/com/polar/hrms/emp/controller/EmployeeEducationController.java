package com.polar.hrms.emp.controller;

import com.polar.hrms.emp.dto.EmpProfileDtos.EducationRequest;
import com.polar.hrms.emp.dto.EmpProfileDtos.EducationResponse;
import com.polar.hrms.emp.service.EmployeeEducationService;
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
@RequestMapping("/api/v1/employees/{employeeId}/education")
public class EmployeeEducationController {

    private final EmployeeEducationService educationService;

    public EmployeeEducationController(EmployeeEducationService educationService) {
        this.educationService = educationService;
    }

    @GetMapping
    @PreAuthorize("hasAnyAuthority('EMPLOYEE_READ','EMPLOYEE_READ_SELF',"
            + "'EMPLOYEE_READ_TEAM','EMPLOYEE_WRITE')")
    public List<EducationResponse> list(@PathVariable UUID employeeId,
                                        @AuthenticationPrincipal AuthenticatedUser principal) {
        return educationService.list(employeeId, principal);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('EMPLOYEE_WRITE')")
    public EducationResponse create(@PathVariable UUID employeeId,
                                    @Valid @RequestBody EducationRequest request,
                                    @AuthenticationPrincipal AuthenticatedUser principal) {
        return educationService.create(employeeId, request, principal);
    }

    @PutMapping("/{educationId}")
    @PreAuthorize("hasAuthority('EMPLOYEE_WRITE')")
    public EducationResponse update(@PathVariable UUID employeeId,
                                    @PathVariable UUID educationId,
                                    @Valid @RequestBody EducationRequest request,
                                    @AuthenticationPrincipal AuthenticatedUser principal) {
        return educationService.update(employeeId, educationId, request, principal);
    }

    @DeleteMapping("/{educationId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAuthority('EMPLOYEE_WRITE')")
    public void delete(@PathVariable UUID employeeId,
                       @PathVariable UUID educationId,
                       @AuthenticationPrincipal AuthenticatedUser principal) {
        educationService.delete(employeeId, educationId, principal);
    }
}
