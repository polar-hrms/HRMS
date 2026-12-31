package com.polar.hrms.report.controller;

import com.polar.hrms.report.dto.ReportResponse;
import com.polar.hrms.report.dto.ReportResponse.ReportCatalogueItem;
import com.polar.hrms.report.service.ReportService;
import com.polar.hrms.security.AuthenticatedUser;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/reports")
public class ReportController {

    private final ReportService reportService;

    public ReportController(ReportService reportService) {
        this.reportService = reportService;
    }

    @GetMapping
    @PreAuthorize("isAuthenticated()")
    public List<ReportCatalogueItem> catalogue(
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return reportService.catalogue(principal);
    }

    @GetMapping("/{code}")
    @PreAuthorize("isAuthenticated()")
    public ReportResponse view(
            @PathVariable String code,
            @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to,
            @RequestParam(required = false) UUID branchId,
            @RequestParam(required = false) UUID departmentId,
            @RequestParam(required = false) UUID workLocationId,
            @RequestParam(required = false) UUID shiftId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return reportService.view(code, from, to, branchId, departmentId,
                workLocationId, shiftId, status, q, page, size, principal);
    }

    @GetMapping("/{code}/export")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<byte[]> export(
            @PathVariable String code,
            @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to,
            @RequestParam(required = false) UUID branchId,
            @RequestParam(required = false) UUID departmentId,
            @RequestParam(required = false) UUID workLocationId,
            @RequestParam(required = false) UUID shiftId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "csv") String format,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        var file = reportService.export(code, from, to, branchId, departmentId,
                workLocationId, shiftId, status, q, format, principal);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(file.contentType()))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"" + file.filename() + "\"")
                .body(file.body());
    }
}
