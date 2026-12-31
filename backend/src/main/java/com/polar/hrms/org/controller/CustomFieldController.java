package com.polar.hrms.org.controller;

import com.polar.hrms.org.dto.CustomFieldDtos.CustomFieldRequest;
import com.polar.hrms.org.dto.CustomFieldDtos.CustomFieldResponse;
import com.polar.hrms.org.service.CustomFieldService;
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

/**
 * GAP-M3-03: tenant custom field definitions.
 */
@RestController
@RequestMapping("/api/v1/org/custom-fields")
public class CustomFieldController {

    private final CustomFieldService service;

    public CustomFieldController(CustomFieldService service) {
        this.service = service;
    }

    @GetMapping
    @PreAuthorize("""
            hasAnyAuthority(
                'ORG_PROFILE_READ',
                'ORG_PROFILE_WRITE',
                'TENANT_SETTINGS_MANAGE',
                'EMPLOYEE_READ',
                'EMPLOYEE_WRITE',
                'EMPLOYEE_READ_TEAM',
                'EMPLOYEE_READ_SELF')
            """)
    public List<CustomFieldResponse> list(@AuthenticationPrincipal AuthenticatedUser principal) {
        return service.list(principal);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyAuthority('ORG_PROFILE_WRITE','TENANT_SETTINGS_MANAGE')")
    public CustomFieldResponse create(
            @Valid @RequestBody CustomFieldRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return service.create(request, principal);
    }

    @PutMapping("/{customFieldId}")
    @PreAuthorize("hasAnyAuthority('ORG_PROFILE_WRITE','TENANT_SETTINGS_MANAGE')")
    public CustomFieldResponse update(
            @PathVariable UUID customFieldId,
            @Valid @RequestBody CustomFieldRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return service.update(customFieldId, request, principal);
    }

    @DeleteMapping("/{customFieldId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAnyAuthority('ORG_PROFILE_WRITE','TENANT_SETTINGS_MANAGE')")
    public void deactivate(
            @PathVariable UUID customFieldId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        service.deactivate(customFieldId, principal);
    }
}
