package com.polar.hrms.org.controller;

import com.polar.hrms.common.dto.PageResponse;
import com.polar.hrms.common.sort.AllowedSort;
import com.polar.hrms.org.dto.DesignationRequest;
import com.polar.hrms.org.dto.DesignationResponse;
import com.polar.hrms.org.dto.OrgStatusUpdateRequest;
import com.polar.hrms.org.service.DesignationService;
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
@RequestMapping("/api/v1/org/designations")
public class DesignationController {

    private static final int MAX_PAGE_SIZE = 100;
    private static final Map<String, String> SORTABLE_FIELDS = Map.of(
            "name", "designationName",
            "code", "designationCode");

    private final DesignationService designationService;

    public DesignationController(DesignationService designationService) {
        this.designationService = designationService;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('ORG_DESIGNATION_READ')")
    public PageResponse<DesignationResponse> list(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String sort,
            @RequestParam(required = false) String direction,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return designationService.list(
                principal,
                q,
                PageRequest.of(
                        Math.max(page, 0),
                        Math.min(Math.max(size, 1), MAX_PAGE_SIZE),
                        AllowedSort.resolve(
                                sort,
                                direction,
                                SORTABLE_FIELDS,
                                Sort.by(Sort.Direction.ASC, "designationName"))));
    }

    @GetMapping("/{designationId}")
    @PreAuthorize("hasAuthority('ORG_DESIGNATION_READ')")
    public DesignationResponse get(
            @PathVariable UUID designationId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return designationService.get(designationId, principal);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('ORG_DESIGNATION_WRITE')")
    public DesignationResponse create(
            @Valid @RequestBody DesignationRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return designationService.create(request, principal);
    }

    @PutMapping("/{designationId}")
    @PreAuthorize("hasAuthority('ORG_DESIGNATION_WRITE')")
    public DesignationResponse update(
            @PathVariable UUID designationId,
            @Valid @RequestBody DesignationRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return designationService.update(designationId, request, principal);
    }

    @PatchMapping("/{designationId}/status")
    @PreAuthorize("hasAuthority('ORG_DESIGNATION_WRITE')")
    public DesignationResponse updateStatus(
            @PathVariable UUID designationId,
            @Valid @RequestBody OrgStatusUpdateRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return designationService.updateStatus(designationId, request, principal);
    }

    @DeleteMapping("/{designationId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAuthority('ORG_DESIGNATION_WRITE')")
    public void delete(
            @PathVariable UUID designationId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        designationService.delete(designationId, principal);
    }
}
