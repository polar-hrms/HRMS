package com.polar.hrms.emp.controller;

import com.polar.hrms.emp.dto.EmpProfileDtos.ClearanceItemRequest;
import com.polar.hrms.emp.dto.EmpProfileDtos.ClearanceItemResponse;
import com.polar.hrms.emp.dto.EmpProfileDtos.ExitRequest;
import com.polar.hrms.emp.dto.EmpProfileDtos.ExitResponse;
import com.polar.hrms.emp.service.EmployeeExitService;
import com.polar.hrms.security.AuthenticatedUser;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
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
@RequestMapping("/api/v1/employees/{employeeId}/exit")
public class EmployeeExitController {

    private final EmployeeExitService exitService;

    public EmployeeExitController(EmployeeExitService exitService) {
        this.exitService = exitService;
    }

    @GetMapping
    @PreAuthorize("hasAnyAuthority('EMPLOYEE_WRITE','EMPLOYEE_READ')")
    public ExitResponse get(@PathVariable UUID employeeId,
                            @AuthenticationPrincipal AuthenticatedUser principal) {
        return exitService.get(employeeId, principal);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('EMPLOYEE_WRITE')")
    public ExitResponse initiate(@PathVariable UUID employeeId,
                                 @Valid @RequestBody ExitRequest request,
                                 @AuthenticationPrincipal AuthenticatedUser principal) {
        return exitService.initiate(employeeId, request, principal);
    }

    @GetMapping("/clearance")
    @PreAuthorize("hasAnyAuthority('EMPLOYEE_WRITE','EMPLOYEE_READ')")
    public List<ClearanceItemResponse> clearance(
            @PathVariable UUID employeeId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return exitService.clearance(employeeId, principal);
    }

    @PostMapping("/complete")
    @PreAuthorize("hasAuthority('EMPLOYEE_WRITE')")
    public ExitResponse complete(@PathVariable UUID employeeId,
                                 @AuthenticationPrincipal AuthenticatedUser principal) {
        return exitService.complete(employeeId, principal);
    }

    @PutMapping("/clearance/{clearanceItemId}")
    @PreAuthorize("hasAuthority('EMPLOYEE_WRITE')")
    public ClearanceItemResponse updateClearance(
            @PathVariable UUID employeeId,
            @PathVariable UUID clearanceItemId,
            @Valid @RequestBody ClearanceItemRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return exitService.updateClearanceItem(
                employeeId, clearanceItemId, request, principal);
    }
}
