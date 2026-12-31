package com.polar.hrms.emp.controller;

import com.polar.hrms.emp.dto.EmpProfileDtos.LifecycleEventRequest;
import com.polar.hrms.emp.dto.EmpProfileDtos.LifecycleEventResponse;
import com.polar.hrms.emp.dto.EmpProfileDtos.ProbationReviewRequest;
import com.polar.hrms.emp.service.EmployeeLifecycleService;
import com.polar.hrms.security.AuthenticatedUser;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/employees/{employeeId}")
public class EmployeeLifecycleController {

    private final EmployeeLifecycleService lifecycleService;

    public EmployeeLifecycleController(EmployeeLifecycleService lifecycleService) {
        this.lifecycleService = lifecycleService;
    }

    @GetMapping("/lifecycle-events")
    @PreAuthorize("hasAnyAuthority('EMPLOYEE_LIFECYCLE_READ','EMPLOYEE_READ',"
            + "'EMPLOYEE_READ_SELF','EMPLOYEE_READ_TEAM','EMPLOYEE_WRITE')")
    public List<LifecycleEventResponse> list(@PathVariable UUID employeeId,
                                             @AuthenticationPrincipal AuthenticatedUser principal) {
        return lifecycleService.list(employeeId, principal);
    }

    @PostMapping("/lifecycle-events")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('EMPLOYEE_WRITE')")
    public LifecycleEventResponse record(@PathVariable UUID employeeId,
                                         @Valid @RequestBody LifecycleEventRequest request,
                                         @AuthenticationPrincipal AuthenticatedUser principal) {
        return lifecycleService.record(employeeId, request, principal);
    }

    @PostMapping("/probation-review")
    @PreAuthorize("hasAuthority('EMPLOYEE_WRITE')")
    public LifecycleEventResponse probationReview(
            @PathVariable UUID employeeId,
            @Valid @RequestBody(required = false) ProbationReviewRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return lifecycleService.probationReview(employeeId,
                request == null ? new ProbationReviewRequest(null, null) : request,
                principal);
    }
}
