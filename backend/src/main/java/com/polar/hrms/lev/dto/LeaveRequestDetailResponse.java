package com.polar.hrms.lev.dto;

import java.util.List;

public record LeaveRequestDetailResponse(
        LeaveRequestResponse request,
        List<LeaveApprovalResponse> approvals) {
}
