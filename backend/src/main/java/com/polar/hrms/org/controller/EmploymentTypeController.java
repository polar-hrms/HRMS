package com.polar.hrms.org.controller;

import com.polar.hrms.common.dto.PageResponse;
import com.polar.hrms.common.sort.AllowedSort;
import com.polar.hrms.org.dto.EmploymentTypeRequest;
import com.polar.hrms.org.dto.EmploymentTypeResponse;
import com.polar.hrms.org.dto.OrgStatusUpdateRequest;
import com.polar.hrms.org.service.EmploymentTypeService;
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
@RequestMapping("/api/v1/org/employment-types")
public class EmploymentTypeController {

    private static final int MAX_PAGE_SIZE = 100;
    private static final Map<String, String> SORTABLE_FIELDS = Map.of(
            "name", "employmentTypeName",
            "code", "employmentTypeCode");

    private final EmploymentTypeService employmentTypeService;

    public EmploymentTypeController(EmploymentTypeService employmentTypeService) {
        this.employmentTypeService = employmentTypeService;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('ORG_EMPLOYMENT_TYPE_READ')")
    public PageResponse<EmploymentTypeResponse> list(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String sort,
            @RequestParam(required = false) String direction,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return employmentTypeService.list(
                principal,
                q,
                PageRequest.of(
                        Math.max(page, 0),
                        Math.min(Math.max(size, 1), MAX_PAGE_SIZE),
                        AllowedSort.resolve(
                                sort,
                                direction,
                                SORTABLE_FIELDS,
                                Sort.by(Sort.Direction.ASC, "employmentTypeName"))));
    }

    @GetMapping("/{employmentTypeId}")
    @PreAuthorize("hasAuthority('ORG_EMPLOYMENT_TYPE_READ')")
    public EmploymentTypeResponse get(
            @PathVariable UUID employmentTypeId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return employmentTypeService.get(employmentTypeId, principal);
    }

    @PostMapping("/import-platform-defaults")
    @PreAuthorize("hasAuthority('ORG_EMPLOYMENT_TYPE_WRITE')")
    public Map<String, Integer> importPlatformDefaults(
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return employmentTypeService.importPlatformDefaults(principal);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('ORG_EMPLOYMENT_TYPE_WRITE')")
    public EmploymentTypeResponse create(
            @Valid @RequestBody EmploymentTypeRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return employmentTypeService.create(request, principal);
    }

    @PutMapping("/{employmentTypeId}")
    @PreAuthorize("hasAuthority('ORG_EMPLOYMENT_TYPE_WRITE')")
    public EmploymentTypeResponse update(
            @PathVariable UUID employmentTypeId,
            @Valid @RequestBody EmploymentTypeRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return employmentTypeService.update(employmentTypeId, request, principal);
    }

    @PatchMapping("/{employmentTypeId}/status")
    @PreAuthorize("hasAuthority('ORG_EMPLOYMENT_TYPE_WRITE')")
    public EmploymentTypeResponse updateStatus(
            @PathVariable UUID employmentTypeId,
            @Valid @RequestBody OrgStatusUpdateRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return employmentTypeService.updateStatus(employmentTypeId, request, principal);
    }

    @DeleteMapping("/{employmentTypeId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAuthority('ORG_EMPLOYMENT_TYPE_WRITE')")
    public void delete(
            @PathVariable UUID employmentTypeId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        employmentTypeService.delete(employmentTypeId, principal);
    }
}
