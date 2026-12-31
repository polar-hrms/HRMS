package com.polar.hrms.lev.controller;

import com.polar.hrms.lev.dto.LeaveTypeRequest;
import com.polar.hrms.lev.dto.LeaveTypeResponse;
import com.polar.hrms.lev.service.LeaveTypeService;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/leave/types")
public class LeaveTypeController {

    private final LeaveTypeService typeService;

    public LeaveTypeController(LeaveTypeService typeService) {
        this.typeService = typeService;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('LEAVE_TYPE_READ')")
    public List<LeaveTypeResponse> list(
            @RequestParam(defaultValue = "false") boolean activeOnly,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return typeService.list(activeOnly, principal);
    }

    @PostMapping("/import-platform-defaults")
    @PreAuthorize("hasAuthority('LEAVE_TYPE_WRITE')")
    public Map<String, Integer> importPlatformDefaults(
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return typeService.importPlatformDefaults(principal);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('LEAVE_TYPE_WRITE')")
    public LeaveTypeResponse create(
            @Valid @RequestBody LeaveTypeRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return typeService.create(request, principal);
    }

    @PutMapping("/{leaveTypeId}")
    @PreAuthorize("hasAuthority('LEAVE_TYPE_WRITE')")
    public LeaveTypeResponse update(
            @PathVariable UUID leaveTypeId,
            @Valid @RequestBody LeaveTypeRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return typeService.update(leaveTypeId, request, principal);
    }

    @DeleteMapping("/{leaveTypeId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAuthority('LEAVE_TYPE_WRITE')")
    public void delete(
            @PathVariable UUID leaveTypeId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        typeService.delete(leaveTypeId, principal);
    }
}
