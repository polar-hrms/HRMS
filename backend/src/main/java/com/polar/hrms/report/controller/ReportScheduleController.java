package com.polar.hrms.report.controller;

import com.polar.hrms.report.dto.ReportScheduleRequest;
import com.polar.hrms.report.dto.ReportScheduleResponse;
import com.polar.hrms.report.service.ScheduledReportService;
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
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * GAP-M9-03: CRUD and run-now endpoints for scheduled reports. Access is
 * limited to users allowed to trigger scheduler jobs (tenant administrators).
 */
@RestController
@RequestMapping("/api/v1/reports/schedules")
public class ReportScheduleController {

    private final ScheduledReportService service;

    public ReportScheduleController(ScheduledReportService service) {
        this.service = service;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('SCHEDULER_JOB_RUN')")
    public List<ReportScheduleResponse> list(
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return service.list(principal);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('SCHEDULER_JOB_RUN')")
    public ReportScheduleResponse create(
            @Valid @RequestBody ReportScheduleRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return service.create(request, principal);
    }

    @PutMapping("/{scheduleId}")
    @PreAuthorize("hasAuthority('SCHEDULER_JOB_RUN')")
    public ReportScheduleResponse update(
            @PathVariable UUID scheduleId,
            @Valid @RequestBody ReportScheduleRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return service.update(scheduleId, request, principal);
    }

    @DeleteMapping("/{scheduleId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAuthority('SCHEDULER_JOB_RUN')")
    public void delete(
            @PathVariable UUID scheduleId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        service.delete(scheduleId, principal);
    }

    @PostMapping("/{scheduleId}/run-now")
    @PreAuthorize("hasAuthority('SCHEDULER_JOB_RUN')")
    public ReportScheduleResponse runNow(
            @PathVariable UUID scheduleId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return service.runNow(scheduleId, principal);
    }
}
