package com.polar.hrms.dashboard.service;

import com.polar.hrms.att.repository.AttendanceHolidayRepository;
import com.polar.hrms.att.repository.AttendanceRecordRepository;
import com.polar.hrms.att.repository.AttendanceRegularizationRequestRepository;
import com.polar.hrms.att.service.AttendanceCalculationService;
import com.polar.hrms.audit.entity.AuditEvent;
import com.polar.hrms.audit.repository.AuditEventRepository;
import com.polar.hrms.common.audit.AuditActor;
import com.polar.hrms.dashboard.dto.AdminDashboardResponse;
import com.polar.hrms.dashboard.dto.AttendanceToday;
import com.polar.hrms.dashboard.dto.AttendanceTrendPoint;
import com.polar.hrms.dashboard.dto.DepartmentOverview;
import com.polar.hrms.dashboard.dto.EmployeeTotals;
import com.polar.hrms.dashboard.dto.EmployeeTrendPoint;
import com.polar.hrms.dashboard.dto.LeaveByType;
import com.polar.hrms.dashboard.dto.LeaveSummary;
import com.polar.hrms.dashboard.dto.RecentActivity;
import com.polar.hrms.dashboard.dto.SetupProgress;
import com.polar.hrms.dashboard.dto.UpcomingHoliday;
import com.polar.hrms.dashboard.dto.UpcomingLeave;
import com.polar.hrms.dashboard.mapper.DashboardMapper;
import com.polar.hrms.dashboard.repository.DashboardAggregateRepository;
import com.polar.hrms.emp.entity.Employee;
import com.polar.hrms.emp.repository.EmployeeRepository;
import com.polar.hrms.lev.entity.LeaveType;
import com.polar.hrms.lev.repository.LeaveRequestRepository;
import com.polar.hrms.lev.repository.LeaveTypeRepository;
import com.polar.hrms.org.repository.WorkLocationRepository;
import com.polar.hrms.security.AuthenticatedUser;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import com.polar.hrms.tenant.entity.TenantUser;
import com.polar.hrms.tenant.repository.TenantUserRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Tenant administration dashboard (Phase 8).
 *
 * <p>Read-only aggregation. Every count is one grouped or scalar query; there
 * is no per-employee loop. Sections the caller lacks permission for are null
 * rather than hidden in the client (D-49).</p>
 */
@Service
public class AdminDashboardService {

    private static final int UPCOMING_HOLIDAY_DAYS = 30;
    private static final int RECENT_ACTIVITY_LIMIT = 20;
    private static final int ATTENDANCE_TREND_DAYS = 7;
    private static final int EMPLOYEE_TREND_MONTHS = 12;
    private static final String PENDING = "PENDING";

    private final EmployeeRepository employeeRepository;
    private final AttendanceRecordRepository attendanceRecordRepository;
    private final AttendanceHolidayRepository attendanceHolidayRepository;
    private final AttendanceRegularizationRequestRepository regularizationRepository;
    private final com.polar.hrms.att.repository.OvertimeEntryRepository overtimeEntryRepository;
    private final com.polar.hrms.att.repository.MissingPunchRepository missingPunchRepository;
    private final com.polar.hrms.emp.repository.EmployeeExitProcessRepository exitProcessRepository;
    private final LeaveRequestRepository leaveRequestRepository;
    private final AuditEventRepository auditEventRepository;
    private final WorkLocationRepository workLocationRepository;
    private final LeaveTypeRepository leaveTypeRepository;
    private final TenantUserRepository tenantUserRepository;
    private final AttendanceCalculationService calculation;
    private final DashboardAccessGuard accessGuard;
    private final TenantAwareTransactionCallback transactionCallback;
    private final AuditActor auditActor;
    private final DashboardAggregateRepository aggregateRepository;

