package com.polar.hrms.org.controller;

import com.polar.hrms.common.dto.PageResponse;
import com.polar.hrms.common.sort.AllowedSort;
import com.polar.hrms.org.dto.BranchRequest;
import com.polar.hrms.org.dto.BranchResponse;
import com.polar.hrms.org.dto.OrgStatusUpdateRequest;
import com.polar.hrms.org.service.BranchService;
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
@RequestMapping("/api/v1/org/branches")
public class BranchController {

    private static final int MAX_PAGE_SIZE = 100;
    private static final Map<String, String> SORTABLE_FIELDS = Map.of(
            "name", "branchName",
            "code", "branchCode",
            "city", "city");

    private final BranchService branchService;

    public BranchController(BranchService branchService) {
        this.branchService = branchService;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('ORG_BRANCH_READ')")
    public PageResponse<BranchResponse> list(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String sort,
            @RequestParam(required = false) String direction,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return branchService.list(
                principal,
                q,
                PageRequest.of(
                        Math.max(page, 0),
                        Math.min(Math.max(size, 1), MAX_PAGE_SIZE),
                        AllowedSort.resolve(
                                sort,
                                direction,
                                SORTABLE_FIELDS,
                                Sort.by(Sort.Direction.ASC, "branchName"))));
    }

    @GetMapping("/{branchId}")
    @PreAuthorize("hasAuthority('ORG_BRANCH_READ')")
    public BranchResponse get(
            @PathVariable UUID branchId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return branchService.get(branchId, principal);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('ORG_BRANCH_WRITE')")
    public BranchResponse create(
            @Valid @RequestBody BranchRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return branchService.create(request, principal);
    }

    @PutMapping("/{branchId}")
    @PreAuthorize("hasAuthority('ORG_BRANCH_WRITE')")
    public BranchResponse update(
            @PathVariable UUID branchId,
            @Valid @RequestBody BranchRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return branchService.update(branchId, request, principal);
    }

    @PatchMapping("/{branchId}/status")
    @PreAuthorize("hasAuthority('ORG_BRANCH_WRITE')")
    public BranchResponse updateStatus(
            @PathVariable UUID branchId,
            @Valid @RequestBody OrgStatusUpdateRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return branchService.updateStatus(branchId, request, principal);
    }

    @DeleteMapping("/{branchId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAuthority('ORG_BRANCH_WRITE')")
    public void delete(
            @PathVariable UUID branchId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        branchService.delete(branchId, principal);
    }
}
