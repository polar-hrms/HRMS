package com.polar.hrms.att.controller;

import com.polar.hrms.att.dto.AttendanceHolidayRequest;
import com.polar.hrms.att.dto.AttendanceHolidayResponse;
import com.polar.hrms.att.dto.OptionalHolidayDtos.OptionalHolidayListResponse;
import com.polar.hrms.att.service.AttendanceHolidayService;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/attendance/holidays")
public class AttendanceHolidayController {

    private final AttendanceHolidayService holidayService;

    public AttendanceHolidayController(AttendanceHolidayService holidayService) {
        this.holidayService = holidayService;
    }

    @GetMapping
    @PreAuthorize("""
            hasAnyAuthority(
                'ATTENDANCE_POLICY_READ',
                'ATTENDANCE_SELF_READ',
                'ATTENDANCE_READ',
                'ATTENDANCE_TEAM_READ')
            """)
    public List<AttendanceHolidayResponse> list(
            @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to,
            @RequestParam(required = false) UUID workLocationId,
            @RequestParam(required = false) UUID branchId,
            @RequestParam(required = false) UUID stateId,
            @RequestParam(required = false) String state,
            @RequestParam(required = false) UUID establishmentTypeId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return holidayService.list(
                from, to, workLocationId, branchId, stateId, state,
                establishmentTypeId, principal);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('ATTENDANCE_HOLIDAY_WRITE')")
    public AttendanceHolidayResponse create(
            @Valid @RequestBody AttendanceHolidayRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return holidayService.create(request, principal);
    }

    @PutMapping("/{holidayId}")
    @PreAuthorize("hasAuthority('ATTENDANCE_HOLIDAY_WRITE')")
    public AttendanceHolidayResponse update(
            @PathVariable UUID holidayId,
            @Valid @RequestBody AttendanceHolidayRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return holidayService.update(holidayId, request, principal);
    }

    @DeleteMapping("/{holidayId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAuthority('ATTENDANCE_HOLIDAY_WRITE')")
    public void delete(
            @PathVariable UUID holidayId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        holidayService.delete(holidayId, principal);
    }

    @GetMapping("/optional")
    @PreAuthorize("hasAuthority('ATTENDANCE_SELF_READ')")
    public OptionalHolidayListResponse optionalHolidays(
            @RequestParam(required = false) Integer year,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return holidayService.listOptional(year, principal);
    }

    @PostMapping("/{holidayId}/select")
    @PreAuthorize("hasAuthority('ATTENDANCE_SELF_READ')")
    public OptionalHolidayListResponse selectOptional(
            @PathVariable UUID holidayId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return holidayService.selectOptional(holidayId, principal);
    }

    @DeleteMapping("/{holidayId}/select")
    @PreAuthorize("hasAuthority('ATTENDANCE_SELF_READ')")
    public OptionalHolidayListResponse deselectOptional(
            @PathVariable UUID holidayId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return holidayService.deselectOptional(holidayId, principal);
    }
}