    public AdminDashboardService(
            EmployeeRepository employeeRepository,
            AttendanceRecordRepository attendanceRecordRepository,
            AttendanceHolidayRepository attendanceHolidayRepository,
            AttendanceRegularizationRequestRepository regularizationRepository,
            com.polar.hrms.att.repository.OvertimeEntryRepository overtimeEntryRepository,
            com.polar.hrms.att.repository.MissingPunchRepository missingPunchRepository,
            com.polar.hrms.emp.repository.EmployeeExitProcessRepository exitProcessRepository,
            LeaveRequestRepository leaveRequestRepository,
            AuditEventRepository auditEventRepository,
            WorkLocationRepository workLocationRepository,
            LeaveTypeRepository leaveTypeRepository,
            TenantUserRepository tenantUserRepository,
            AttendanceCalculationService calculation,
            DashboardAccessGuard accessGuard,
            TenantAwareTransactionCallback transactionCallback,
            AuditActor auditActor,
            DashboardAggregateRepository aggregateRepository) {
        this.employeeRepository = employeeRepository;
        this.attendanceRecordRepository = attendanceRecordRepository;
        this.attendanceHolidayRepository = attendanceHolidayRepository;
        this.regularizationRepository = regularizationRepository;
        this.overtimeEntryRepository = overtimeEntryRepository;
        this.missingPunchRepository = missingPunchRepository;
        this.exitProcessRepository = exitProcessRepository;
        this.leaveRequestRepository = leaveRequestRepository;
        this.auditEventRepository = auditEventRepository;
        this.workLocationRepository = workLocationRepository;
        this.leaveTypeRepository = leaveTypeRepository;
        this.tenantUserRepository = tenantUserRepository;
        this.calculation = calculation;
        this.accessGuard = accessGuard;
        this.transactionCallback = transactionCallback;
        this.auditActor = auditActor;
        this.aggregateRepository = aggregateRepository;
    }

    public AdminDashboardResponse getDashboard(AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        return transactionCallback.executeInTenant(tenantId, () -> {
            // One profile lookup supplies both the tenant-local date and the
            // timezone string for the welcome clock.
            ZoneId zone = calculation.tenantZone(tenantId);
            LocalDate today = LocalDate.now(zone);
            boolean employeeRead = accessGuard.hasAuthority(DashboardAccessGuard.EMPLOYEE_READ);
            boolean attendanceRead = accessGuard.hasAuthority(DashboardAccessGuard.ATTENDANCE_READ);
            boolean leaveRead = accessGuard.hasAuthority(DashboardAccessGuard.LEAVE_REQUEST_READ);
            boolean regularizationRead = accessGuard.hasAuthority(
                    DashboardAccessGuard.ATTENDANCE_REGULARIZATION_READ);

            EmployeeTotals employees = employeeRead ? employeeTotals() : null;
            // One active-roster count feeds both today's "not marked" figure and
            // the derived remainder on every point of the trend.
            long activeWorkforce = attendanceRead
                    ? employeeRepository.countActiveWorkforce()
                    : 0L;
            EmployeeTrendResult trend = employeeRead
                    ? employeeTrend(YearMonth.from(today))
                    : null;

            return new AdminDashboardResponse(
                    today,
                    zone.getId(),
                    employees,
                    employees == null ? null : setupProgress(employees),
                    trend == null ? null : trend.newJoiners(),
                    trend == null ? null : trend.points(),
                    employeeRead ? departmentOverview() : null,
                    attendanceRead ? attendanceToday(today, activeWorkforce) : null,
                    attendanceRead ? attendanceTrend(today, activeWorkforce) : null,
                    leaveRead ? leaveSummary(today, zone) : null,
                    leaveRead ? leaveByType(today, zone) : null,
                    leaveRead ? upcomingLeaves(today) : null,
                    attendanceRead ? upcomingHolidays(today) : null,
                    regularizationRead
                            ? regularizationRepository.countByRequestStatusAndIsDeletedFalse(PENDING)
                            : null,
                    attendanceRead
                            ? overtimeEntryRepository
                                    .countByApprovalStatusAndIsDeletedFalse("PENDING")
                            : null,
                    attendanceRead
                            ? missingPunchRepository
                                    .countByPunchStatusAndIsDeletedFalse("AUTO_DETECTED")
                            : null,
                    employeeRead ? employeeRepository.countProbationDueBy(today.plusDays(30)) : null,
                    employeeRead ? exitProcessRepository.countOpen() : null,
                    employeeRead ? recentActivity(tenantId) : null);
        });
    }

    private EmployeeTotals employeeTotals() {
        Map<String, Long> counts = new HashMap<>();
        for (Object[] row : employeeRepository.countByEmploymentStatus()) {
            counts.put((String) row[0], ((Number) row[1]).longValue());
        }
        long total = counts.values().stream().mapToLong(Long::longValue).sum();
        long active = counts.getOrDefault(Employee.STATUS_ACTIVE, 0L);
        long inactive = counts.getOrDefault(Employee.STATUS_INACTIVE, 0L);
        long onNotice = counts.getOrDefault(Employee.STATUS_ON_NOTICE, 0L);
        // BE-002: the four cards must always sum to the total. README §7.3
        // closes the status set, so the remainder is exactly terminations.
        long terminated = Math.max(0L, total - active - inactive - onNotice);
        return new EmployeeTotals(total, active, inactive, onNotice, terminated);
    }

