package com.polar.hrms.att.mapper;

import com.polar.hrms.att.dto.AttendanceHolidayResponse;
import com.polar.hrms.att.dto.AttendanceHistoryResponse;
import com.polar.hrms.att.dto.AttendancePeriodLockResponse;
import com.polar.hrms.att.dto.AttendancePolicyResponse;
import com.polar.hrms.att.dto.AttendanceRecordResponse;
import com.polar.hrms.att.dto.AttendanceRegularizationResponse;
import com.polar.hrms.att.entity.AttendanceHoliday;
import com.polar.hrms.att.entity.AttendanceHistory;
import com.polar.hrms.att.entity.AttendancePeriodLock;
import com.polar.hrms.att.entity.AttendancePolicy;
import com.polar.hrms.att.entity.AttendanceRecord;
import com.polar.hrms.att.entity.AttendanceRegularizationRequest;
import com.polar.hrms.emp.entity.Employee;

import java.util.List;

public final class AttendanceMapper {

    private AttendanceMapper() {
    }

    public static AttendanceRecordResponse toResponse(AttendanceRecord record, Employee employee) {
        return new AttendanceRecordResponse(
                record.getAttendanceId(),
                record.getEmployeeId(),
                employee == null ? null : employee.getEmployeeCode(),
                employeeName(employee),
                record.getAttendanceDate(),
                record.getAttendanceStatus(),
                record.getShiftId(),
                record.getShiftCode(),
                record.getShiftName(),
                record.getShiftStartTime(),
                record.getShiftEndTime(),
                Boolean.TRUE.equals(record.getShiftIsOvernight()),
                record.getExpectedStartAt(),
                record.getExpectedEndAt(),
                record.getCheckInAt(),
                record.getCheckOutAt(),
                record.getCheckInSource(),
                record.getCheckOutSource(),
                record.getCheckInPunchTypeId(),
                record.getCheckOutPunchTypeId(),
                record.getBreakMinutes(),
                record.getWorkedMinutes(),
                record.getLateMinutes(),
                record.getEarlyDepartureMinutes(),
                record.getRemarks(),
                record.getCreatedAt(),
                record.getUpdatedAt());
    }

    public static AttendanceHistoryResponse toResponse(AttendanceHistory history) {
        return new AttendanceHistoryResponse(
                history.getAttendanceHistoryId(),
                history.getChangeType(),
                history.getOldValue(),
                history.getNewValue(),
                history.getEffectiveFrom(),
                history.getChangedBy(),
                history.getChangeReason());
    }

    public static AttendancePolicyResponse toResponse(AttendancePolicy policy) {
        return new AttendancePolicyResponse(
                policy.getAttendancePolicyId(),
                policy.getPolicyName(),
                policy.getStandardStartTime(),
                policy.getStandardEndTime(),
                policy.getGracePeriodMinutes(),
                policy.getEarlyDepartureGraceMinutes(),
                policy.getHalfDayMinimumMinutes(),
                policy.getFullDayMinimumMinutes(),
                List.copyOf(policy.getWeeklyOffDays()),
                policy.getMaxRegularizationDaysBack(),
                policy.isCompOffEnabled(),
                policy.getCompOffExpiryDays(),
                policy.isCompOffRequiresApproval(),
                policy.getCompOffMinWorkedMinutes(),
                policy.getSwapMaxPerMonth(),
                policy.getSwapMinNoticeHours(),
                policy.getDescription(),
                policy.isActive(),
                policy.getCreatedAt(),
                policy.getUpdatedAt());
    }

    public static AttendanceHolidayResponse toResponse(
            AttendanceHoliday holiday,
            String workLocationName,
            String branchName,
            String establishmentTypeName) {
        return new AttendanceHolidayResponse(
                holiday.getHolidayId(),
                holiday.getHolidayDate(),
                holiday.getHolidayName(),
                holiday.getApplicableWorkLocationId(),
                workLocationName,
                holiday.getApplicableBranchId(),
                branchName,
                holiday.getApplicableStateId(),
                holiday.getApplicableState(),
                holiday.getApplicableEstablishmentTypeId(),
                establishmentTypeName,
                holiday.getDescription(),
                holiday.getHolidayType(),
                holiday.getCreatedAt(),
                holiday.getUpdatedAt());
    }

    public static AttendanceRegularizationResponse toResponse(
            AttendanceRegularizationRequest request, Employee employee) {
        return new AttendanceRegularizationResponse(
                request.getRegularizationRequestId(),
                request.getEmployeeId(),
                employee == null ? null : employee.getEmployeeCode(),
                employeeName(employee),
                request.getAttendanceDate(),
                request.getRequestedCheckInAt(),
                request.getRequestedCheckOutAt(),
                request.getRequestStatus(),
                request.getReason(),
                request.getReviewedBy(),
                request.getReviewedAt(),
                request.getReviewRemarks(),
                request.getAttendanceId(),
                request.getCreatedAt(),
                request.getUpdatedAt());
    }

    public static AttendancePeriodLockResponse toResponse(AttendancePeriodLock lock) {
        return new AttendancePeriodLockResponse(
                lock.getPeriodLockId(),
                lock.getLockYear(),
                lock.getLockMonth(),
                lock.isLocked(),
                lock.getLockedAt(),
                lock.getLockedBy(),
                lock.getReopenedAt(),
                lock.getReopenedBy(),
                lock.getCreatedAt());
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
