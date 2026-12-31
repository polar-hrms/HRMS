package com.polar.hrms.emp.controller;

import com.polar.hrms.emp.dto.EmpProfileDtos.EmployeeHierarchyResponse;
import com.polar.hrms.emp.service.EmployeeHierarchyService;
import com.polar.hrms.security.AuthenticatedUser;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/employees/{employeeId}/hierarchy")
public class EmployeeHierarchyController {

    private final EmployeeHierarchyService hierarchyService;

    public EmployeeHierarchyController(EmployeeHierarchyService hierarchyService) {
        this.hierarchyService = hierarchyService;
    }

    @GetMapping
    @PreAuthorize("hasAnyAuthority('EMPLOYEE_READ','EMPLOYEE_READ_TEAM',"
            + "'EMPLOYEE_READ_SELF')")
    public EmployeeHierarchyResponse hierarchy(
            @PathVariable UUID employeeId,
            @RequestParam(defaultValue = "3") int depth,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return hierarchyService.hierarchy(employeeId, depth, principal);
    }
}