    /**
     * BE-001: "not marked yet" is derived from the active roster rather than
     * from stored NOT_MARKED rows, which only the (disabled by default)
     * auto-absent job writes. A working morning with no records therefore reads
     * as "40 not marked", not "nobody is here". An explicitly recorded status
     * is never relabelled: ABSENT stays ABSENT and the remainder is the only
     * derived figure.
     */
    private AttendanceToday attendanceToday(LocalDate today, long activeWorkforce) {
        Map<String, Long> counts = statusCounts(
                attendanceRecordRepository.countByStatusForDate(today));
        long workFromHome = counts.getOrDefault("WORK_FROM_HOME", 0L);
        long present = counts.getOrDefault("PRESENT", 0L) + workFromHome;
        long halfDays = counts.getOrDefault("HALF_DAY", 0L);
        long absent = counts.getOrDefault("ABSENT", 0L);
        long onLeave = counts.getOrDefault("ON_LEAVE", 0L);
        long weeklyOff = counts.getOrDefault("WEEKLY_OFF", 0L);
        long holiday = counts.getOrDefault("HOLIDAY", 0L);
        long marked = present + halfDays + absent + onLeave + weeklyOff + holiday;
        long notMarked = Math.max(0L, activeWorkforce - marked);
        return new AttendanceToday(
                today, present, workFromHome, halfDays, absent, onLeave,
                weeklyOff, holiday, notMarked);
    }

    /**
     * DASH-005: the six counts the onboarding checklist needs. All five
     * master-data counts come from one native statement so the dashboard keeps
     * a fixed query budget.
     */
    private SetupProgress setupProgress(EmployeeTotals employees) {
        List<Object[]> rows = aggregateRepository.setupProgressCounts();
        Object[] row = rows.isEmpty() ? new Object[5] : rows.get(0);
        return new SetupProgress(
                employees.totalEmployees(),
                toLong(row[0]),
                toLong(row[1]),
                toLong(row[2]),
                toLong(row[3]),
                toLong(row[4]));
    }

    /**
     * Workforce trend: twelve tenant-local months ending in the current month.
     * Total is cumulative joins up to the month end; active is the subset whose
     * current status is ACTIVE (historical status transitions are not stored).
     */
    private EmployeeTrendResult employeeTrend(YearMonth current) {
        Map<YearMonth, long[]> monthly = new TreeMap<>();
        for (Object[] row : employeeRepository.countByJoiningMonthAndStatus()) {
            int year = ((Number) row[0]).intValue();
            int month = ((Number) row[1]).intValue();
            String status = (String) row[2];
            long count = ((Number) row[3]).longValue();
            long[] bucket = monthly.computeIfAbsent(
                    YearMonth.of(year, month), key -> new long[2]);
            bucket[0] += count;
            if (Employee.STATUS_ACTIVE.equals(status)) {
                bucket[1] += count;
            }
        }

        long newJoiners = monthly.getOrDefault(current, new long[2])[0];
        YearMonth start = current.minusMonths(EMPLOYEE_TREND_MONTHS - 1L);

        long runningTotal = 0;
        long runningActive = 0;
        for (Map.Entry<YearMonth, long[]> entry : monthly.entrySet()) {
            if (entry.getKey().isBefore(start)) {
                runningTotal += entry.getValue()[0];
                runningActive += entry.getValue()[1];
            }
        }

        List<EmployeeTrendPoint> points = new ArrayList<>(EMPLOYEE_TREND_MONTHS);
        for (int offset = 0; offset < EMPLOYEE_TREND_MONTHS; offset++) {
            YearMonth month = start.plusMonths(offset);
            long[] bucket = monthly.get(month);
            if (bucket != null) {
                runningTotal += bucket[0];
                runningActive += bucket[1];
            }
            points.add(new EmployeeTrendPoint(month.atDay(1), runningTotal, runningActive));
        }
        return new EmployeeTrendResult(newJoiners, points);
    }

    private List<DepartmentOverview> departmentOverview() {
        return aggregateRepository.departmentOverview().stream()
                .map(row -> new DepartmentOverview(
                        toUuid(row[0]),
                        (String) row[1],
                        toLong(row[2])))
                .toList();
    }

