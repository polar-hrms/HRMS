package com.polar.hrms.platform.controller;

import com.polar.hrms.platform.dto.PlatformOperatorDtos.CreateOperatorRequest;
import com.polar.hrms.platform.dto.PlatformOperatorDtos.OperatorSummary;
import com.polar.hrms.platform.dto.PlatformOperatorDtos.ResetOperatorPasswordRequest;
import com.polar.hrms.platform.dto.PlatformOperatorDtos.UpdateOperatorRequest;
import com.polar.hrms.platform.service.PlatformOperatorService;
import com.polar.hrms.security.AuthenticatedUser;
import com.polar.hrms.security.PlatformRoles;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/** PADM-004: Owner-only management of named platform operators. */
@RestController
@RequestMapping("/api/v1/platform/operator-users")
@PreAuthorize(PlatformRoles.HAS_ANY_PLATFORM_ROLE)
public class PlatformOperatorController {

    private final PlatformOperatorService operatorService;

    public PlatformOperatorController(PlatformOperatorService operatorService) {
        this.operatorService = operatorService;
    }

    @GetMapping
    public List<OperatorSummary> list() {
        return operatorService.list();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public OperatorSummary create(
            @Valid @RequestBody CreateOperatorRequest request,
            @AuthenticationPrincipal AuthenticatedUser actor) {
        return operatorService.create(request, actor);
    }

    @PatchMapping("/{operatorId}")
    public OperatorSummary update(
            @PathVariable UUID operatorId,
            @Valid @RequestBody UpdateOperatorRequest request,
            @AuthenticationPrincipal AuthenticatedUser actor) {
        return operatorService.update(operatorId, request, actor);
    }

    @PostMapping("/{operatorId}/disable")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void disable(
            @PathVariable UUID operatorId,
            @AuthenticationPrincipal AuthenticatedUser actor) {
        operatorService.disable(operatorId, actor);
    }

    @PostMapping("/{operatorId}/enable")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void enable(
            @PathVariable UUID operatorId,
            @AuthenticationPrincipal AuthenticatedUser actor) {
        operatorService.enable(operatorId, actor);
    }

    @PostMapping("/{operatorId}/reset-password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void resetPassword(
            @PathVariable UUID operatorId,
            @Valid @RequestBody ResetOperatorPasswordRequest request,
            @AuthenticationPrincipal AuthenticatedUser actor) {
        operatorService.resetPassword(operatorId, request, actor);
    }

    @PostMapping("/{operatorId}/reset-mfa")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void resetMfa(
            @PathVariable UUID operatorId,
            @AuthenticationPrincipal AuthenticatedUser actor) {
        operatorService.resetMfa(operatorId, actor);
    }

    @PostMapping("/{operatorId}/unlock")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void unlock(
            @PathVariable UUID operatorId,
            @AuthenticationPrincipal AuthenticatedUser actor) {
        operatorService.unlock(operatorId, actor);
    }
}
