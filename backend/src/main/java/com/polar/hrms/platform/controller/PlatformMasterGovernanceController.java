package com.polar.hrms.platform.controller;

import com.polar.hrms.security.PlatformRoles;
import com.polar.hrms.platform.service.PlatformMasterGovernanceService;
import com.polar.hrms.security.AuthenticatedUser;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/platform/masters")
@PreAuthorize(PlatformRoles.HAS_ANY_PLATFORM_ROLE)
public class PlatformMasterGovernanceController {

    private final PlatformMasterGovernanceService governanceService;

    public PlatformMasterGovernanceController(PlatformMasterGovernanceService governanceService) {
        this.governanceService = governanceService;
    }

    public record DeactivateMasterRequest(UUID id) {
    }

    public record ImportMasterRequest(List<Map<String, Object>> rows, Boolean dryRun) {
    }

    @PostMapping("/{master}/deactivate")
    public Map<String, Object> deactivate(
            @PathVariable String master,
            @RequestBody DeactivateMasterRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        if (request == null || request.id() == null) {
            throw new com.polar.hrms.exception.BusinessException(
                    org.springframework.http.HttpStatus.BAD_REQUEST,
                    "VALIDATION_ERROR", "id is required");
        }
        return governanceService.deactivate(master, request.id(), principal.userId());
    }

    @PostMapping("/{master}/import")
    public Map<String, Object> importRows(
            @PathVariable String master,
            @RequestBody ImportMasterRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return governanceService.importRows(
                master,
                request == null ? List.of() : request.rows(),
                request != null && Boolean.TRUE.equals(request.dryRun()),
                principal.userId());
    }
}
