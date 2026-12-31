package com.polar.hrms.emp.controller;

import com.polar.hrms.emp.dto.LetterDtos.GenerateLetterRequest;
import com.polar.hrms.emp.dto.LetterDtos.LetterResponse;
import com.polar.hrms.emp.dto.LetterDtos.LetterTemplateRequest;
import com.polar.hrms.emp.dto.LetterDtos.LetterTemplateResponse;
import com.polar.hrms.emp.service.LetterService;
import com.polar.hrms.security.AuthenticatedUser;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * GAP-M4-06: letter template CRUD, generation, send and acknowledgement endpoints.
 */
@RestController
public class LetterController {

    private final LetterService service;

    public LetterController(LetterService service) {
        this.service = service;
    }

    @GetMapping("/api/v1/org/letter-templates")
    @PreAuthorize("""
            hasAnyAuthority('EMPLOYEE_READ','EMPLOYEE_WRITE','TENANT_SETTINGS_MANAGE')
            """)
    public List<LetterTemplateResponse> listTemplates(
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return service.listTemplates(principal);
    }

    @PostMapping("/api/v1/org/letter-templates")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('TENANT_SETTINGS_MANAGE')")
    public LetterTemplateResponse createTemplate(
            @Valid @RequestBody LetterTemplateRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return service.createTemplate(request, principal);
    }

    @PutMapping("/api/v1/org/letter-templates/{templateId}")
    @PreAuthorize("hasAuthority('TENANT_SETTINGS_MANAGE')")
    public LetterTemplateResponse updateTemplate(
            @PathVariable UUID templateId,
            @Valid @RequestBody LetterTemplateRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return service.updateTemplate(templateId, request, principal);
    }

    @DeleteMapping("/api/v1/org/letter-templates/{templateId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAuthority('TENANT_SETTINGS_MANAGE')")
    public void deleteTemplate(
            @PathVariable UUID templateId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        service.deleteTemplate(templateId, principal);
    }

    @GetMapping("/api/v1/employees/{employeeId}/letters")
    @PreAuthorize("""
            hasAnyAuthority('EMPLOYEE_READ','EMPLOYEE_WRITE','EMPLOYEE_READ_SELF',
                'EMPLOYEE_READ_TEAM')
            """)
    public List<LetterResponse> list(
            @PathVariable UUID employeeId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return service.listForEmployee(employeeId, principal);
    }

    @PostMapping("/api/v1/employees/{employeeId}/letters")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('EMPLOYEE_WRITE')")
    public LetterResponse generate(
            @PathVariable UUID employeeId,
            @Valid @RequestBody GenerateLetterRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return service.generate(employeeId, request, principal);
    }

    @PostMapping("/api/v1/employees/{employeeId}/letters/{letterId}/send")
    @PreAuthorize("hasAuthority('EMPLOYEE_WRITE')")
    public LetterResponse send(
            @PathVariable UUID employeeId,
            @PathVariable UUID letterId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return service.send(employeeId, letterId, principal);
    }

    @PostMapping("/api/v1/employees/{employeeId}/letters/{letterId}/acknowledge")
    @PreAuthorize("""
            hasAnyAuthority('EMPLOYEE_READ_SELF','EMPLOYEE_WRITE','EMPLOYEE_READ',
                'EMPLOYEE_READ_TEAM')
            """)
    public LetterResponse acknowledge(
            @PathVariable UUID employeeId,
            @PathVariable UUID letterId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return service.acknowledge(employeeId, letterId, principal);
    }

    @GetMapping("/api/v1/employees/{employeeId}/letters/{letterId}/file")
    @PreAuthorize("""
            hasAnyAuthority('EMPLOYEE_READ','EMPLOYEE_WRITE','EMPLOYEE_READ_SELF',
                'EMPLOYEE_READ_TEAM')
            """)
    public ResponseEntity<byte[]> download(
            @PathVariable UUID employeeId,
            @PathVariable UUID letterId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        LetterService.Download download = service.download(employeeId, letterId, principal);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"" + download.filename().replace("\"", "") + "\"")
                .contentType(MediaType.parseMediaType(download.contentType()))
                .body(download.bytes());
    }
}
