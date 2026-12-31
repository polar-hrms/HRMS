package com.polar.hrms.emp.controller;

import com.polar.hrms.emp.dto.OnboardingDtos.OnboardingResponse;
import com.polar.hrms.emp.dto.OnboardingDtos.TaskCreateRequest;
import com.polar.hrms.emp.dto.OnboardingDtos.TaskResponse;
import com.polar.hrms.emp.dto.OnboardingDtos.TaskUpdateRequest;
import com.polar.hrms.emp.dto.OnboardingDtos.TemplateItemRequest;
import com.polar.hrms.emp.dto.OnboardingDtos.TemplateItemResponse;
import com.polar.hrms.emp.service.OnboardingService;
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
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * GAP-M4-04: onboarding template and employee checklist endpoints.
 */
@RestController
public class OnboardingController {

    private final OnboardingService service;

    public OnboardingController(OnboardingService service) {
        this.service = service;
    }

    @GetMapping("/api/v1/org/onboarding-template")
    @PreAuthorize("""
            hasAnyAuthority('EMPLOYEE_READ','EMPLOYEE_WRITE','TENANT_SETTINGS_MANAGE',
                'ORG_PROFILE_READ','ORG_PROFILE_WRITE')
            """)
    public List<TemplateItemResponse> listTemplate(
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return service.listTemplate(principal);
    }

    @PostMapping("/api/v1/org/onboarding-template/items")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyAuthority('EMPLOYEE_WRITE','TENANT_SETTINGS_MANAGE')")
    public TemplateItemResponse createItem(
            @Valid @RequestBody TemplateItemRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return service.createTemplateItem(request, principal);
    }

    @PutMapping("/api/v1/org/onboarding-template/items/{itemId}")
    @PreAuthorize("hasAnyAuthority('EMPLOYEE_WRITE','TENANT_SETTINGS_MANAGE')")
    public TemplateItemResponse updateItem(
            @PathVariable UUID itemId,
            @Valid @RequestBody TemplateItemRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return service.updateTemplateItem(itemId, request, principal);
    }

    @DeleteMapping("/api/v1/org/onboarding-template/items/{itemId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAnyAuthority('EMPLOYEE_WRITE','TENANT_SETTINGS_MANAGE')")
    public void deleteItem(
            @PathVariable UUID itemId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        service.deleteTemplateItem(itemId, principal);
    }

    @GetMapping("/api/v1/employees/{employeeId}/onboarding")
    @PreAuthorize("""
            hasAnyAuthority('EMPLOYEE_READ','EMPLOYEE_WRITE','EMPLOYEE_READ_SELF',
                'EMPLOYEE_READ_TEAM')
            """)
    public OnboardingResponse list(
            @PathVariable UUID employeeId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return service.list(employeeId, principal);
    }

    @PostMapping("/api/v1/employees/{employeeId}/onboarding/tasks")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyAuthority('EMPLOYEE_WRITE','TENANT_SETTINGS_MANAGE')")
    public TaskResponse addTask(
            @PathVariable UUID employeeId,
            @Valid @RequestBody TaskCreateRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return service.addTask(employeeId, request, principal);
    }

    @PutMapping("/api/v1/employees/{employeeId}/onboarding/tasks/{taskId}")
    @PreAuthorize("""
            hasAnyAuthority('EMPLOYEE_WRITE','EMPLOYEE_READ_SELF','EMPLOYEE_READ_TEAM',
                'EMPLOYEE_READ','TENANT_SETTINGS_MANAGE')
            """)
    public TaskResponse updateTask(
            @PathVariable UUID employeeId,
            @PathVariable UUID taskId,
            @Valid @RequestBody TaskUpdateRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return service.updateTask(employeeId, taskId, request, principal);
    }
}
