package com.polar.hrms.shift.controller;

import com.polar.hrms.security.AuthenticatedUser;
import com.polar.hrms.shift.dto.ResolvedShiftResponse;
import com.polar.hrms.shift.dto.RotationAssignmentRequest;
import com.polar.hrms.shift.dto.RotationAssignmentResponse;
import com.polar.hrms.shift.dto.RotationPatternRequest;
import com.polar.hrms.shift.dto.RotationPatternResponse;
import com.polar.hrms.shift.service.ShiftRotationService;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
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

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/shifts")
public class ShiftRotationController {

    private final ShiftRotationService rotationService;

    public ShiftRotationController(ShiftRotationService rotationService) {
        this.rotationService = rotationService;
    }

    @GetMapping("/rotation-patterns")
    @PreAuthorize("hasAuthority('SHIFT_READ')")
    public List<RotationPatternResponse> listPatterns(
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return rotationService.listPatterns(principal);
    }

    @PostMapping("/rotation-patterns")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('SHIFT_WRITE')")
    public RotationPatternResponse createPattern(
            @Valid @RequestBody RotationPatternRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return rotationService.createPattern(request, principal);
    }

    @PutMapping("/rotation-patterns/{rotationPatternId}")
    @PreAuthorize("hasAuthority('SHIFT_WRITE')")
    public RotationPatternResponse updatePattern(
            @PathVariable UUID rotationPatternId,
            @Valid @RequestBody RotationPatternRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return rotationService.updatePattern(rotationPatternId, request, principal);
    }

    @DeleteMapping("/rotation-patterns/{rotationPatternId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAuthority('SHIFT_WRITE')")
    public void deletePattern(
            @PathVariable UUID rotationPatternId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        rotationService.deletePattern(rotationPatternId, principal);
    }

    @PostMapping("/rotation-assignments")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('SHIFT_ASSIGNMENT_WRITE')")
    public RotationAssignmentResponse assign(
            @Valid @RequestBody RotationAssignmentRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return rotationService.assign(request, principal);
    }

    @GetMapping("/rotation-assignments")
    @PreAuthorize("hasAuthority('SHIFT_ASSIGNMENT_READ')")
    public List<RotationAssignmentResponse> listAssignments(
            @RequestParam UUID employeeId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return rotationService.listAssignments(employeeId, principal);
    }

    @PatchMapping("/rotation-assignments/{rotationAssignmentId}/end")
    @PreAuthorize("hasAuthority('SHIFT_ASSIGNMENT_WRITE')")
    public RotationAssignmentResponse end(
            @PathVariable UUID rotationAssignmentId,
            @RequestBody Map<String, String> body,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        String value = body == null ? null : body.get("effectiveTo");
        LocalDate effectiveTo = value == null ? null : LocalDate.parse(value);
        return rotationService.end(rotationAssignmentId, effectiveTo, principal);
    }

    @GetMapping("/rotation-assignments/resolve")
    @PreAuthorize("hasAuthority('SHIFT_READ')")
    public ResolvedShiftResponse resolve(
            @RequestParam UUID employeeId,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return rotationService.resolve(employeeId, date, principal);
    }
}