    private List<UpcomingLeave> upcomingLeaves(LocalDate today) {
        return aggregateRepository.upcomingLeaves(today).stream()
                .map(row -> new UpcomingLeave(
                        toUuid(row[0]),
                        toUuid(row[1]),
                        (String) row[2],
                        (String) row[3],
                        toLocalDate(row[4]),
                        toLocalDate(row[5]),
                        (String) row[6]))
                .toList();
    }

    private static long toLong(Object value) {
        return value == null ? 0L : ((Number) value).longValue();
    }

    private static UUID toUuid(Object value) {
        if (value instanceof UUID uuid) {
            return uuid;
        }
        return value == null ? null : UUID.fromString(value.toString());
    }

    private static LocalDate toLocalDate(Object value) {
        if (value instanceof LocalDate localDate) {
            return localDate;
        }
        if (value instanceof java.sql.Date sqlDate) {
            return sqlDate.toLocalDate();
        }
        return LocalDate.parse(value.toString().substring(0, 10));
    }

    private record EmployeeTrendResult(long newJoiners, List<EmployeeTrendPoint> points) {
    }

    /**
     * DASH-006: seven tenant-local days ending today. One grouped query covers
     * the window; every day is present even when no attendance was recorded, so
     * the chart can render a real zero instead of a gap.
     */
    private List<AttendanceTrendPoint> attendanceTrend(
            LocalDate today, long activeWorkforce) {
        LocalDate from = today.minusDays(ATTENDANCE_TREND_DAYS - 1L);
        Map<LocalDate, Map<String, Long>> byDate = new HashMap<>();
        for (Object[] row : attendanceRecordRepository.countByStatusBetween(from, today)) {
            LocalDate date = (LocalDate) row[0];
            byDate.computeIfAbsent(date, key -> new HashMap<>())
                    .put((String) row[1], ((Number) row[2]).longValue());
        }

        List<AttendanceTrendPoint> points = new ArrayList<>(ATTENDANCE_TREND_DAYS);
        for (int offset = 0; offset < ATTENDANCE_TREND_DAYS; offset++) {
            LocalDate date = from.plusDays(offset);
            Map<String, Long> counts = byDate.getOrDefault(date, Map.of());
            long workFromHome = counts.getOrDefault("WORK_FROM_HOME", 0L);
            long present = counts.getOrDefault("PRESENT", 0L) + workFromHome;
            long absent = counts.getOrDefault("ABSENT", 0L);
            long onLeave = counts.getOrDefault("ON_LEAVE", 0L);
            long marked = present
                    + counts.getOrDefault("HALF_DAY", 0L)
                    + absent
                    + onLeave
                    + counts.getOrDefault("WEEKLY_OFF", 0L)
                    + counts.getOrDefault("HOLIDAY", 0L);
            points.add(new AttendanceTrendPoint(
                    date, present, absent, onLeave,
                    Math.max(0L, activeWorkforce - marked)));
        }
        return points;
    }

    /**
     * DASH-006: leave requests approved in the current tenant-local month,
     * grouped by leave type. The window uses the approval timestamp
     * ({@code reviewedAt}) so approving a request today shows it immediately,
     * even when the leave itself starts in a later month. The same window as
     * {@code leave.approvedThisMonth} keeps the chart total equal to that card.
     */
    private List<LeaveByType> leaveByType(LocalDate today, ZoneId zone) {
        Instant monthStart = monthStartInstant(today, zone);
        Instant nextMonthStart = monthStartInstant(today.withDayOfMonth(1).plusMonths(1), zone);
        List<Object[]> rows = leaveRequestRepository
                .countApprovedByLeaveTypeReviewedBetween(monthStart, nextMonthStart);
        if (rows.isEmpty()) {
            return List.of();
        }
        Set<UUID> typeIds = rows.stream()
                .map(row -> (UUID) row[0])
                .collect(Collectors.toSet());
        Map<UUID, LeaveType> types = leaveTypeRepository.findAllById(typeIds).stream()
                .collect(Collectors.toMap(LeaveType::getLeaveTypeId, Function.identity()));

        return rows.stream()
                .map(row -> {
                    UUID typeId = (UUID) row[0];
                    LeaveType type = types.get(typeId);
                    return new LeaveByType(
                            typeId,
                            type == null ? null : type.getLeaveTypeCode(),
                            type == null ? null : type.getLeaveTypeName(),
                            ((Number) row[1]).longValue(),
                            new BigDecimal(row[2].toString()));
                })
                .sorted(Comparator.comparing(LeaveByType::days).reversed())
                .toList();
    }

