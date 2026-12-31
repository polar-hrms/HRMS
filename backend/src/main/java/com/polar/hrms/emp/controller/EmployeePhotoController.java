package com.polar.hrms.emp.controller;

import com.polar.hrms.emp.service.EmployeePhotoService;
import com.polar.hrms.security.AuthenticatedUser;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/employees/{employeeId}/photo")
public class EmployeePhotoController {

    private final EmployeePhotoService photoService;

    public EmployeePhotoController(EmployeePhotoService photoService) {
        this.photoService = photoService;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @org.springframework.web.bind.annotation.ResponseStatus(org.springframework.http.HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('EMPLOYEE_WRITE')")
    public EmployeePhotoService.PhotoResponse upload(
            @PathVariable UUID employeeId,
            @RequestParam("file") MultipartFile file,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return photoService.upload(employeeId, file, principal);
    }

    @GetMapping("/{fileId}")
    @PreAuthorize("""
            hasAnyAuthority(
                'EMPLOYEE_READ',
                'EMPLOYEE_READ_SELF',
                'EMPLOYEE_READ_TEAM')
            """)
    public ResponseEntity<byte[]> download(
            @PathVariable UUID employeeId,
            @PathVariable UUID fileId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        EmployeePhotoService.Download photo =
                photoService.download(employeeId, fileId, principal);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(photo.contentType()))
                .header(HttpHeaders.CACHE_CONTROL, "private, max-age=300")
                .header("X-Content-Type-Options", "nosniff")
                .body(photo.bytes());
    }
}
