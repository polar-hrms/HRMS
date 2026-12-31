package com.polar.hrms.privacy.controller;

import com.polar.hrms.privacy.dto.PersonalDataExportDtos.PersonalDataExportDownload;
import com.polar.hrms.privacy.dto.PersonalDataExportDtos.PersonalDataExportListResponse;
import com.polar.hrms.privacy.dto.PersonalDataExportDtos.PersonalDataExportResponse;
import com.polar.hrms.privacy.service.PersonalDataExportService;
import com.polar.hrms.security.AuthenticatedUser;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
public class PersonalDataExportController {

    private final PersonalDataExportService exportService;

    public PersonalDataExportController(PersonalDataExportService exportService) {
        this.exportService = exportService;
    }

    @PostMapping("/me/data-export")
    @ResponseStatus(HttpStatus.CREATED)
    public PersonalDataExportResponse createSelfExport(
            @RequestParam(required = false) String format,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return exportService.createSelfExport(principal, format);
    }

    @GetMapping("/me/data-export")
    public PersonalDataExportListResponse listSelfExports(
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return exportService.listSelfExports(principal);
    }

    @GetMapping("/me/data-export/{requestId}")
    public PersonalDataExportResponse getSelfExport(
            @PathVariable UUID requestId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return exportService.getSelfExport(requestId, principal);
    }

    @GetMapping("/me/data-export/{requestId}/download")
    public ResponseEntity<byte[]> downloadSelfExport(
            @PathVariable UUID requestId,
            @RequestParam(required = false) String format,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return downloadResponse(exportService.downloadSelfExport(requestId, format, principal));
    }

    @PostMapping("/employees/{employeeId}/data-export")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('EMPLOYEE_READ')")
    public PersonalDataExportResponse createEmployeeExport(
            @PathVariable UUID employeeId,
            @RequestParam(required = false) String format,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return exportService.createEmployeeExport(employeeId, principal, format);
    }

    @GetMapping("/employees/{employeeId}/data-export")
    @PreAuthorize("hasAuthority('EMPLOYEE_READ')")
    public PersonalDataExportListResponse listEmployeeExports(
            @PathVariable UUID employeeId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return exportService.listEmployeeExports(employeeId, principal);
    }

    @GetMapping("/employees/{employeeId}/data-export/{requestId}")
    @PreAuthorize("hasAuthority('EMPLOYEE_READ')")
    public PersonalDataExportResponse getEmployeeExport(
            @PathVariable UUID employeeId,
            @PathVariable UUID requestId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return exportService.getEmployeeExport(employeeId, requestId, principal);
    }

    @GetMapping("/employees/{employeeId}/data-export/{requestId}/download")
    @PreAuthorize("hasAuthority('EMPLOYEE_READ')")
    public ResponseEntity<byte[]> downloadEmployeeExport(
            @PathVariable UUID employeeId,
            @PathVariable UUID requestId,
            @RequestParam(required = false) String format,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return downloadResponse(
                exportService.downloadEmployeeExport(employeeId, requestId, format, principal));
    }

    private ResponseEntity<byte[]> downloadResponse(PersonalDataExportDownload download) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.parseMediaType(download.contentType()));
        headers.setContentDisposition(
                ContentDisposition.attachment().filename(download.fileName()).build());
        headers.setContentLength(download.content().length);
        return new ResponseEntity<>(download.content(), headers, HttpStatus.OK);
    }
}