    private LeaveSummary leaveSummary(LocalDate today, ZoneId zone) {
        Instant monthStart = monthStartInstant(today, zone);
        Instant nextMonthStart = monthStartInstant(today.withDayOfMonth(1).plusMonths(1), zone);
        return new LeaveSummary(
                leaveRequestRepository.countByRequestStatusAndIsDeletedFalse(PENDING),
                leaveRequestRepository.countApprovedReviewedBetween(monthStart, nextMonthStart),
                leaveRequestRepository.countEmployeesOnLeaveOn(today));
    }

    /** Start of a tenant-local calendar month as an instant. */
    private static Instant monthStartInstant(LocalDate date, ZoneId zone) {
        return date.withDayOfMonth(1).atStartOfDay(zone).toInstant();
    }

    private List<UpcomingHoliday> upcomingHolidays(LocalDate today) {
        // A global holiday and a location holiday can share a date; the admin
        // view is tenant-wide, so each calendar date is reported once.
        Map<LocalDate, com.polar.hrms.att.entity.AttendanceHoliday> byDate =
                new java.util.LinkedHashMap<>();
        for (var holiday : attendanceHolidayRepository.findForRange(
                today, today.plusDays(UPCOMING_HOLIDAY_DAYS))) {
            byDate.putIfAbsent(holiday.getHolidayDate(), holiday);
        }
        var holidays = new ArrayList<>(byDate.values());
        Set<UUID> locationIds = holidays.stream()
                .map(holiday -> holiday.getApplicableWorkLocationId())
                .filter(java.util.Objects::nonNull)
                .collect(Collectors.toSet());
        Map<UUID, String> locationNames = locationIds.isEmpty()
                ? Map.of()
                : workLocationRepository.findAllById(locationIds).stream()
                        .collect(Collectors.toMap(
                                location -> location.getWorkLocationId(),
                                location -> location.getWorkLocationName()));
        return holidays.stream()
                .map(holiday -> DashboardMapper.toUpcomingHoliday(
                        holiday,
                        holiday.getApplicableWorkLocationId() == null
                                ? null
                                : locationNames.get(holiday.getApplicableWorkLocationId())))
                .toList();
    }

    /**
     * Phase 9 D-50 delivery: reads the newest audit events instead of the
     * Phase 8 history union. The audit query is tenant-filtered explicitly
     * in addition to RLS.
     */
    private List<RecentActivity> recentActivity(UUID tenantId) {
        PageRequest limit = PageRequest.of(0, RECENT_ACTIVITY_LIMIT,
                Sort.by(Sort.Direction.DESC, "occurredAt"));
        List<AuditEvent> events = auditEventRepository
                .findByTenantId(tenantId, limit)
                .getContent();
        Map<UUID, String> actorNames = actorNames(events);
        return events.stream()
                .map(event -> new RecentActivity(
                        event.getAction(),
                        event.getOccurredAt(),
                        event.getActorUserId(),
                        event.getActorUserId() == null
                                ? null
                                : actorNames.get(event.getActorUserId()),
                        summary(event),
                        event.getEntityId(),
                        event.getEntityType()))
                .toList();
    }

    /**
     * DASH-012: a readable phrase instead of "Employee created (EMPLOYEE)".
     * The client refines known event types with the actor name and links the
     * reference; this stays the fallback for low-level events.
     */
    private String summary(AuditEvent event) {
        String words = event.getAction().replace('_', ' ').toLowerCase(java.util.Locale.ROOT);
        return Character.toUpperCase(words.charAt(0)) + words.substring(1);
    }

    private Map<UUID, String> actorNames(List<AuditEvent> events) {
        Set<UUID> actorIds = events.stream()
                .map(AuditEvent::getActorUserId)
                .filter(java.util.Objects::nonNull)
                .collect(Collectors.toCollection(HashSet::new));
        if (actorIds.isEmpty()) {
            return Map.of();
        }
        return tenantUserRepository.findAllById(actorIds).stream()
                .collect(Collectors.toMap(
                        TenantUser::getTenantUserId,
                        TenantUser::getDisplayName,
                        (first, second) -> first));
    }

    private Map<String, Long> statusCounts(List<Object[]> rows) {
        Map<String, Long> counts = new HashMap<>();
        for (Object[] row : rows) {
            counts.put((String) row[0], ((Number) row[1]).longValue());
        }
        return counts;
    }
}
