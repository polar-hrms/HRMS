package com.polar.hrms.lev.service;

import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;
import com.polar.hrms.att.entity.AttendanceHistory;
import com.polar.hrms.att.entity.AttendanceRecord;
import com.polar.hrms.att.repository.AttendanceHistoryRepository;
import com.polar.hrms.att.repository.AttendanceRecordRepository;
import com.polar.hrms.att.service.AttendanceCalculationService;
import com.polar.hrms.att.service.AttendancePeriodLockService;
import com.polar.hrms.emp.entity.Employee;
import com.polar.hrms.lev.entity.LeaveRequest;
import com.polar.hrms.lev.entity.LeaveType;
import com.polar.hrms.lev.validation.LeaveValidation;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Writes the attendance side of an approved leave request.
 *
 * <p>This service belongs to the leave module but is deliberately limited to
 * the attendance write primitives: it never approves leave itself and never
 * touches leave balances. The caller must invoke it inside the same tenant
 * transaction as the ledger deduction, so attendance and balance either both
 * commit or both roll back.</p>
 */
@Service
public class LeaveAttendanceSyncService {

    private final AttendanceRecordRepository recordRepository;
    private final AttendanceHistoryRepository historyRepository;
    private final AttendancePeriodLockService periodLockService;
    private final AttendanceCalculationService calculation;
    private final JsonMapper objectMapper;

    public LeaveAttendanceSyncService(
            AttendanceRecordRepository recordRepository,
            AttendanceHistoryRepository historyRepository,
            AttendancePeriodLockService periodLockService,
            AttendanceCalculationService calculation,
            JsonMapper objectMapper) {
        this.recordRepository = recordRepository;
        this.historyRepository = historyRepository;
        this.periodLockService = periodLockService;
        this.calculation = calculation;
        this.objectMapper = objectMapper;
    }

    /**
     * Rejects the approval before any write when one of the affected dates is
     * in a locked attendance period.
     */
    public void ensurePeriodsOpen(List<LocalDate> dates) {
        for (LocalDate date : dates) {
            if (periodLockService.isLocked(date)) {
                throw LeaveValidation.periodLocked(date);
            }
        }
    }

    /**
     * Converts existing non-presence attendance rows and creates missing rows
     * for every approved working date. ON_LEAVE rows never carry check-in or
     * check-out stamps, and each change records a LEAVE_APPROVED history row.
     */
    public void markOnLeave(
            UUID tenantId,
            Employee employee,
            LeaveRequest request,
            LeaveType leaveType,
            List<LocalDate> workingDates,
            UUID actorId) {
        String reason = "Leave approved: "
                + (leaveType == null ? "leave" : leaveType.getLeaveTypeName())
                + " request " + request.getLeaveRequestId();

        for (LocalDate date : workingDates) {
            Optional<AttendanceRecord> existing = recordRepository
                    .findActiveByEmployeeAndDate(employee.getEmployeeId(), date);
            if (existing.isPresent()) {
                AttendanceRecord record = existing.get();
                if (record.getCheckInAt() != null
                        || record.getCheckOutAt() != null
                        || isPresence(record.getAttendanceStatus())) {
                    throw LeaveValidation.attendanceConflict();
                }
            }

            AttendanceRecord record = existing.orElseGet(() -> new AttendanceRecord(
                    tenantId, employee.getEmployeeId(), date, actorId));
            ObjectNode oldValue = existing.map(this::snapshot).orElse(null);

            if (record.getExpectedStartAt() == null || record.getExpectedEndAt() == null) {
                AttendanceCalculationService.ExpectedWindow window =
                        calculation.expectedWindow(tenantId, employee, date);
                record.applySnapshot(
                        window.shiftId(),
                        window.shiftCode(),
                        window.shiftName(),
                        window.startTime(),
                        window.endTime(),
                        window.overnight(),
                        window.expectedStartAt(),
                        window.expectedEndAt(),
                        window.breakMinutes());
            }

            record.applyValues(
                    AttendanceRecord.STATUS_ON_LEAVE,
                    null,
                    null,
                    null,
                    null,
                    null,
                    0,
                    0,
                    reason,
                    actorId);
            AttendanceRecord saved = recordRepository.saveAndFlush(record);
            historyRepository.save(new AttendanceHistory(
                    tenantId,
                    saved.getAttendanceId(),
                    AttendanceHistory.CHANGE_LEAVE_APPROVED,
                    oldValue,
                    snapshot(saved),
                    Instant.now(),
                    actorId,
                    reason));
        }
    }

    /**
     * GAP-M6-05: reverts attendance rows created or converted by
     * {@link #markOnLeave} for the cancelled approved request. Locked periods
     * reject the reversal before any write.
     */
    public int revertOnLeave(
            LeaveRequest request,
            UUID actorId,
            String reason) {
        List<AttendanceRecord> records = recordRepository.findForEmployee(
                request.getEmployeeId(), request.getStartDate(), request.getEndDate());
        List<AttendanceRecord> affected = records.stream()
                .filter(record -> AttendanceRecord.STATUS_ON_LEAVE.equals(
                        record.getAttendanceStatus()))
                .filter(record -> record.getRemarks() != null
                        && record.getRemarks().contains(request.getLeaveRequestId().toString()))
                .toList();
        if (affected.isEmpty()) {
            return 0;
        }
        ensurePeriodsOpen(affected.stream().map(AttendanceRecord::getAttendanceDate).toList());
        for (AttendanceRecord record : affected) {
            ObjectNode oldValue = snapshot(record);
            record.applyValues(
                    AttendanceRecord.STATUS_NOT_MARKED,
                    null,
                    null,
                    null,
                    null,
                    null,
                    0,
                    0,
                    reason,
                    actorId);
            AttendanceRecord saved = recordRepository.saveAndFlush(record);
            historyRepository.save(new AttendanceHistory(
                    request.getTenantId(),
                    saved.getAttendanceId(),
                    AttendanceHistory.CHANGE_LEAVE_CANCELLED,
                    oldValue,
                    snapshot(saved),
                    Instant.now(),
                    actorId,
                    reason));
        }
        return affected.size();
    }

    private boolean isPresence(String status) {
        return AttendanceRecord.STATUS_PRESENT.equals(status)
                || AttendanceRecord.STATUS_HALF_DAY.equals(status)
                || AttendanceRecord.STATUS_WORK_FROM_HOME.equals(status);
    }

    private ObjectNode snapshot(AttendanceRecord record) {
        ObjectNode node = objectMapper.createObjectNode();
        node.put("attendanceStatus", record.getAttendanceStatus());
        node.put("checkInAt", record.getCheckInAt() == null
                ? null : record.getCheckInAt().toString());
        node.put("checkOutAt", record.getCheckOutAt() == null
                ? null : record.getCheckOutAt().toString());
        node.put("checkInSource", record.getCheckInSource());
        node.put("checkOutSource", record.getCheckOutSource());
        node.put("remarks", record.getRemarks());
        return node;
    }
}
