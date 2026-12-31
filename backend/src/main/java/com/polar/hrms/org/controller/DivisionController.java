package com.polar.hrms.org.controller;

import com.polar.hrms.common.dto.PageResponse;
import com.polar.hrms.common.sort.AllowedSort;
import com.polar.hrms.org.dto.OrgDepthDtos.DivisionRequest;
import com.polar.hrms.org.dto.OrgDepthDtos.DivisionResponse;
import com.polar.hrms.org.dto.OrgStatusUpdateRequest;
import com.polar.hrms.org.service.DivisionService;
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
@RequestMapping("/api/v1/org/divisions")
public class DivisionController {

    private static final int MAX_PAGE_SIZE = 100;
    private static final Map<String, String> SORTABLE_FIELDS = Map.of(
            "name", "divisionName",
            "code", "divisionCode");

    private final DivisionService divisionService;

    public DivisionController(DivisionService divisionService) {
        this.divisionService = divisionService;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('ORG_DIVISION_READ')")
    public PageResponse<DivisionResponse> list(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String sort,
            @RequestParam(required = false) String direction,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return divisionService.list(principal, q, PageRequest.of(
                Math.max(page, 0),
                Math.min(Math.max(size, 1), MAX_PAGE_SIZE),
                AllowedSort.resolve(sort, direction, SORTABLE_FIELDS,
                        Sort.by(Sort.Direction.ASC, "divisionName"))));
    }

    @GetMapping("/{divisionId}")
    @PreAuthorize("hasAuthority('ORG_DIVISION_READ')")
    public DivisionResponse get(@PathVariable UUID divisionId,
                                @AuthenticationPrincipal AuthenticatedUser principal) {
        return divisionService.get(divisionId, principal);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('ORG_DIVISION_WRITE')")
    public DivisionResponse create(@Valid @RequestBody DivisionRequest request,
                                   @AuthenticationPrincipal AuthenticatedUser principal) {
        return divisionService.create(request, principal);
    }

    @PutMapping("/{divisionId}")
    @PreAuthorize("hasAuthority('ORG_DIVISION_WRITE')")
    public DivisionResponse update(@PathVariable UUID divisionId,
                                   @Valid @RequestBody DivisionRequest request,
                                   @AuthenticationPrincipal AuthenticatedUser principal) {
        return divisionService.update(divisionId, request, principal);
    }

    @PatchMapping("/{divisionId}/status")
    @PreAuthorize("hasAuthority('ORG_DIVISION_WRITE')")
    public DivisionResponse updateStatus(@PathVariable UUID divisionId,
                                         @Valid @RequestBody OrgStatusUpdateRequest request,
                                         @AuthenticationPrincipal AuthenticatedUser principal) {
        return divisionService.updateStatus(divisionId, request, principal);
    }

    @DeleteMapping("/{divisionId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAuthority('ORG_DIVISION_WRITE')")
    public void delete(@PathVariable UUID divisionId,
                       @AuthenticationPrincipal AuthenticatedUser principal) {
        divisionService.delete(divisionId, principal);
    }
}
