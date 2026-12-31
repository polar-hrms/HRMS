package com.polar.hrms.tenant.controller;

import com.polar.hrms.security.AuthenticatedUser;
import com.polar.hrms.tenant.dto.TenantRolePermissionResponse;
import com.polar.hrms.tenant.dto.TenantRolePermissionsResponse;
import com.polar.hrms.tenant.dto.TenantRolePermissionsUpdateRequest;
import com.polar.hrms.tenant.dto.TenantRoleResponse;
import com.polar.hrms.tenant.dto.TenantRoleWriteRequest;
import com.polar.hrms.tenant.service.TenantRoleService;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Tenant RBAC catalogue plus GAP-M1-05 custom role and permission writes.
 */
@RestController
@RequestMapping("/api/v1/tenant/roles")
public class TenantRoleController {

    private final TenantRoleService tenantRoleService;

    public TenantRoleController(TenantRoleService tenantRoleService) {
        this.tenantRoleService = tenantRoleService;
    }

    @GetMapping
    @PreAuthorize("hasAnyAuthority('TENANT_SETTINGS_MANAGE','TENANT_USER_MANAGE')")
    public List<TenantRoleResponse> list(
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return tenantRoleService.list(principal);
    }

    @GetMapping("/permission-catalog")
    @PreAuthorize("hasAnyAuthority('TENANT_SETTINGS_MANAGE','TENANT_USER_MANAGE')")
    public List<TenantRolePermissionResponse> permissionCatalog(
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return tenantRoleService.permissionCatalog(principal);
    }

    @GetMapping("/{roleCode}/permissions")
    @PreAuthorize("hasAnyAuthority('TENANT_SETTINGS_MANAGE','TENANT_USER_MANAGE')")
    public TenantRolePermissionsResponse permissions(
            @PathVariable String roleCode,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return tenantRoleService.permissions(roleCode, principal);
    }

    @PostMapping
    @PreAuthorize("hasAuthority('TENANT_SETTINGS_MANAGE')")
    public TenantRolePermissionsResponse create(
            @Valid @RequestBody TenantRoleWriteRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return tenantRoleService.createRole(request, principal);
    }

    @PutMapping("/{roleCode}")
    @PreAuthorize("hasAuthority('TENANT_SETTINGS_MANAGE')")
    public TenantRolePermissionsResponse update(
            @PathVariable String roleCode,
            @Valid @RequestBody TenantRoleWriteRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return tenantRoleService.updateRole(roleCode, request, principal);
    }

    @PutMapping("/{roleCode}/permissions")
    @PreAuthorize("hasAuthority('TENANT_SETTINGS_MANAGE')")
    public TenantRolePermissionsResponse updatePermissions(
            @PathVariable String roleCode,
            @Valid @RequestBody TenantRolePermissionsUpdateRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return tenantRoleService.updatePermissions(roleCode, request, principal);
    }
}
