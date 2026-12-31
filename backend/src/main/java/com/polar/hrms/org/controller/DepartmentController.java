package com.polar.hrms.org.controller;

import com.polar.hrms.common.dto.PageResponse;
import com.polar.hrms.common.sort.AllowedSort;
import com.polar.hrms.org.dto.DepartmentRequest;
import com.polar.hrms.org.dto.DepartmentResponse;
import com.polar.hrms.org.dto.OrgStatusUpdateRequest;
import com.polar.hrms.org.service.DepartmentService;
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
@RequestMapping("/api/v1/org/departments")
public class DepartmentController {

    private static final int MAX_PAGE_SIZE = 100;
    private static final Map<String, String> SORTABLE_FIELDS = Map.of(
            "name", "departmentName",
            "code", "departmentCode");

    private final DepartmentService departmentService;

    public DepartmentController(DepartmentService departmentService) {
        this.departmentService = departmentService;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('ORG_DEPARTMENT_READ')")
    public PageResponse<DepartmentResponse> list(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String sort,
            @RequestParam(required = false) String direction,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return departmentService.list(
                principal,
                q,
                PageRequest.of(
                        Math.max(page, 0),
                        Math.min(Math.max(size, 1), MAX_PAGE_SIZE),
                        AllowedSort.resolve(
                                sort,
                                direction,
                                SORTABLE_FIELDS,
                                Sort.by(Sort.Direction.ASC, "departmentName"))));
    }

    @GetMapping("/{departmentId}")
    @PreAuthorize("hasAuthority('ORG_DEPARTMENT_READ')")
    public DepartmentResponse get(
            @PathVariable UUID departmentId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return departmentService.get(departmentId, principal);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('ORG_DEPARTMENT_WRITE')")
    public DepartmentResponse create(
            @Valid @RequestBody DepartmentRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return departmentService.create(request, principal);
    }

    @PutMapping("/{departmentId}")
    @PreAuthorize("hasAuthority('ORG_DEPARTMENT_WRITE')")
    public DepartmentResponse update(
            @PathVariable UUID departmentId,
            @Valid @RequestBody DepartmentRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return departmentService.update(departmentId, request, principal);
    }

    @PatchMapping("/{departmentId}/status")
    @PreAuthorize("hasAuthority('ORG_DEPARTMENT_WRITE')")
    public DepartmentResponse updateStatus(
            @PathVariable UUID departmentId,
            @Valid @RequestBody OrgStatusUpdateRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return departmentService.updateStatus(departmentId, request, principal);
    }

    @DeleteMapping("/{departmentId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAuthority('ORG_DEPARTMENT_WRITE')")
    public void delete(
            @PathVariable UUID departmentId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        departmentService.delete(departmentId, principal);
    }
}
