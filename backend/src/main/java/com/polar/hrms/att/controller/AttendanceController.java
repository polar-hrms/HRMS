package com.polar.hrms.att.controller;

import com.polar.hrms.att.dto.AttendanceCheckInRequest;
import com.polar.hrms.att.dto.AttendanceCheckOutRequest;
import com.polar.hrms.att.dto.AttendanceCompanySummaryResponse;
import com.polar.hrms.att.dto.AttendanceCorrectionRequest;
import com.polar.hrms.att.dto.AttendanceHistoryResponse;
import com.polar.hrms.att.dto.AttendanceManualEntryRequest;
import com.polar.hrms.att.dto.AttendanceMusterResponse;
import com.polar.hrms.att.dto.AttendanceRecordResponse;
import com.polar.hrms.att.dto.AttendanceSummaryResponse;
import com.polar.hrms.att.dto.MyAttendanceResponse;
import com.polar.hrms.att.service.AttendanceMusterService;
import com.polar.hrms.att.service.AttendanceRecordService;
import com.polar.hrms.common.dto.PageResponse;
import com.polar.hrms.common.sort.AllowedSort;
import com.polar.hrms.security.AuthenticatedUser;
import com.polar.hrms.security.ClientIpResolver;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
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
@RequestMapping("/api/v1/attendance")
public class AttendanceController {

    private static final int MAX_PAGE_SIZE = 100;
    private static final Map<String, String> SORTABLE_FIELDS = Map.of(
            "date", "attendanceDate",
            "status", "attendanceStatus",
            "checkIn", "checkInAt",
            "checkOut", "checkOutAt",
            "employee", "employeeId");

    private final AttendanceRecordService recordService;
    private final AttendanceMusterService musterService;
    private final ClientIpResolver clientIpResolver;

    public AttendanceController(
            AttendanceRecordService recordService,
            AttendanceMusterService musterService,
            ClientIpResolver clientIpResolver) {
        this.recordService = recordService;
        this.musterService = musterService;
        this.clientIpResolver = clientIpResolver;
    }

    @PostMapping("/check-in")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('ATTENDANCE_CHECK_IN')")
    public AttendanceRecordResponse checkIn(
            @Valid @RequestBody AttendanceCheckInRequest request,
            HttpServletRequest httpRequest,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return recordService.checkIn(
                request, principal, clientIpResolver.resolve(httpRequest));
    }

    @PostMapping("/check-out")
    @PreAuthorize("hasAuthority('ATTENDANCE_CHECK_OUT')")
    public AttendanceRecordResponse checkOut(
            @Valid @RequestBody AttendanceCheckOutRequest request,
            HttpServletRequest httpRequest,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return recordService.checkOut(
                request, principal, clientIpResolver.resolve(httpRequest));
    }

    @GetMapping("/me")
    @PreAuthorize("hasAuthority('ATTENDANCE_SELF_READ')")
    public MyAttendanceResponse my(
            @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return recordService.my(from, to, principal);
    }

    @GetMapping("/summary")
    @PreAuthorize("""
            hasAnyAuthority(
                'ATTENDANCE_SELF_READ',
                'ATTENDANCE_READ',
                'ATTENDANCE_TEAM_READ')
            """)
    public AttendanceSummaryResponse summary(
            @RequestParam(required = false) UUID employeeId,
            @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return recordService.summary(employeeId, from, to, principal);
    }

    @GetMapping("/summary/company")
    @PreAuthorize("hasAuthority('ATTENDANCE_READ')")
    public AttendanceCompanySummaryResponse companySummary(
            @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return recordService.companySummary(from, to, principal);
    }

    @GetMapping
    @PreAuthorize("hasAnyAuthority('ATTENDANCE_READ', 'ATTENDANCE_TEAM_READ')")
    public PageResponse<AttendanceRecordResponse> list(
            @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to,
            @RequestParam(required = false) UUID employeeId,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String sort,
            @RequestParam(required = false) String direction,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return recordService.list(
                from,
                to,
                employeeId,
                status,
                PageRequest.of(
                        Math.max(page, 0),
                        Math.min(Math.max(size, 1), MAX_PAGE_SIZE),
                        AllowedSort.resolve(
                                sort,
                                direction,
                                SORTABLE_FIELDS,
                                Sort.by(Sort.Direction.DESC, "attendanceDate"))),
                principal);
    }

    @GetMapping("/muster")
    @PreAuthorize("hasAnyAuthority('ATTENDANCE_READ', 'ATTENDANCE_TEAM_READ')")
    public AttendanceMusterResponse muster(
            @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to,
            @RequestParam(required = false) UUID branchId,
            @RequestParam(required = false) UUID departmentId,
            @RequestParam(required = false) UUID workLocationId,
            @RequestParam(required = false) UUID shiftId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return musterService.muster(from, to, branchId, departmentId, workLocationId,
                shiftId, status, q, page, size, principal);
    }

    @GetMapping("/muster/export")
    @PreAuthorize("hasAnyAuthority('ATTENDANCE_READ', 'ATTENDANCE_TEAM_READ')")
    public ResponseEntity<byte[]> exportMuster(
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
        var file = musterService.export(from, to, branchId, departmentId,
                workLocationId, shiftId, status, q, format, principal);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(file.contentType()))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"" + file.filename() + "\"")
                .body(file.body());
    }

    @GetMapping("/{attendanceId}")
    @PreAuthorize("""
            hasAnyAuthority(
                'ATTENDANCE_SELF_READ',
                'ATTENDANCE_READ',
                'ATTENDANCE_TEAM_READ')
            """)
    public AttendanceRecordResponse get(
            @PathVariable UUID attendanceId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return recordService.get(attendanceId, principal);
    }

    @GetMapping("/{attendanceId}/history")
    @PreAuthorize("""
            hasAnyAuthority(
                'ATTENDANCE_SELF_READ',
                'ATTENDANCE_READ',
                'ATTENDANCE_TEAM_READ')
            """)
    public List<AttendanceHistoryResponse> history(
            @PathVariable UUID attendanceId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return recordService.history(attendanceId, principal);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('ATTENDANCE_WRITE')")
    public AttendanceRecordResponse manualEntry(
            @Valid @RequestBody AttendanceManualEntryRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return recordService.manualEntry(request, principal);
    }

    @PutMapping("/{attendanceId}")
    @PreAuthorize("hasAuthority('ATTENDANCE_WRITE')")
    public AttendanceRecordResponse correct(
            @PathVariable UUID attendanceId,
            @Valid @RequestBody AttendanceCorrectionRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return recordService.correct(attendanceId, request, principal);
    }
}
