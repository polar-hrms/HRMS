package com.polar.hrms.lev.mapper;

import com.polar.hrms.emp.entity.Employee;
import com.polar.hrms.lev.dto.LeaveApprovalResponse;
import com.polar.hrms.lev.dto.LeaveBalanceResponse;
import com.polar.hrms.lev.dto.LeaveLedgerResponse;
import com.polar.hrms.lev.dto.LeavePolicyResponse;
import com.polar.hrms.lev.dto.LeaveRequestResponse;
import com.polar.hrms.lev.dto.LeaveTypeResponse;
import com.polar.hrms.lev.entity.LeaveApproval;
import com.polar.hrms.lev.entity.LeaveBalance;
import com.polar.hrms.lev.entity.LeaveLedger;
import com.polar.hrms.lev.entity.LeavePolicy;
import com.polar.hrms.lev.entity.LeaveRequest;
import com.polar.hrms.lev.entity.LeaveType;

public final class LeaveMapper {

    private LeaveMapper() {
    }

    public static LeaveTypeResponse toResponse(LeaveType type) {
        return new LeaveTypeResponse(
                type.getLeaveTypeId(),
                type.getLeaveTypeCode(),
                type.getLeaveTypeName(),
                type.isPaid(),
                type.getDescription(),
                type.isActive(),
                type.getCreatedAt(),
                type.getUpdatedAt());
    }

    public static LeavePolicyResponse toResponse(LeavePolicy policy, LeaveType type) {
        return toResponse(policy, type, null, null);
    }

    public static LeavePolicyResponse toResponse(
            LeavePolicy policy,
            LeaveType type,
            String leaveCategoryCode,
            String leaveCategoryName) {
        return new LeavePolicyResponse(
                policy.getLeavePolicyId(),
                policy.getLeaveTypeId(),
                type == null ? null : type.getLeaveTypeCode(),
                type == null ? null : type.getLeaveTypeName(),
                policy.getLeaveCategoryId(),
                leaveCategoryCode,
                leaveCategoryName,
                policy.getAnnualEntitlementDays(),
                policy.getAccrualFrequency(),
                policy.isCarryForwardEnabled(),
                policy.getMaxCarryForwardDays(),
                policy.getMaxConsecutiveDays(),
                policy.isHalfDayAllowed(),
                policy.isAllowsNegativeBalance(),
                policy.isRequiresManagerApproval(),
                policy.isRequiresHrFinalApproval(),
                policy.getApplicableWorkLocationId(),
                policy.getEffectiveFrom(),
                policy.getEffectiveTo(),
                policy.isActive(),
                policy.getCreatedAt(),
                policy.getUpdatedAt(),
                policy.getApplicableEmployeeCategoryId(),
                policy.getApplicableEstablishmentTypeId(),
                policy.getApplicableState(),
                policy.isSandwichRuleEnabled());
    }

    public static LeaveRequestResponse toResponse(
            LeaveRequest request, Employee employee, LeaveType type) {
        return toResponse(request, employee, type, null, null, false, null);
    }

    public static LeaveRequestResponse toResponse(
            LeaveRequest request,
            Employee employee,
            LeaveType type,
            String currentStageName,
            String currentApproverName,
            boolean canReview) {
        return toResponse(request, employee, type, currentStageName, currentApproverName,
                canReview, null);
    }

    public static LeaveRequestResponse toResponse(
            LeaveRequest request,
            Employee employee,
            LeaveType type,
            String currentStageName,
            String currentApproverName,
            boolean canReview,
            Integer workflowVersion) {
        return new LeaveRequestResponse(
                request.getLeaveRequestId(),
                request.getEmployeeId(),
                employee == null ? null : employee.getEmployeeCode(),
                employeeName(employee),
                request.getLeaveTypeId(),
                type == null ? null : type.getLeaveTypeCode(),
                type == null ? null : type.getLeaveTypeName(),
                type != null && type.isPaid(),
                request.getStartDate(),
                request.getEndDate(),
                request.isHalfDay(),
                request.getHalfDaySide(),
                request.getTotalDays(),
                request.getRequestStatus(),
                request.getReason(),
                request.getAppliedAt(),
                request.getReviewedBy(),
                request.getReviewedAt(),
                request.getReviewRemarks(),
                request.getCancelledAt(),
                request.getCancelledBy(),
                request.getCancellationReason(),
                request.getCreatedAt(),
                request.getUpdatedAt(),
                request.getCurrentStageOrder(),
                currentStageName,
                currentApproverName,
                canReview,
                workflowVersion);
    }

    public static LeaveApprovalResponse toResponse(LeaveApproval approval) {
        return new LeaveApprovalResponse(
                approval.getLeaveApprovalId(),
                approval.getAction(),
                approval.getActedBy(),
                approval.getActedAt(),
                approval.getRemarks());
    }

    public static LeaveBalanceResponse toResponse(
            LeaveBalance balance, Employee employee, LeaveType type) {
        return new LeaveBalanceResponse(
                balance.getLeaveBalanceId(),
                balance.getEmployeeId(),
                employee == null ? null : employee.getEmployeeCode(),
                employeeName(employee),
                balance.getLeaveTypeId(),
                type == null ? null : type.getLeaveTypeCode(),
                type == null ? null : type.getLeaveTypeName(),
                balance.getBalanceYear(),
                balance.getOpeningDays(),
                balance.getAccruedDays(),
                balance.getUsedDays(),
                balance.getAdjustedDays(),
                balance.getCarriedForwardDays(),
                balance.getBalanceDays(),
                balance.getUpdatedAt());
    }

    public static LeaveLedgerResponse toResponse(LeaveLedger ledger) {
        return new LeaveLedgerResponse(
                ledger.getLeaveLedgerId(),
                ledger.getEmployeeId(),
                ledger.getLeaveTypeId(),
                ledger.getBalanceYear(),
                ledger.getEntryType(),
                ledger.getAmountDays(),
                ledger.getReferenceType(),
                ledger.getReferenceId(),
                ledger.getEffectiveDate(),
                ledger.getNotes(),
                ledger.getCreatedAt());
    }

    public static String employeeName(Employee employee) {
        if (employee == null) {
            return null;
        }
        StringBuilder name = new StringBuilder(employee.getFirstName());
        if (employee.getMiddleName() != null && !employee.getMiddleName().isBlank()) {
            name.append(' ').append(employee.getMiddleName());
        }
        name.append(' ').append(employee.getLastName());
        return name.toString().trim();
    }
}
