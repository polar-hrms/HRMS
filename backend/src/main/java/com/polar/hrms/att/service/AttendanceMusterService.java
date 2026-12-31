package com.polar.hrms.att.service;

import com.polar.hrms.att.dto.AttendanceMusterResponse;
import com.polar.hrms.att.dto.AttendanceMusterResponse.MusterDay;
import com.polar.hrms.att.dto.AttendanceMusterResponse.MusterEmployeeRow;
import com.polar.hrms.att.dto.AttendanceMusterResponse.MusterTotals;
import com.polar.hrms.att.entity.AttendancePolicy;
import com.polar.hrms.att.entity.AttendanceRecord;
import com.polar.hrms.att.repository.AttendanceRecordRepository;
import com.polar.hrms.att.validation.AttendanceValidation;
import com.polar.hrms.audit.service.AuditService;
import com.polar.hrms.common.audit.AuditActor;
import com.polar.hrms.emp.entity.Employee;
import com.polar.hrms.emp.repository.EmployeeRepository;
import com.polar.hrms.exception.BusinessException;
import com.polar.hrms.org.entity.Department;
import com.polar.hrms.org.entity.WorkLocation;
import com.polar.hrms.org.repository.DepartmentRepository;
import com.polar.hrms.org.repository.WorkLocationRepository;
import com.polar.hrms.report.service.ExportService;
import com.polar.hrms.security.AuthenticatedUser;
import com.polar.hrms.shift.entity.Shift;
import com.polar.hrms.shift.entity.ShiftAssignment;
import com.polar.hrms.shift.entity.ShiftWorkingDay;
import com.polar.hrms.shift.repository.ShiftAssignmentRepository;
import com.polar.hrms.shift.repository.ShiftRepository;
import com.polar.hrms.shift.repository.ShiftWorkingDayRepository;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * GAP-M5-02: monthly muster roll. The caller's attendance object scope is
 * applied before data is read; managers see only their team, tenant readers
 * see the filtered tenant workforce. Locked months stay readable and are
 * marked per cell.
 */
@Service
public class AttendanceMusterService {

    private static final int MAX_RANGE_DAYS = 31;
    private static final int MAX_PAGE_SIZE = 100;
    private static final int EXPORT_MAX_EMPLOYEES = 5000;

    private final EmployeeRepository employeeRepository;
    private final AttendanceRecordRepository recordRepository;
    private final AttendancePeriodLockService periodLockService;
    private final AttendanceAccessGuard accessGuard;
    private final AttendanceCalculationService calculation;
    private final AttendanceHolidayResolver holidayResolver;
    private final ShiftAssignmentRepository assignmentRepository;
    private final ShiftRepository shiftRepository;
    private final ShiftWorkingDayRepository workingDayRepository;
    private final WorkLocationRepository workLocationRepository;
    private final DepartmentRepository departmentRepository;
    private final ExportService exportService;
    private final AuditService auditService;
    private final AuditActor auditActor;
    private final TenantAwareTransactionCallback transactionCallback;

    public AttendanceMusterService(
            EmployeeRepository employeeRepository,
            AttendanceRecordRepository recordRepository,
            AttendancePeriodLockService periodLockService,
            AttendanceAccessGuard accessGuard,
            AttendanceCalculationService calculation,
            AttendanceHolidayResolver holidayResolver,
            ShiftAssignmentRepository assignmentRepository,
            ShiftRepository shiftRepository,
            ShiftWorkingDayRepository workingDayRepository,
            WorkLocationRepository workLocationRepository,
            DepartmentRepository departmentRepository,
            ExportService exportService,
            AuditService auditService,
            AuditActor auditActor,
            TenantAwareTransactionCallback transactionCallback) {
        this.employeeRepository = employeeRepository;
        this.recordRepository = recordRepository;
        this.periodLockService = periodLockService;
        this.accessGuard = accessGuard;
        this.calculation = calculation;
        this.holidayResolver = holidayResolver;
        this.assignmentRepository = assignmentRepository;
        this.shiftRepository = shiftRepository;
        this.workingDayRepository = workingDayRepository;
        this.workLocationRepository = workLocationRepository;
        this.departmentRepository = departmentRepository;
        this.exportService = exportService;
        this.auditService = auditService;
        this.auditActor = auditActor;
        this.transactionCallback = transactionCallback;
    }

