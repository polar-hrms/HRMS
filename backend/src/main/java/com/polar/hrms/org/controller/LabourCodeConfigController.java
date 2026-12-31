package com.polar.hrms.org.controller;

import com.polar.hrms.org.dto.LabourCodeDtos.EmployeeCategoryResponse;
import com.polar.hrms.org.dto.LabourCodeDtos.EstablishmentTypeResponse;
import com.polar.hrms.org.dto.LabourCodeDtos.MasterRequest;
import com.polar.hrms.org.service.LabourCodeConfigService;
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
@RequestMapping("/api/v1/org")
public class LabourCodeConfigController {

    private final LabourCodeConfigService service;

    public LabourCodeConfigController(LabourCodeConfigService service) {
        this.service = service;
    }

    @GetMapping("/employee-categories")
    @PreAuthorize("hasAnyAuthority('ORG_PROFILE_READ','ORG_BRANCH_READ','EMPLOYEE_READ','TENANT_SETTINGS_MANAGE')")
    public List<EmployeeCategoryResponse> listCategories(
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return service.listCategories(principal);
    }

    @PostMapping("/employee-categories")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyAuthority('ORG_PROFILE_WRITE','TENANT_SETTINGS_MANAGE')")
    public EmployeeCategoryResponse createCategory(
            @Valid @RequestBody MasterRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return service.createCategory(request, principal);
    }

    @PutMapping("/employee-categories/{categoryId}")
    @PreAuthorize("hasAnyAuthority('ORG_PROFILE_WRITE','TENANT_SETTINGS_MANAGE')")
    public EmployeeCategoryResponse updateCategory(
            @PathVariable UUID categoryId,
            @Valid @RequestBody MasterRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return service.updateCategory(categoryId, request, principal);
    }

    @GetMapping("/establishment-types")
    @PreAuthorize("hasAnyAuthority('ORG_PROFILE_READ','ORG_BRANCH_READ','EMPLOYEE_READ','TENANT_SETTINGS_MANAGE')")
    public List<EstablishmentTypeResponse> listEstablishmentTypes(
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return service.listEstablishmentTypes(principal);
    }

    @PostMapping("/establishment-types")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyAuthority('ORG_PROFILE_WRITE','TENANT_SETTINGS_MANAGE')")
    public EstablishmentTypeResponse createEstablishmentType(
            @Valid @RequestBody MasterRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return service.createEstablishmentType(request, principal);
    }

    @PutMapping("/establishment-types/{typeId}")
    @PreAuthorize("hasAnyAuthority('ORG_PROFILE_WRITE','TENANT_SETTINGS_MANAGE')")
    public EstablishmentTypeResponse updateEstablishmentType(
            @PathVariable UUID typeId,
            @Valid @RequestBody MasterRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return service.updateEstablishmentType(typeId, request, principal);
    }
}
