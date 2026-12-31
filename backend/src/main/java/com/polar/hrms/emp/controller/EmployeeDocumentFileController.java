package com.polar.hrms.emp.controller;

import com.polar.hrms.emp.dto.EmployeeDocumentFileResponse;
import com.polar.hrms.emp.service.EmployeeDocumentFileService;
import com.polar.hrms.security.AuthenticatedUser;
import org.springframework.http.ContentDisposition;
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
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/employees/{employeeId}/documents/{documentId}/file")
public class EmployeeDocumentFileController {

    private static final String READ_AUTHORITIES =
            "hasAnyAuthority('EMPLOYEE_READ','EMPLOYEE_READ_SELF','EMPLOYEE_READ_TEAM')";

    private final EmployeeDocumentFileService fileService;

    public EmployeeDocumentFileController(EmployeeDocumentFileService fileService) {
        this.fileService = fileService;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('EMPLOYEE_WRITE')")
    public EmployeeDocumentFileResponse upload(
            @PathVariable UUID employeeId,
            @PathVariable UUID documentId,
            @RequestPart("file") MultipartFile file,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return fileService.upload(employeeId, documentId, file, principal);
    }

    @GetMapping
    @PreAuthorize(READ_AUTHORITIES)
    public ResponseEntity<byte[]> download(
            @PathVariable UUID employeeId,
            @PathVariable UUID documentId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        EmployeeDocumentFileService.Download download =
                fileService.download(employeeId, documentId, principal);
        MediaType mediaType;
        try {
            mediaType = MediaType.parseMediaType(download.contentType());
        } catch (RuntimeException exception) {
            mediaType = MediaType.APPLICATION_OCTET_STREAM;
        }
        return ResponseEntity.ok()
                .contentType(mediaType)
                .contentLength(download.bytes().length)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment()
                                .filename(download.filename(), StandardCharsets.UTF_8)
                                .build()
                                .toString())
                .header("X-Content-Type-Options", "nosniff")
                .body(download.bytes());
    }

    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAuthority('EMPLOYEE_WRITE')")
    public void delete(
            @PathVariable UUID employeeId,
            @PathVariable UUID documentId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        fileService.delete(employeeId, documentId, principal);
    }
}