    public AttendanceMusterResponse muster(
            LocalDate from,
            LocalDate to,
            UUID branchId,
            UUID departmentId,
            UUID workLocationId,
            UUID shiftId,
            String status,
            String q,
            int page,
            int size,
            AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        return transactionCallback.executeInTenant(tenantId, () -> {
            LocalDate rangeFrom = from;
            LocalDate rangeTo = to;
            if (rangeFrom == null && rangeTo == null) {
                LocalDate today = calculation.tenantToday(tenantId);
                rangeFrom = today.withDayOfMonth(1);
                rangeTo = today.withDayOfMonth(today.lengthOfMonth());
            } else {
                if (rangeFrom == null || rangeTo == null) {
                    throw validationError("Both from and to dates are required together");
                }
                validateRange(rangeFrom, rangeTo);
            }
            String normalizedStatus = status == null || status.isBlank()
                    ? null : AttendanceValidation.normalizeStatus(status);
            String pattern = q == null || q.isBlank()
                    ? null : "%" + q.trim().toLowerCase(Locale.ROOT) + "%";
            int safePage = Math.max(page, 0);
            int safeSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);

            MusterContext context = buildContext(
                    tenantId, principal, rangeFrom, rangeTo,
                    branchId, departmentId, workLocationId, shiftId, pattern);
            List<MusterEmployeeRow> filtered = context.rows().stream()
                    .filter(row -> normalizedStatus == null || row.days().stream()
                            .anyMatch(day -> normalizedStatus.equals(day.status())))
                    .toList();
            long totalElements = filtered.size();
            int totalPages = totalElements == 0
                    ? 0
                    : (int) Math.ceil((double) totalElements / safeSize);
            int start = Math.min(safePage * safeSize, filtered.size());
            int end = Math.min(start + safeSize, filtered.size());
            List<MusterEmployeeRow> content = filtered.subList(start, end);
            boolean periodLocked = context.locks().values().stream().anyMatch(Boolean::booleanValue);
            return new AttendanceMusterResponse(
                    rangeFrom,
                    rangeTo,
                    context.dates(),
                    periodLocked,
                    content,
                    safePage,
                    safeSize,
                    totalElements,
                    totalPages);
        });
    }

    public ExportService.ExportFile export(
            LocalDate from,
            LocalDate to,
            UUID branchId,
            UUID departmentId,
            UUID workLocationId,
            UUID shiftId,
            String status,
            String q,
            String format,
            AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        return transactionCallback.executeInTenant(tenantId, () -> {
            LocalDate rangeFrom = from;
            LocalDate rangeTo = to;
            if (rangeFrom == null && rangeTo == null) {
                LocalDate today = calculation.tenantToday(tenantId);
                rangeFrom = today.withDayOfMonth(1);
                rangeTo = today.withDayOfMonth(today.lengthOfMonth());
            } else {
                if (rangeFrom == null || rangeTo == null) {
                    throw validationError("Both from and to dates are required together");
                }
                validateRange(rangeFrom, rangeTo);
            }
            String normalizedStatus = status == null || status.isBlank()
                    ? null : AttendanceValidation.normalizeStatus(status);
            String pattern = q == null || q.isBlank()
                    ? null : "%" + q.trim().toLowerCase(Locale.ROOT) + "%";

            MusterContext context = buildContext(
                    tenantId, principal, rangeFrom, rangeTo,
                    branchId, departmentId, workLocationId, shiftId, pattern);
            List<MusterEmployeeRow> filtered = context.rows().stream()
                    .filter(row -> normalizedStatus == null || row.days().stream()
                            .anyMatch(day -> normalizedStatus.equals(day.status())))
                    .toList();
            if (filtered.size() > EXPORT_MAX_EMPLOYEES) {
                throw new BusinessException(HttpStatus.BAD_REQUEST, "EXPORT_TOO_LARGE",
                        "Export exceeds the maximum row limit of " + EXPORT_MAX_EMPLOYEES);
            }
            List<String> headers = new ArrayList<>();
            headers.add("employeeCode");
            headers.add("employeeName");
            headers.add("department");
            headers.add("workLocation");
            for (LocalDate date : context.dates()) {
                headers.add(date.toString());
            }
            headers.add("expectedWorkingDays");
            headers.add("presentDays");
            headers.add("workFromHomeDays");
            headers.add("halfDays");
            headers.add("absentDays");
            headers.add("onLeaveDays");
            headers.add("holidayDays");
            headers.add("weeklyOffDays");
            headers.add("notMarkedDays");
            headers.add("lateCount");
            headers.add("totalWorkedMinutes");
            List<List<?>> rows = new ArrayList<>();
            for (MusterEmployeeRow row : filtered) {
                List<Object> values = new ArrayList<>();
                values.add(row.employeeCode());
                values.add(row.employeeName());
                values.add(row.departmentName());
                values.add(row.workLocationName());
                for (MusterDay day : row.days()) {
                    values.add(day.status());
                }
                values.add(row.totals().expectedWorkingDays());
                values.add(row.totals().presentDays());
                values.add(row.totals().workFromHomeDays());
                values.add(row.totals().halfDays());
                values.add(row.totals().absentDays());
                values.add(row.totals().onLeaveDays());
                values.add(row.totals().holidayDays());
                values.add(row.totals().weeklyOffDays());
                values.add(row.totals().notMarkedDays());
                values.add(row.totals().lateCount());
                values.add(row.totals().totalWorkedMinutes());
                rows.add(values);
            }
            ExportService.ExportFile file = exportService.export(
                    format,
                    "attendance-muster-" + rangeFrom + "-to-" + rangeTo,
                    "Muster Roll",
                    headers,
                    rows);
            Map<String, Object> metadata = new LinkedHashMap<>();
            metadata.put("from", rangeFrom.toString());
            metadata.put("to", rangeTo.toString());
            metadata.put("format", file.filename().endsWith(".xlsx") ? "xlsx" : "csv");
            metadata.put("rowCount", filtered.size());
            if (branchId != null) {
                metadata.put("branchId", branchId.toString());
            }
            if (departmentId != null) {
                metadata.put("departmentId", departmentId.toString());
            }
            if (workLocationId != null) {
                metadata.put("workLocationId", workLocationId.toString());
            }
            if (shiftId != null) {
                metadata.put("shiftId", shiftId.toString());
            }
            if (normalizedStatus != null) {
                metadata.put("status", normalizedStatus);
            }
            auditService.record("ATTENDANCE_MUSTER_EXPORTED", "ATTENDANCE_MUSTER",
                    null, metadata);
            return file;
        });
    }

    private MusterContext buildContext(
            UUID tenantId,
            AuthenticatedUser principal,
            LocalDate from,
            LocalDate to,
            UUID branchId,
            UUID departmentId,
            UUID workLocationId,
            UUID shiftId,
            String q) {
        Set<UUID> readable = accessGuard.readableEmployeeIds(principal);
        AttendancePolicy policy = calculation.requirePolicy(tenantId);
        LocalDate today = calculation.tenantToday(tenantId);
        List<LocalDate> dates = new ArrayList<>();
        for (LocalDate date = from; !date.isAfter(to); date = date.plusDays(1)) {
            dates.add(date);
        }
        Map<YearMonth, Boolean> locks = new LinkedHashMap<>();
        for (LocalDate date : dates) {
            locks.computeIfAbsent(YearMonth.of(date.getYear(), date.getMonthValue()),
                    key -> periodLockService.isLocked(date));
        }
        Set<UUID> shiftEmployeeIds = shiftId == null
                ? null
                : new HashSet<>(assignmentRepository.findEmployeeIdsForShift(
                        shiftId, from, to));
        Map<UUID, WorkLocation> locations = new HashMap<>();
        Map<UUID, Department> departments = new HashMap<>();
        List<Employee> employees = employeeRepository.findAttendanceWorkforce(to).stream()
                .filter(employee -> readable == null || readable.contains(employee.getEmployeeId()))
                .filter(employee -> departmentId == null
                        || departmentId.equals(employee.getDepartmentId()))
                .filter(employee -> workLocationId == null
                        || workLocationId.equals(employee.getWorkLocationId()))
                .filter(employee -> shiftEmployeeIds == null
                        || shiftEmployeeIds.contains(employee.getEmployeeId()))
                .filter(employee -> branchId == null
                        || branchId.equals(branchIdOf(employee, locations)))
                .filter(employee -> q == null || matchesQuery(employee, q))
                .toList();
        List<MusterEmployeeRow> rows = new ArrayList<>();
        for (Employee employee : employees) {
            WorkLocation location = employee.getWorkLocationId() == null
                    ? null
                    : locations.computeIfAbsent(employee.getWorkLocationId(),
                            key -> workLocationRepository.findActiveById(key).orElse(null));
            Department department = employee.getDepartmentId() == null
                    ? null
                    : departments.computeIfAbsent(employee.getDepartmentId(),
                            key -> departmentRepository.findActiveById(key).orElse(null));
            rows.add(buildRow(employee, department, location, from, to, today,
                    policy, dates, locks));
        }
        return new MusterContext(dates, locks, rows);
    }

    private UUID branchIdOf(Employee employee, Map<UUID, WorkLocation> locations) {
        if (employee.getWorkLocationId() == null) {
            return null;
        }
        WorkLocation location = locations.computeIfAbsent(
                employee.getWorkLocationId(),
                key -> workLocationRepository.findActiveById(key).orElse(null));
        return location == null ? null : location.getBranchId();
    }

    private boolean matchesQuery(Employee employee, String pattern) {
        return contains(employee.getFirstName(), pattern)
                || contains(employee.getMiddleName(), pattern)
                || contains(employee.getLastName(), pattern)
                || contains(employee.getEmployeeCode(), pattern);
    }

    private boolean contains(String value, String pattern) {
        return value != null && value.toLowerCase(Locale.ROOT).contains(
                pattern.substring(1, pattern.length() - 1));
    }

    private MusterEmployeeRow buildRow(
            Employee employee,
            Department department,
            WorkLocation location,
            LocalDate from,
            LocalDate to,
            LocalDate today,
            AttendancePolicy policy,
            List<LocalDate> dates,
            Map<YearMonth, Boolean> locks) {
        Map<LocalDate, AttendanceRecord> records = recordRepository
                .findForEmployee(employee.getEmployeeId(), from, to).stream()
                .collect(Collectors.toMap(
                        AttendanceRecord::getAttendanceDate,
                        Function.identity(),
                        (first, second) -> first));
        List<ShiftAssignment> assignments =
                assignmentRepository.findHistory(employee.getEmployeeId());
        Set<UUID> shiftIds = assignments.stream()
                .map(ShiftAssignment::getShiftId)
                .collect(Collectors.toSet());
        Map<UUID, Shift> shifts = shiftIds.isEmpty()
                ? Map.of()
                : shiftRepository.findAllById(shiftIds).stream()
                        .collect(Collectors.toMap(Shift::getShiftId, Function.identity()));
        Map<UUID, Set<Integer>> workingDays = shiftIds.isEmpty()
                ? Map.of()
                : workingDayRepository.findByShiftIds(shiftIds).stream()
                        .collect(Collectors.groupingBy(
                                ShiftWorkingDay::getShiftId,
                                Collectors.mapping(
                                        day -> (int) day.getDayOfWeek(),
                                        Collectors.toSet())));
        Set<LocalDate> holidays = new HashSet<>(holidayResolver
                .resolvedHolidaysForEmployee(employee.getEmployeeId(),
                        employee.getWorkLocationId(), from, to));
        List<MusterDay> days = new ArrayList<>();
        int presentDays = 0;
        int workFromHomeDays = 0;
        int halfDays = 0;
        int absentDays = 0;
        int onLeaveDays = 0;
        int holidayDays = 0;
        int weeklyOffDays = 0;
        int notMarkedDays = 0;
        int lateCount = 0;
        long totalWorkedMinutes = 0;
        int expectedWorkingDays = 0;
        for (LocalDate date : dates) {
            boolean locked = locks.getOrDefault(
                    YearMonth.of(date.getYear(), date.getMonthValue()), false);
            AttendanceRecord record = records.get(date);
            String status;
            if (record != null) {
                status = record.getAttendanceStatus();
            } else if (holidays.contains(date)) {
                status = AttendanceRecord.STATUS_HOLIDAY;
            } else if (!isWorkingDay(date, employee, policy, assignments, shifts, workingDays)) {
                status = AttendanceRecord.STATUS_WEEKLY_OFF;
            } else {
                status = AttendanceRecord.STATUS_NOT_MARKED;
            }
            if (!holidays.contains(date) && !AttendanceRecord.STATUS_HOLIDAY.equals(status)
                    && !AttendanceRecord.STATUS_WEEKLY_OFF.equals(status)
                    && isWorkingDay(date, employee, policy, assignments, shifts, workingDays)
                    && !date.isAfter(today)) {
                expectedWorkingDays++;
            }
            switch (status) {
                case AttendanceRecord.STATUS_PRESENT -> presentDays++;
                case AttendanceRecord.STATUS_WORK_FROM_HOME -> workFromHomeDays++;
                case AttendanceRecord.STATUS_HALF_DAY -> halfDays++;
                case AttendanceRecord.STATUS_ABSENT -> absentDays++;
                case AttendanceRecord.STATUS_ON_LEAVE -> onLeaveDays++;
                case AttendanceRecord.STATUS_HOLIDAY -> holidayDays++;
                case AttendanceRecord.STATUS_WEEKLY_OFF -> weeklyOffDays++;
                default -> notMarkedDays++;
            }
            if (record != null) {
                totalWorkedMinutes += record.getWorkedMinutes() == null
                        ? 0 : record.getWorkedMinutes();
                if (record.getLateMinutes() > 0) {
                    lateCount++;
                }
            }
            days.add(new MusterDay(
                    date,
                    status,
                    locked,
                    record != null,
                    record == null ? null : record.getCheckInAt(),
                    record == null ? null : record.getCheckOutAt(),
                    record == null ? null : record.getWorkedMinutes(),
                    record == null ? 0 : record.getLateMinutes(),
                    record == null ? 0 : record.getEarlyDepartureMinutes()));
        }
        MusterTotals totals = new MusterTotals(
                dates.size(),
                expectedWorkingDays,
                presentDays,
                workFromHomeDays,
                halfDays,
                absentDays,
                onLeaveDays,
                holidayDays,
                weeklyOffDays,
                notMarkedDays,
                lateCount,
                totalWorkedMinutes);
        return new MusterEmployeeRow(
                employee.getEmployeeId(),
                employee.getEmployeeCode(),
                calculation.employeeName(employee),
                employee.getDepartmentId(),
                department == null ? null : department.getDepartmentName(),
                employee.getWorkLocationId(),
                location == null ? null : location.getWorkLocationName(),
                days,
                totals);
    }

    private boolean isWorkingDay(
            LocalDate date,
            Employee employee,
            AttendancePolicy policy,
            List<ShiftAssignment> assignments,
            Map<UUID, Shift> shifts,
            Map<UUID, Set<Integer>> workingDays) {
        ShiftAssignment assignment = assignments.stream()
                .filter(candidate -> !candidate.getEffectiveFrom().isAfter(date))
                .filter(candidate -> candidate.getEffectiveTo() == null
                        || !candidate.getEffectiveTo().isBefore(date))
                .findFirst()
                .orElse(null);
        if (assignment != null) {
            Shift shift = shifts.get(assignment.getShiftId());
            if (shift != null) {
                return workingDays.getOrDefault(shift.getShiftId(), Set.of())
                        .contains(date.getDayOfWeek().getValue());
            }
        }
        Collection<Integer> weeklyOff = policy.getWeeklyOffDays();
        return weeklyOff == null || !weeklyOff.contains(date.getDayOfWeek().getValue());
    }

    private void validateRange(LocalDate from, LocalDate to) {
        if (to.isBefore(from)) {
            throw validationError("Muster end date cannot be before the start date");
        }
        if (ChronoUnit.DAYS.between(from, to) >= MAX_RANGE_DAYS) {
            throw validationError("Muster roll range cannot exceed one month");
        }
    }

    private BusinessException validationError(String message) {
        return new BusinessException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", message);
    }

    private record MusterContext(
            List<LocalDate> dates,
            Map<YearMonth, Boolean> locks,
            List<MusterEmployeeRow> rows) {
    }
}
