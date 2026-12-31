package com.polar.hrms.org.controller;

import com.polar.hrms.common.dto.PageResponse;
import com.polar.hrms.common.sort.AllowedSort;
import com.polar.hrms.org.dto.OrgDepthDtos.CostCenterRequest;
import com.polar.hrms.org.dto.OrgDepthDtos.CostCenterResponse;
import com.polar.hrms.org.dto.OrgStatusUpdateRequest;
import com.polar.hrms.org.service.CostCenterService;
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
@RequestMapping("/api/v1/org/cost-centers")
public class CostCenterController {

    private static final int MAX_PAGE_SIZE = 100;
    private static final Map<String, String> SORTABLE_FIELDS = Map.of(
            "name", "costCenterName",
            "code", "costCenterCode");

    private final CostCenterService costCenterService;

    public CostCenterController(CostCenterService costCenterService) {
        this.costCenterService = costCenterService;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('ORG_COST_CENTER_READ')")
    public PageResponse<CostCenterResponse> list(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String sort,
            @RequestParam(required = false) String direction,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return costCenterService.list(principal, q, PageRequest.of(
                Math.max(page, 0),
                Math.min(Math.max(size, 1), MAX_PAGE_SIZE),
                AllowedSort.resolve(sort, direction, SORTABLE_FIELDS,
                        Sort.by(Sort.Direction.ASC, "costCenterName"))));
    }

    @GetMapping("/{costCenterId}")
    @PreAuthorize("hasAuthority('ORG_COST_CENTER_READ')")
    public CostCenterResponse get(@PathVariable UUID costCenterId,
                                  @AuthenticationPrincipal AuthenticatedUser principal) {
        return costCenterService.get(costCenterId, principal);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('ORG_COST_CENTER_WRITE')")
    public CostCenterResponse create(@Valid @RequestBody CostCenterRequest request,
                                     @AuthenticationPrincipal AuthenticatedUser principal) {
        return costCenterService.create(request, principal);
    }

    @PutMapping("/{costCenterId}")
    @PreAuthorize("hasAuthority('ORG_COST_CENTER_WRITE')")
    public CostCenterResponse update(@PathVariable UUID costCenterId,
                                     @Valid @RequestBody CostCenterRequest request,
                                     @AuthenticationPrincipal AuthenticatedUser principal) {
        return costCenterService.update(costCenterId, request, principal);
    }

    @PatchMapping("/{costCenterId}/status")
    @PreAuthorize("hasAuthority('ORG_COST_CENTER_WRITE')")
    public CostCenterResponse updateStatus(@PathVariable UUID costCenterId,
                                           @Valid @RequestBody OrgStatusUpdateRequest request,
                                           @AuthenticationPrincipal AuthenticatedUser principal) {
        return costCenterService.updateStatus(costCenterId, request, principal);
    }

    @DeleteMapping("/{costCenterId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAuthority('ORG_COST_CENTER_WRITE')")
    public void delete(@PathVariable UUID costCenterId,
                       @AuthenticationPrincipal AuthenticatedUser principal) {
        costCenterService.delete(costCenterId, principal);
    }
}
