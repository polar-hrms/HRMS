package com.polar.hrms.dashboard.service;

import com.polar.hrms.att.dto.AttendanceSummaryResponse;
import com.polar.hrms.att.entity.AttendanceRecord;
import com.polar.hrms.att.repository.AttendanceRecordRepository;
import com.polar.hrms.att.service.AttendanceCalculationService;
import com.polar.hrms.common.audit.AuditActor;
import com.polar.hrms.dashboard.dto.EmployeeDashboardResponse;
import com.polar.hrms.dashboard.dto.EmployeeProfile;
import com.polar.hrms.dashboard.dto.LeaveBalanceSummary;
import com.polar.hrms.dashboard.dto.MonthAttendanceSummary;
import com.polar.hrms.dashboard.dto.RecentLeaveRequest;
import com.polar.hrms.dashboard.dto.TodayAttendance;
import com.polar.hrms.dashboard.dto.TodayShift;
import com.polar.hrms.dashboard.mapper.DashboardMapper;
import com.polar.hrms.emp.entity.Employee;
import com.polar.hrms.emp.repository.EmployeeRepository;
import com.polar.hrms.lev.entity.LeaveBalance;
import com.polar.hrms.lev.entity.LeavePolicy;
import com.polar.hrms.lev.entity.LeaveRequest;
import com.polar.hrms.lev.entity.LeaveType;
import com.polar.hrms.lev.repository.LeaveBalanceRepository;
import com.polar.hrms.lev.repository.LeavePolicyRepository;
import com.polar.hrms.lev.repository.LeaveRequestRepository;
import com.polar.hrms.lev.repository.LeaveTypeRepository;
import com.polar.hrms.org.entity.Department;
import com.polar.hrms.org.entity.Designation;
import com.polar.hrms.org.entity.WorkLocation;
import com.polar.hrms.org.repository.DepartmentRepository;
import com.polar.hrms.org.repository.DesignationRepository;
import com.polar.hrms.org.repository.WorkLocationRepository;
import com.polar.hrms.security.AuthenticatedUser;
import com.polar.hrms.shift.entity.Shift;
import com.polar.hrms.shift.service.EmployeeShiftLookup;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Employee self-service dashboard. Read-only; check-in and check-out stay in
 * the attendance module and the client calls those existing endpoints.
 */
@Service
public class EmployeeDashboardService {

    private static final String PENDING = "PENDING";
    private static final int RECENT_LEAVE_LIMIT = 5;

    private final EmployeeRepository employeeRepository;
    private final AttendanceRecordRepository attendanceRecordRepository;
    private final EmployeeShiftLookup shiftLookup;
    private final LeaveBalanceRepository leaveBalanceRepository;
    private final LeavePolicyRepository leavePolicyRepository;
    private final LeaveRequestRepository leaveRequestRepository;
    private final LeaveTypeRepository leaveTypeRepository;
    private final DepartmentRepository departmentRepository;
    private final DesignationRepository designationRepository;
    private final WorkLocationRepository workLocationRepository;
    private final AttendanceCalculationService calculation;
    private final DashboardAccessGuard accessGuard;
    private final TenantAwareTransactionCallback transactionCallback;
    private final AuditActor auditActor;

    public EmployeeDashboardService(
            EmployeeRepository employeeRepository,
            AttendanceRecordRepository attendanceRecordRepository,
            EmployeeShiftLookup shiftLookup,
            LeaveBalanceRepository leaveBalanceRepository,
            LeavePolicyRepository leavePolicyRepository,
            LeaveRequestRepository leaveRequestRepository,
            LeaveTypeRepository leaveTypeRepository,
            DepartmentRepository departmentRepository,
            DesignationRepository designationRepository,
            WorkLocationRepository workLocationRepository,
            AttendanceCalculationService calculation,
            DashboardAccessGuard accessGuard,
            TenantAwareTransactionCallback transactionCallback,
            AuditActor auditActor) {
        this.employeeRepository = employeeRepository;
        this.attendanceRecordRepository = attendanceRecordRepository;
        this.shiftLookup = shiftLookup;
        this.leaveBalanceRepository = leaveBalanceRepository;
        this.leavePolicyRepository = leavePolicyRepository;
        this.leaveRequestRepository = leaveRequestRepository;
        this.leaveTypeRepository = leaveTypeRepository;
        this.departmentRepository = departmentRepository;
        this.designationRepository = designationRepository;
        this.workLocationRepository = workLocationRepository;
        this.calculation = calculation;
        this.accessGuard = accessGuard;
        this.transactionCallback = transactionCallback;
        this.auditActor = auditActor;
    }

