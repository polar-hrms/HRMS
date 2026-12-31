package com.polar.hrms.org.controller;

import com.polar.hrms.common.dto.PageResponse;
import com.polar.hrms.common.sort.AllowedSort;
import com.polar.hrms.org.dto.OrgDepthDtos.PositionIncumbentRequest;
import com.polar.hrms.org.dto.OrgDepthDtos.PositionRequest;
import com.polar.hrms.org.dto.OrgDepthDtos.PositionResponse;
import com.polar.hrms.org.service.PositionService;
import com.polar.hrms.security.AuthenticatedUser;
import jakarta.validation.Valid;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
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

import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/org/positions")
public class PositionController {

    private static final int MAX_PAGE_SIZE = 100;
    private static final Map<String, String> SORTABLE_FIELDS = Map.of(
            "title", "positionTitle",
            "code", "positionCode",
            "status", "status");

    private final PositionService positionService;

    public PositionController(PositionService positionService) {
        this.positionService = positionService;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('ORG_POSITION_READ')")
    public PageResponse<PositionResponse> list(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) UUID departmentId,
            @RequestParam(required = false) String sort,
            @RequestParam(required = false) String direction,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return positionService.list(principal, q, status, departmentId, PageRequest.of(
                Math.max(page, 0),
                Math.min(Math.max(size, 1), MAX_PAGE_SIZE),
                AllowedSort.resolve(sort, direction, SORTABLE_FIELDS,
                        Sort.by(Sort.Direction.ASC, "positionTitle"))));
    }

    @GetMapping("/{positionId}")
    @PreAuthorize("hasAuthority('ORG_POSITION_READ')")
    public PositionResponse get(@PathVariable UUID positionId,
                                @AuthenticationPrincipal AuthenticatedUser principal) {
        return positionService.get(positionId, principal);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('ORG_POSITION_WRITE')")
    public PositionResponse create(@Valid @RequestBody PositionRequest request,
                                   @AuthenticationPrincipal AuthenticatedUser principal) {
        return positionService.create(request, principal);
    }

    @PutMapping("/{positionId}")
    @PreAuthorize("hasAuthority('ORG_POSITION_WRITE')")
    public PositionResponse update(@PathVariable UUID positionId,
                                   @Valid @RequestBody PositionRequest request,
                                   @AuthenticationPrincipal AuthenticatedUser principal) {
        return positionService.update(positionId, request, principal);
    }

    @PutMapping("/{positionId}/incumbent")
    @PreAuthorize("hasAuthority('ORG_POSITION_WRITE')")
    public PositionResponse assignIncumbent(@PathVariable UUID positionId,
                                            @RequestBody PositionIncumbentRequest request,
                                            @AuthenticationPrincipal AuthenticatedUser principal) {
        return positionService.assignIncumbent(positionId, request, principal);
    }

    @DeleteMapping("/{positionId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAuthority('ORG_POSITION_WRITE')")
    public void delete(@PathVariable UUID positionId,
                       @AuthenticationPrincipal AuthenticatedUser principal) {
        positionService.delete(positionId, principal);
    }
}
