package com.polar.hrms.emp.controller;

import com.polar.hrms.emp.dto.EmpProfileDtos.BankAccountRequest;
import com.polar.hrms.emp.dto.EmpProfileDtos.BankAccountResponse;
import com.polar.hrms.emp.service.EmployeeBankAccountService;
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
@RequestMapping("/api/v1/employees/{employeeId}/bank-accounts")
public class EmployeeBankAccountController {

    private final EmployeeBankAccountService bankAccountService;

    public EmployeeBankAccountController(EmployeeBankAccountService bankAccountService) {
        this.bankAccountService = bankAccountService;
    }

    @GetMapping
    @PreAuthorize("hasAnyAuthority('EMPLOYEE_BANK_READ','EMPLOYEE_READ',"
            + "'EMPLOYEE_READ_SELF','EMPLOYEE_READ_TEAM','EMPLOYEE_WRITE')")
    public List<BankAccountResponse> list(@PathVariable UUID employeeId,
                                          @AuthenticationPrincipal AuthenticatedUser principal) {
        return bankAccountService.list(employeeId, principal);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('EMPLOYEE_WRITE')")
    public BankAccountResponse create(@PathVariable UUID employeeId,
                                      @Valid @RequestBody BankAccountRequest request,
                                      @AuthenticationPrincipal AuthenticatedUser principal) {
        return bankAccountService.create(employeeId, request, principal);
    }

    @PutMapping("/{bankAccountId}")
    @PreAuthorize("hasAuthority('EMPLOYEE_WRITE')")
    public BankAccountResponse update(@PathVariable UUID employeeId,
                                      @PathVariable UUID bankAccountId,
                                      @Valid @RequestBody BankAccountRequest request,
                                      @AuthenticationPrincipal AuthenticatedUser principal) {
        return bankAccountService.update(employeeId, bankAccountId, request, principal);
    }

    @PostMapping("/{bankAccountId}/verify")
    @PreAuthorize("hasAuthority('EMPLOYEE_BANK_READ')")
    public BankAccountResponse verify(@PathVariable UUID employeeId,
                                      @PathVariable UUID bankAccountId,
                                      @AuthenticationPrincipal AuthenticatedUser principal) {
        return bankAccountService.verify(employeeId, bankAccountId, principal);
    }

    @DeleteMapping("/{bankAccountId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAuthority('EMPLOYEE_WRITE')")
    public void delete(@PathVariable UUID employeeId,
                       @PathVariable UUID bankAccountId,
                       @AuthenticationPrincipal AuthenticatedUser principal) {
        bankAccountService.delete(employeeId, bankAccountId, principal);
    }
}
