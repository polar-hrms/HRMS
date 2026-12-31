package com.polar.hrms.org.controller;

import com.polar.hrms.common.dto.PageResponse;
import com.polar.hrms.common.sort.AllowedSort;
import com.polar.hrms.org.dto.OrgStatusUpdateRequest;
import com.polar.hrms.org.dto.WorkLocationRequest;
import com.polar.hrms.org.dto.WorkLocationResponse;
import com.polar.hrms.org.service.WorkLocationService;
import com.polar.hrms.security.AuthenticatedUser;
import jakarta.validation.Valid;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/org/work-locations")
public class WorkLocationController {

    private static final int MAX_PAGE_SIZE = 100;
    private static final Map<String, String> SORTABLE_FIELDS = Map.of(
            "name", "workLocationName",
            "code", "workLocationCode",
            "city", "city");

    private final WorkLocationService workLocationService;

    public WorkLocationController(WorkLocationService workLocationService) {
        this.workLocationService = workLocationService;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('ORG_WORK_LOCATION_READ')")
    public PageResponse<WorkLocationResponse> list(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) UUID branchId,
            @RequestParam(required = false) String sort,
            @RequestParam(required = false) String direction,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return workLocationService.list(
                principal,
                q,
                branchId,
                PageRequest.of(
                        Math.max(page, 0),
                        Math.min(Math.max(size, 1), MAX_PAGE_SIZE),
                        AllowedSort.resolve(
                                sort,
                                direction,
                                SORTABLE_FIELDS,
                                Sort.by(Sort.Direction.ASC, "workLocationName"))));
    }

    @GetMapping("/{workLocationId}")
    @PreAuthorize("hasAuthority('ORG_WORK_LOCATION_READ')")
    public WorkLocationResponse get(
            @PathVariable UUID workLocationId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return workLocationService.get(workLocationId, principal);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('ORG_WORK_LOCATION_WRITE')")
    public WorkLocationResponse create(
            @Valid @RequestBody WorkLocationRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return workLocationService.create(request, principal);
    }

    @PutMapping("/{workLocationId}")
    @PreAuthorize("hasAuthority('ORG_WORK_LOCATION_WRITE')")
    public WorkLocationResponse update(
            @PathVariable UUID workLocationId,
            @Valid @RequestBody WorkLocationRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return workLocationService.update(workLocationId, request, principal);
    }

    @PatchMapping("/{workLocationId}/status")
    @PreAuthorize("hasAuthority('ORG_WORK_LOCATION_WRITE')")
    public WorkLocationResponse updateStatus(
            @PathVariable UUID workLocationId,
            @Valid @RequestBody OrgStatusUpdateRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return workLocationService.updateStatus(workLocationId, request, principal);
    }

    @DeleteMapping("/{workLocationId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAuthority('ORG_WORK_LOCATION_WRITE')")
    public void delete(
            @PathVariable UUID workLocationId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        workLocationService.delete(workLocationId, principal);
    }
}
