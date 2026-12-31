package com.polar.hrms.dashboard.service;

import com.polar.hrms.att.repository.AttendanceRecordRepository;
import com.polar.hrms.att.repository.AttendanceRegularizationRequestRepository;
import com.polar.hrms.att.service.AttendanceCalculationService;
import com.polar.hrms.common.audit.AuditActor;
import com.polar.hrms.dashboard.dto.ManagerDashboardResponse;
import com.polar.hrms.dashboard.dto.PendingTeamApprovals;
import com.polar.hrms.dashboard.dto.TeamAttendanceToday;
import com.polar.hrms.dashboard.dto.TeamLeaveCalendarEntry;
import com.polar.hrms.dashboard.dto.TeamSummary;
import com.polar.hrms.dashboard.mapper.DashboardMapper;
import com.polar.hrms.emp.entity.Employee;
import com.polar.hrms.emp.repository.EmployeeRepository;
import com.polar.hrms.lev.entity.LeaveRequest;
import com.polar.hrms.lev.entity.LeaveType;
import com.polar.hrms.lev.repository.LeaveRequestRepository;
import com.polar.hrms.lev.repository.LeaveTypeRepository;
import com.polar.hrms.lev.service.LeaveRequestService;
import com.polar.hrms.security.AuthenticatedUser;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Manager dashboard scoped to the caller's reporting chain. The chain is
 * resolved by one recursive CTE and every aggregate is one grouped or scalar
 * query over that id set.
 */
@Service
public class ManagerDashboardService {

    private static final String PENDING = "PENDING";
    private static final int CALENDAR_DAYS = 14;

    private final EmployeeRepository employeeRepository;
    private final AttendanceRecordRepository attendanceRecordRepository;
    private final AttendanceRegularizationRequestRepository regularizationRepository;
    private final LeaveRequestRepository leaveRequestRepository;
    private final LeaveTypeRepository leaveTypeRepository;
    private final LeaveRequestService leaveRequestService;
    private final AttendanceCalculationService calculation;
    private final DashboardAccessGuard accessGuard;
    private final TenantAwareTransactionCallback transactionCallback;
    private final AuditActor auditActor;

    public ManagerDashboardService(
            EmployeeRepository employeeRepository,
            AttendanceRecordRepository attendanceRecordRepository,
            AttendanceRegularizationRequestRepository regularizationRepository,
            LeaveRequestRepository leaveRequestRepository,
            LeaveTypeRepository leaveTypeRepository,
            LeaveRequestService leaveRequestService,
            AttendanceCalculationService calculation,
            DashboardAccessGuard accessGuard,
            TenantAwareTransactionCallback transactionCallback,
            AuditActor auditActor) {
        this.employeeRepository = employeeRepository;
        this.attendanceRecordRepository = attendanceRecordRepository;
        this.regularizationRepository = regularizationRepository;
        this.leaveRequestRepository = leaveRequestRepository;
        this.leaveTypeRepository = leaveTypeRepository;
        this.leaveRequestService = leaveRequestService;
        this.calculation = calculation;
        this.accessGuard = accessGuard;
        this.transactionCallback = transactionCallback;
        this.auditActor = auditActor;
    }

    public ManagerDashboardResponse getDashboard(AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        return transactionCallback.executeInTenant(tenantId, () -> {
            Employee self = accessGuard.requireSelf(principal);
            LocalDate today = calculation.tenantToday(tenantId);

            boolean teamRead = accessGuard.hasAuthority(DashboardAccessGuard.EMPLOYEE_READ_TEAM);
            boolean attendanceRead = accessGuard.hasAuthority(
                    DashboardAccessGuard.ATTENDANCE_TEAM_READ);
            boolean leaveTeamRead = accessGuard.hasAuthority(
                    DashboardAccessGuard.LEAVE_REQUEST_READ_TEAM);
            boolean regularizationRead = accessGuard.hasAuthority(
                    DashboardAccessGuard.ATTENDANCE_REGULARIZATION_READ);

            Set<UUID> reportIds = accessGuard.reportIds(self);

            TeamSummary team = teamRead
                    ? new TeamSummary(
                            reportIds.size(),
                            employeeRepository.countByReportingManagerIdAndIsDeletedFalse(
                                    self.getEmployeeId()))
                    : null;
            TeamAttendanceToday teamAttendance = attendanceRead
                    ? teamAttendance(today, reportIds)
                    : null;
            // API-003: each count is null on its own when the caller may not
            // read that section. A zero must never stand in for "not permitted".
            Long leaveCount = leaveTeamRead
                    ? Long.valueOf(leaveRequestCount(reportIds, principal))
                    : null;
            Long regularizationCount = regularizationRead
                    ? Long.valueOf(regularizationCount(reportIds))
                    : null;
            PendingTeamApprovals approvals =
                    (leaveCount != null || regularizationCount != null)
                            ? new PendingTeamApprovals(leaveCount, regularizationCount)
                            : null;
            List<TeamLeaveCalendarEntry> calendar = leaveTeamRead
                    ? teamLeaveCalendar(today, reportIds)
                    : null;

            // DASH-007: the tenant-local date travels with every response, even
            // when no attendance section is permitted, so the calendar never
            // falls back to the browser clock.
            return new ManagerDashboardResponse(
                    today, team, teamAttendance, approvals, calendar);
        });
    }

