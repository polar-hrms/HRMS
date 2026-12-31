package com.polar.hrms.emp.controller;

import com.polar.hrms.emp.dto.EmpProfileDtos.StatutoryIdRequest;
import com.polar.hrms.emp.dto.EmpProfileDtos.StatutoryIdResponse;
import com.polar.hrms.emp.service.EmployeeStatutoryIdService;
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
@RequestMapping("/api/v1/employees/{employeeId}/statutory-ids")
public class EmployeeStatutoryIdController {

    private final EmployeeStatutoryIdService statutoryIdService;

    public EmployeeStatutoryIdController(EmployeeStatutoryIdService statutoryIdService) {
        this.statutoryIdService = statutoryIdService;
    }

    @GetMapping
    @PreAuthorize("hasAnyAuthority('EMPLOYEE_STATUTORY_READ','EMPLOYEE_READ',"
            + "'EMPLOYEE_READ_SELF','EMPLOYEE_READ_TEAM','EMPLOYEE_WRITE')")
    public List<StatutoryIdResponse> list(@PathVariable UUID employeeId,
                                          @AuthenticationPrincipal AuthenticatedUser principal) {
        return statutoryIdService.list(employeeId, principal);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('EMPLOYEE_WRITE')")
    public StatutoryIdResponse create(@PathVariable UUID employeeId,
                                      @Valid @RequestBody StatutoryIdRequest request,
                                      @AuthenticationPrincipal AuthenticatedUser principal) {
        return statutoryIdService.create(employeeId, request, principal);
    }

    @PutMapping("/{statutoryIdId}")
    @PreAuthorize("hasAuthority('EMPLOYEE_WRITE')")
    public StatutoryIdResponse update(@PathVariable UUID employeeId,
                                      @PathVariable UUID statutoryIdId,
                                      @Valid @RequestBody StatutoryIdRequest request,
                                      @AuthenticationPrincipal AuthenticatedUser principal) {
        return statutoryIdService.update(employeeId, statutoryIdId, request, principal);
    }

    @PostMapping("/{statutoryIdId}/verify")
    @PreAuthorize("hasAuthority('EMPLOYEE_STATUTORY_READ')")
    public StatutoryIdResponse verify(@PathVariable UUID employeeId,
                                      @PathVariable UUID statutoryIdId,
                                      @AuthenticationPrincipal AuthenticatedUser principal) {
        return statutoryIdService.verify(employeeId, statutoryIdId, principal);
    }

    @DeleteMapping("/{statutoryIdId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAuthority('EMPLOYEE_WRITE')")
    public void delete(@PathVariable UUID employeeId,
                       @PathVariable UUID statutoryIdId,
                       @AuthenticationPrincipal AuthenticatedUser principal) {
        statutoryIdService.delete(employeeId, statutoryIdId, principal);
    }
}
