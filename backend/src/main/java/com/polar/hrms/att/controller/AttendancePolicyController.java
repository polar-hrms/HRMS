package com.polar.hrms.att.controller;

import com.polar.hrms.att.dto.AttendancePolicyRequest;
import com.polar.hrms.att.dto.AttendancePolicyResponse;
import com.polar.hrms.att.service.AttendancePolicyService;
import com.polar.hrms.security.AuthenticatedUser;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/attendance/policies")
public class AttendancePolicyController {

    private final AttendancePolicyService policyService;

    public AttendancePolicyController(AttendancePolicyService policyService) {
        this.policyService = policyService;
    }

    @GetMapping("/current")
    @PreAuthorize("""
            hasAnyAuthority(
                'ATTENDANCE_POLICY_READ',
                'ATTENDANCE_SELF_READ',
                'ATTENDANCE_READ',
                'ATTENDANCE_TEAM_READ')
            """)
    public AttendancePolicyResponse current(
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return policyService.current(principal);
    }

    @PutMapping("/current")
    @PreAuthorize("hasAuthority('ATTENDANCE_POLICY_WRITE')")
    public AttendancePolicyResponse update(
            @Valid @RequestBody AttendancePolicyRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return policyService.update(request, principal);
    }
}
