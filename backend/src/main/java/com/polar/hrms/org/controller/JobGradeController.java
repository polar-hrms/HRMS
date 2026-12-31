package com.polar.hrms.org.controller;

import com.polar.hrms.common.dto.PageResponse;
import com.polar.hrms.common.sort.AllowedSort;
import com.polar.hrms.org.dto.OrgDepthDtos.JobGradeRequest;
import com.polar.hrms.org.dto.OrgDepthDtos.JobGradeResponse;
import com.polar.hrms.org.dto.OrgStatusUpdateRequest;
import com.polar.hrms.org.service.JobGradeService;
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
@RequestMapping("/api/v1/org/job-grades")
public class JobGradeController {

    private static final int MAX_PAGE_SIZE = 100;
    private static final Map<String, String> SORTABLE_FIELDS = Map.of(
            "name", "gradeName",
            "code", "gradeCode",
            "level", "level");

    private final JobGradeService jobGradeService;

    public JobGradeController(JobGradeService jobGradeService) {
        this.jobGradeService = jobGradeService;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('ORG_JOB_GRADE_READ')")
    public PageResponse<JobGradeResponse> list(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String sort,
            @RequestParam(required = false) String direction,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return jobGradeService.list(principal, q, PageRequest.of(
                Math.max(page, 0),
                Math.min(Math.max(size, 1), MAX_PAGE_SIZE),
                AllowedSort.resolve(sort, direction, SORTABLE_FIELDS,
                        Sort.by(Sort.Direction.ASC, "level"))));
    }

    @GetMapping("/{jobGradeId}")
    @PreAuthorize("hasAuthority('ORG_JOB_GRADE_READ')")
    public JobGradeResponse get(@PathVariable UUID jobGradeId,
                                @AuthenticationPrincipal AuthenticatedUser principal) {
        return jobGradeService.get(jobGradeId, principal);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('ORG_JOB_GRADE_WRITE')")
    public JobGradeResponse create(@Valid @RequestBody JobGradeRequest request,
                                   @AuthenticationPrincipal AuthenticatedUser principal) {
        return jobGradeService.create(request, principal);
    }

    @PutMapping("/{jobGradeId}")
    @PreAuthorize("hasAuthority('ORG_JOB_GRADE_WRITE')")
    public JobGradeResponse update(@PathVariable UUID jobGradeId,
                                   @Valid @RequestBody JobGradeRequest request,
                                   @AuthenticationPrincipal AuthenticatedUser principal) {
        return jobGradeService.update(jobGradeId, request, principal);
    }

    @PatchMapping("/{jobGradeId}/status")
    @PreAuthorize("hasAuthority('ORG_JOB_GRADE_WRITE')")
    public JobGradeResponse updateStatus(@PathVariable UUID jobGradeId,
                                         @Valid @RequestBody OrgStatusUpdateRequest request,
                                         @AuthenticationPrincipal AuthenticatedUser principal) {
        return jobGradeService.updateStatus(jobGradeId, request, principal);
    }

    @DeleteMapping("/{jobGradeId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAuthority('ORG_JOB_GRADE_WRITE')")
    public void delete(@PathVariable UUID jobGradeId,
                       @AuthenticationPrincipal AuthenticatedUser principal) {
        jobGradeService.delete(jobGradeId, principal);
    }
}