    public EmployeeDashboardResponse getDashboard(AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        return transactionCallback.executeInTenant(tenantId, () -> {
            Employee self = accessGuard.requireSelf(principal);
            LocalDate today = calculation.tenantToday(tenantId);

            boolean profileRead = accessGuard.hasAuthority(
                    DashboardAccessGuard.EMPLOYEE_READ_SELF);
            boolean shiftRead = accessGuard.hasAuthority(DashboardAccessGuard.SHIFT_SELF_READ);
            boolean attendanceRead = accessGuard.hasAuthority(
                    DashboardAccessGuard.ATTENDANCE_SELF_READ);
            boolean balanceRead = accessGuard.hasAuthority(
                    DashboardAccessGuard.LEAVE_BALANCE_SELF_READ);
            boolean leaveRead = accessGuard.hasAuthority(
                    DashboardAccessGuard.LEAVE_REQUEST_SELF_READ)
                    || accessGuard.hasAuthority("LEAVE_REQUEST_SELF_CREATE");

            List<LeaveRequest> requests = leaveRead
                    ? leaveRequestRepository.findForEmployee(self.getEmployeeId())
                    : List.of();

            return new EmployeeDashboardResponse(
                    profileRead ? profile(self) : null,
                    shiftRead ? todayShift(tenantId, self) : null,
                    attendanceRead ? todayAttendance(tenantId, self) : null,
                    attendanceRead ? monthAttendance(tenantId, self, today) : null,
                    balanceRead ? leaveBalances(self, today) : null,
                    leaveRead ? requests.stream()
                            .filter(request -> PENDING.equals(request.getRequestStatus()))
                            .count() : null,
                    leaveRead ? recentLeaveRequests(requests) : null);
        });
    }

    private EmployeeProfile profile(Employee self) {
        return new EmployeeProfile(
                self.getEmployeeId(),
                self.getEmployeeCode(),
                DashboardMapper.employeeName(self),
                self.getDesignationId() == null
                        ? null
                        : designationRepository.findActiveById(self.getDesignationId())
                                .map(Designation::getDesignationName)
                                .orElse(null),
                self.getDepartmentId() == null
                        ? null
                        : departmentRepository.findActiveById(self.getDepartmentId())
                                .map(Department::getDepartmentName)
                                .orElse(null),
                self.getWorkLocationId() == null
                        ? null
                        : workLocationRepository.findActiveById(self.getWorkLocationId())
                                .map(WorkLocation::getWorkLocationName)
                                .orElse(null),
                self.getEmploymentStatus(),
                self.getDateOfJoining(),
                self.getReportingManagerId() == null
                        ? null
                        : employeeRepository.findActiveById(self.getReportingManagerId())
                                .map(DashboardMapper::employeeName)
                                .orElse(null));
    }

    /**
     * Returns the shift active at the current instant, not merely the assignment
     * whose effective range covers today's calendar date. During the tail of
     * yesterday's overnight shift the dashboard must show that still-running
     * shift (D-33, D-53).
     */
    private TodayShift todayShift(UUID tenantId, Employee self) {
        ZoneId zone = calculation.tenantZone(tenantId);
        ZonedDateTime localNow = ZonedDateTime.now(zone);
        LocalDate today = localNow.toLocalDate();
        LocalDate yesterday = today.minusDays(1);
        LocalTime localTime = localNow.toLocalTime();

        Shift previousShift = shiftLookup
                .shiftOn(self.getEmployeeId(), yesterday)
                .orElse(null);
        if (shiftLookup.isActiveOvernightTail(previousShift, localTime)) {
            return toTodayShift(previousShift, yesterday);
        }
        return shiftLookup.shiftOn(self.getEmployeeId(), today)
                .map(shift -> toTodayShift(shift, today))
                .orElse(null);
    }

    private TodayShift toTodayShift(Shift shift, LocalDate shiftDate) {
        boolean overnight = shift.isOvernight();
        LocalDate endDate = overnight ? shiftDate.plusDays(1) : shiftDate;
        return new TodayShift(
                shift.getShiftId(),
                shift.getShiftCode(),
                shift.getShiftName(),
                shift.getStartTime(),
                shift.getEndTime(),
                overnight,
                LocalDateTime.of(endDate, shift.getEndTime()),
                overnight);
    }

    /**
     * Uses the attendance module's own derivation and D-51 status rules so the
     * dashboard never disagrees with the check-in endpoint about which date an
     * overnight shift belongs to.
     */
    private TodayAttendance todayAttendance(UUID tenantId, Employee self) {
        LocalDate attendanceDate = calculation.deriveAttendanceDate(
                tenantId, self, Instant.now());
        AttendanceRecord record = attendanceRecordRepository
                .findActiveByEmployeeAndDate(self.getEmployeeId(), attendanceDate)
                .orElse(null);
        if (record == null) {
            return new TodayAttendance(
                    null, attendanceDate, AttendanceRecord.STATUS_NOT_MARKED,
                    null, null, null, true, false);
        }
        boolean canCheckIn = record.getCheckInAt() == null
                && AttendanceRecord.STATUS_NOT_MARKED.equals(
                        record.getAttendanceStatus());
        boolean canCheckOut = record.getCheckInAt() != null
                && record.getCheckOutAt() == null;
        return new TodayAttendance(
                record.getAttendanceId(),
                record.getAttendanceDate(),
                record.getAttendanceStatus(),
                record.getCheckInAt(),
                record.getCheckOutAt(),
                record.getWorkedMinutes(),
                canCheckIn,
                canCheckOut);
    }