    private TeamAttendanceToday teamAttendance(LocalDate today, Set<UUID> reportIds) {
        if (reportIds.isEmpty()) {
            return new TeamAttendanceToday(today, 0, 0, 0, 0, 0, 0, 0, 0);
        }
        Map<String, Long> counts = statusCounts(
                attendanceRecordRepository.countByStatusForDateAndEmployeeIds(
                        today, reportIds));
        long workFromHome = counts.getOrDefault("WORK_FROM_HOME", 0L);
        long present = counts.getOrDefault("PRESENT", 0L) + workFromHome;
        long halfDays = counts.getOrDefault("HALF_DAY", 0L);
        long absent = counts.getOrDefault("ABSENT", 0L);
        long onLeave = counts.getOrDefault("ON_LEAVE", 0L);
        long weeklyOff = counts.getOrDefault("WEEKLY_OFF", 0L);
        long holiday = counts.getOrDefault("HOLIDAY", 0L);
        // BE-001: the same roster-derived remainder as the admin dashboard, so
        // the same team produces the same numbers on both screens.
        long marked = present + halfDays + absent + onLeave + weeklyOff + holiday;
        long notMarked = Math.max(0L, reportIds.size() - marked);
        return new TeamAttendanceToday(
                today, present, workFromHome, halfDays, absent, onLeave,
                weeklyOff, holiday, notMarked);
    }

    private long leaveRequestCount(Set<UUID> reportIds, AuthenticatedUser principal) {
        if (reportIds.isEmpty()) {
            return 0L;
        }
        // WF-DASH-002: count only requests whose current stage the caller can
        // review. Requests waiting at another stage or at HR are not actionable.
        return leaveRequestRepository
                .findByRequestStatusAndIsDeletedFalseAndEmployeeIdIn(PENDING, reportIds)
                .stream()
                .filter(request -> leaveRequestService.isActionableBy(request, principal))
                .count();
    }

    private long regularizationCount(Set<UUID> reportIds) {
        return reportIds.isEmpty()
                ? 0L
                : regularizationRepository
                        .countByRequestStatusAndIsDeletedFalseAndEmployeeIdIn(
                                PENDING, reportIds);
    }

    private List<TeamLeaveCalendarEntry> teamLeaveCalendar(
            LocalDate today, Set<UUID> reportIds) {
        if (reportIds.isEmpty()) {
            return List.of();
        }
        List<LeaveRequest> requests =
                leaveRequestRepository.findApprovedForEmployeesBetween(
                        reportIds, today, today.plusDays(CALENDAR_DAYS - 1));
        if (requests.isEmpty()) {
            return List.of();
        }
        Map<UUID, Employee> employees = employeeRepository
                .findActiveByIds(requests.stream()
                        .map(LeaveRequest::getEmployeeId)
                        .collect(Collectors.toSet()))
                .stream()
                .collect(Collectors.toMap(Employee::getEmployeeId, Function.identity()));
        Map<UUID, LeaveType> types = leaveTypeRepository
                .findAllById(requests.stream()
                        .map(LeaveRequest::getLeaveTypeId)
                        .collect(Collectors.toSet()))
                .stream()
                .collect(Collectors.toMap(LeaveType::getLeaveTypeId, Function.identity()));

        return requests.stream()
                .map(request -> {
                    Employee employee = employees.get(request.getEmployeeId());
                    LeaveType type = types.get(request.getLeaveTypeId());
                    return new TeamLeaveCalendarEntry(
                            request.getEmployeeId(),
                            employee == null ? null : employee.getEmployeeCode(),
                            DashboardMapper.employeeName(employee),
                            type == null ? null : type.getLeaveTypeCode(),
                            type == null ? null : type.getLeaveTypeName(),
                            request.getStartDate(),
                            request.getEndDate(),
                            request.isHalfDay());
                })
                .toList();
    }

    private Map<String, Long> statusCounts(List<Object[]> rows) {
        Map<String, Long> counts = new HashMap<>();
        for (Object[] row : rows) {
            counts.put((String) row[0], ((Number) row[1]).longValue());
        }
        return counts;
    }
}
