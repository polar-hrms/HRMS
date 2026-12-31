package com.polar.hrms.emp.controller;

import com.polar.hrms.emp.dto.EmployeeHistoryResponse;
import com.polar.hrms.emp.service.EmployeeHistoryService;
import com.polar.hrms.security.AuthenticatedUser;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/employees/{employeeId}/history")
public class EmployeeHistoryController {

    private static final String READ_AUTHORITIES =
            "hasAnyAuthority('EMPLOYEE_READ','EMPLOYEE_READ_SELF','EMPLOYEE_READ_TEAM')";

    private final EmployeeHistoryService employeeHistoryService;

    public EmployeeHistoryController(EmployeeHistoryService employeeHistoryService) {
        this.employeeHistoryService = employeeHistoryService;
    }

    @GetMapping
    @PreAuthorize(READ_AUTHORITIES)
    public List<EmployeeHistoryResponse> list(
            @PathVariable UUID employeeId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return employeeHistoryService.list(employeeId, principal);
    }
}