    private MonthAttendanceSummary monthAttendance(
            UUID tenantId, Employee self, LocalDate today) {
        LocalDate from = today.withDayOfMonth(1);
        List<AttendanceRecord> records = attendanceRecordRepository.findForEmployee(
                self.getEmployeeId(), from, today);
        AttendanceSummaryResponse summary = calculation.summarize(
                tenantId, self, from, today, records);
        return new MonthAttendanceSummary(
                today.getYear(),
                today.getMonthValue(),
                summary.presentDays() + summary.workFromHomeDays(),
                summary.halfDays(),
                summary.absentDays(),
                summary.onLeaveDays(),
                summary.weeklyOffDays(),
                summary.holidayDays(),
                summary.notMarkedDays(),
                summary.totalWorkedMinutes(),
                summary.lateCount(),
                summary.earlyDepartureCount());
    }

    private List<LeaveBalanceSummary> leaveBalances(Employee self, LocalDate today) {
        int year = today.getYear();
        List<LeaveBalance> balances =
                leaveBalanceRepository.findForEmployeeYear(self.getEmployeeId(), year);
        if (balances.isEmpty()) {
            return List.of();
        }
        Map<UUID, LeaveType> types = leaveTypeRepository
                .findAllById(balances.stream()
                        .map(LeaveBalance::getLeaveTypeId)
                        .collect(Collectors.toSet()))
                .stream()
                .collect(Collectors.toMap(LeaveType::getLeaveTypeId, Function.identity()));
        Map<UUID, LeavePolicy> policies = applicablePolicies(self, today);

        return balances.stream()
                .map(balance -> {
                    LeaveType type = types.get(balance.getLeaveTypeId());
                    LeavePolicy policy = policies.get(balance.getLeaveTypeId());
                    return new LeaveBalanceSummary(
                            balance.getLeaveTypeId(),
                            type == null ? null : type.getLeaveTypeCode(),
                            type == null ? null : type.getLeaveTypeName(),
                            balance.getBalanceDays(),
                            balance.getUsedDays(),
                            policy == null ? null : policy.getAnnualEntitlementDays());
                })
                .toList();
    }

    /**
     * One year-wide policy read, then a per-type choice between the employee's
     * location-specific policy and the tenant-wide fallback. The number of
     * leave types is small, so this stays one query rather than a query per
     * balance row.
     */
    private Map<UUID, LeavePolicy> applicablePolicies(Employee self, LocalDate today) {
        LocalDate yearStart = LocalDate.of(today.getYear(), 1, 1);
        LocalDate yearEnd = LocalDate.of(today.getYear(), 12, 31);
        Map<UUID, LeavePolicy> policies = new HashMap<>();
        for (LeavePolicy policy : leavePolicyRepository.findActiveForYear(
                yearStart, yearEnd)) {
            boolean locationSpecific = policy.getApplicableWorkLocationId() != null
                    && policy.getApplicableWorkLocationId().equals(
                            self.getWorkLocationId());
            boolean tenantWide = policy.getApplicableWorkLocationId() == null;
            if (!locationSpecific && !tenantWide) {
                continue;
            }
            LeavePolicy current = policies.get(policy.getLeaveTypeId());
            if (current == null
                    || (locationSpecific
                        && current.getApplicableWorkLocationId() == null)) {
                policies.put(policy.getLeaveTypeId(), policy);
            }
        }
        return policies;
    }

    private List<RecentLeaveRequest> recentLeaveRequests(List<LeaveRequest> requests) {
        if (requests.isEmpty()) {
            return List.of();
        }
        List<LeaveRequest> recent = requests.stream()
                .limit(RECENT_LEAVE_LIMIT)
                .toList();
        Map<UUID, LeaveType> types = leaveTypeRepository
                .findAllById(recent.stream()
                        .map(LeaveRequest::getLeaveTypeId)
                        .collect(Collectors.toSet()))
                .stream()
                .collect(Collectors.toMap(LeaveType::getLeaveTypeId, Function.identity()));
        return recent.stream()
                .map(request -> {
                    LeaveType type = types.get(request.getLeaveTypeId());
                    return new RecentLeaveRequest(
                            request.getLeaveRequestId(),
                            type == null ? null : type.getLeaveTypeCode(),
                            request.getStartDate(),
                            request.getEndDate(),
                            request.getTotalDays(),
                            request.getRequestStatus(),
                            request.getAppliedAt());
                })
                .toList();
    }
}
