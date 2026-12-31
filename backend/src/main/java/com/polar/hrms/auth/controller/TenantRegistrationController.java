package com.polar.hrms.auth.controller;

import com.polar.hrms.auth.dto.TenantRegistrationRequest;
import com.polar.hrms.auth.dto.TenantRegistrationResponse;
import com.polar.hrms.tenant.dto.RegisteredTenantResponse;
import com.polar.hrms.tenant.service.TenantService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
public class TenantRegistrationController {

    private final TenantService tenantService;

    public TenantRegistrationController(TenantService tenantService) {
        this.tenantService = tenantService;
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public TenantRegistrationResponse register(@Valid @RequestBody TenantRegistrationRequest request) {
        RegisteredTenantResponse registered = tenantService.registerTenant(request.toCommand());
        return new TenantRegistrationResponse(
                registered.tenantId(),
                registered.slug(),
                registered.tenantAdminEmail(),
                registered.verificationEmailStatus());
    }
}
