package com.polar.hrms.att.service;

import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;
import com.polar.hrms.att.dto.AttendanceCheckInRequest;
import com.polar.hrms.att.dto.AttendanceCompanySummaryResponse;
import com.polar.hrms.att.dto.AttendanceCheckOutRequest;
import com.polar.hrms.att.dto.AttendanceCorrectionRequest;
import com.polar.hrms.att.dto.AttendanceHistoryResponse;
import com.polar.hrms.att.dto.AttendanceManualEntryRequest;
import com.polar.hrms.att.dto.AttendanceRecordResponse;
import com.polar.hrms.att.dto.AttendanceSummaryResponse;
import com.polar.hrms.att.dto.MyAttendanceResponse;
import com.polar.hrms.att.entity.AttendanceHistory;
import com.polar.hrms.att.entity.AttendancePolicy;
import com.polar.hrms.att.entity.AttendanceRecord;
import com.polar.hrms.att.mapper.AttendanceMapper;
import com.polar.hrms.att.repository.AttendanceHistoryRepository;
import com.polar.hrms.att.repository.AttendancePolicyRepository;
import com.polar.hrms.att.repository.AttendanceRecordRepository;
import com.polar.hrms.att.validation.AttendanceValidation;
import com.polar.hrms.audit.service.AuditService;
import com.polar.hrms.common.audit.AuditActor;
import com.polar.hrms.common.dto.PageResponse;
import com.polar.hrms.emp.entity.Employee;
import com.polar.hrms.emp.entity.EmployeeExitProcess;
import com.polar.hrms.emp.repository.EmployeeExitProcessRepository;
import com.polar.hrms.emp.repository.EmployeeRepository;
import com.polar.hrms.exception.BusinessException;
import com.polar.hrms.observability.HrmsMetrics;
import com.polar.hrms.platform.entity.SysPunchType;
import com.polar.hrms.platform.repository.SysPunchTypeRepository;
import com.polar.hrms.org.entity.WorkLocation;
import com.polar.hrms.org.repository.WorkLocationRepository;
import com.polar.hrms.security.AuthenticatedUser;
import com.polar.hrms.security.IpAllowlist;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

@Service
public class AttendanceRecordService {

    private final AttendanceRecordRepository recordRepository;
    private final AttendanceHistoryRepository historyRepository;
    private final AttendancePolicyRepository policyRepository;
    private final AttendancePeriodLockService periodLockService;
    private final EmployeeRepository employeeRepository;
    private final AttendanceCalculationService calculation;
    private final AttendanceAccessGuard accessGuard;
    private final TenantAwareTransactionCallback transactionCallback;
    private final AuditActor auditActor;
    private final AuditService auditService;
    private final HrmsMetrics metrics;
    private final JsonMapper objectMapper;
    private final SysPunchTypeRepository punchTypeRepository;
    private final EmployeeExitProcessRepository exitProcessRepository;
    private final WorkLocationRepository workLocationRepository;

    public AttendanceRecordService(
            AttendanceRecordRepository recordRepository,
            AttendanceHistoryRepository historyRepository,
            AttendancePolicyRepository policyRepository,
            AttendancePeriodLockService periodLockService,
            EmployeeRepository employeeRepository,
            AttendanceCalculationService calculation,
            AttendanceAccessGuard accessGuard,
            TenantAwareTransactionCallback transactionCallback,
            AuditActor auditActor,
            AuditService auditService,
            HrmsMetrics metrics,
            JsonMapper objectMapper,
            SysPunchTypeRepository punchTypeRepository,
            EmployeeExitProcessRepository exitProcessRepository,
            WorkLocationRepository workLocationRepository) {
        this.recordRepository = recordRepository;
        this.historyRepository = historyRepository;
        this.policyRepository = policyRepository;
        this.periodLockService = periodLockService;
        this.employeeRepository = employeeRepository;
        this.calculation = calculation;
        this.accessGuard = accessGuard;
        this.transactionCallback = transactionCallback;
        this.auditActor = auditActor;
        this.auditService = auditService;
        this.metrics = metrics;
        this.objectMapper = objectMapper;
        this.punchTypeRepository = punchTypeRepository;
        this.exitProcessRepository = exitProcessRepository;
        this.workLocationRepository = workLocationRepository;
    }

    public AttendanceRecordResponse checkIn(
            AttendanceCheckInRequest request, AuthenticatedUser principal, String clientIp) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        boolean workFromHome = Boolean.TRUE.equals(request.workFromHome());
        String remarks = AttendanceValidation.normalizeOptional(request.remarks());
        Instant now = Instant.now();

        return transactionCallback.executeInTenant(tenantId, () -> {
            Employee self = accessGuard.requireSelf(principal);
            enforceNetworkAllowed(self, clientIp);
            LocalDate attendanceDate = calculation.deriveAttendanceDate(tenantId, self, now);
            ensureUnlocked(attendanceDate);

            Optional<AttendanceRecord> existing = recordRepository
                    .findActiveByEmployeeAndDate(self.getEmployeeId(), attendanceDate);
            if (existing.isPresent() && existing.get().getCheckInAt() != null) {
                throw existing.get().getCheckOutAt() == null
                        ? AttendanceValidation.alreadyCheckedIn()
                        : AttendanceValidation.alreadyExists(attendanceDate);
            }
            if (existing.isPresent()
                    && !AttendanceRecord.STATUS_NOT_MARKED.equals(
                            existing.get().getAttendanceStatus())) {
                throw AttendanceValidation.alreadyExists(attendanceDate);
            }

            AttendanceRecord record = existing.orElseGet(() -> new AttendanceRecord(
                    tenantId, self.getEmployeeId(), attendanceDate, actorId));
            ObjectNode oldValue = existing.map(this::snapshot).orElse(null);

            AttendanceCalculationService.ExpectedWindow window =
                    calculation.expectedWindow(tenantId, self, attendanceDate);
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
            record.applyValues(
                    calculation.presenceStatus(workFromHome),
                    now,
                    null,
                    AttendanceRecord.SOURCE_SELF,
                    null,
                    null,
                    calculation.lateMinutes(now, window),
                    0,
                    remarks,
                    actorId);
            record.linkPunchTypes(punchTypeId(AttendanceRecord.SOURCE_SELF_WEB), null);

            AttendanceRecord saved = recordRepository.saveAndFlush(record);
            writeHistory(
                    tenantId,
                    saved,
                    AttendanceHistory.CHANGE_CHECK_IN,
                    oldValue,
                    snapshot(saved),
                    actorId,
                    remarks);
            metrics.checkIn();
            return AttendanceMapper.toResponse(saved, self);
        });
    }

    public AttendanceRecordResponse checkOut(
            AttendanceCheckOutRequest request, AuthenticatedUser principal, String clientIp) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        String remarks = AttendanceValidation.normalizeOptional(request.remarks());
        Instant now = Instant.now();

        return transactionCallback.executeInTenant(tenantId, () -> {
            Employee self = accessGuard.requireSelf(principal);
            enforceNetworkAllowed(self, clientIp);
            List<AttendanceRecord> open = recordRepository
                    .findOpenCheckIns(self.getEmployeeId());
            if (open.isEmpty()) {
                throw AttendanceValidation.noOpenCheckIn();
            }
            AttendanceRecord record = open.get(0);
            ensureUnlocked(record.getAttendanceDate());
            if (now.isBefore(record.getCheckInAt())) {
                throw AttendanceValidation.validationError(
                        "Check-out time must be after check-in time");
            }

            AttendancePolicy policy = calculation.requirePolicy(tenantId);
            AttendanceCalculationService.ExpectedWindow window =
                    windowFor(record, tenantId, self, policy);
            int workedMinutes = calculation.workedMinutes(
                    record.getCheckInAt(), now, record.getBreakMinutes());
            boolean workFromHome =
                    AttendanceRecord.STATUS_WORK_FROM_HOME.equals(record.getAttendanceStatus());
            ObjectNode oldValue = snapshot(record);

            record.applyValues(
                    calculation.completedPresenceStatus(workFromHome, workedMinutes, policy),
                    record.getCheckInAt(),
                    now,
                    record.getCheckInSource(),
                    AttendanceRecord.SOURCE_SELF,
                    workedMinutes,
                    calculation.lateMinutes(record.getCheckInAt(), window),
                    calculation.earlyDepartureMinutes(
                            now, window, policy.getEarlyDepartureGraceMinutes()),
                    remarks,
                    actorId);
            record.linkPunchTypes(
                    record.getCheckInPunchTypeId(),
                    punchTypeId(AttendanceRecord.SOURCE_SELF_WEB));

            AttendanceRecord saved = recordRepository.saveAndFlush(record);
            writeHistory(
                    tenantId,
                    saved,
                    AttendanceHistory.CHANGE_CHECK_OUT,
                    oldValue,
                    snapshot(saved),
                    actorId,
                    remarks);
            metrics.checkOut();
            return AttendanceMapper.toResponse(saved, self);
        });
    }

    /**
     * GAP-M5-01: when the employee's work location has an IP allow-list, self
     * check-in/out must come from an allowed network. HR manual entry and
     * regularization are not affected.
     */
    private void enforceNetworkAllowed(Employee employee, String clientIp) {
        if (employee.getWorkLocationId() == null) {
            return;
        }
        WorkLocation location = workLocationRepository
                .findActiveById(employee.getWorkLocationId()).orElse(null);
        if (location == null || location.getIpAllowlist() == null
                || location.getIpAllowlist().isBlank()) {
            return;
        }
        if (!IpAllowlist.matches(location.getIpAllowlist(), clientIp)) {
            throw new BusinessException(HttpStatus.FORBIDDEN,
                    "ATTENDANCE_NETWORK_NOT_ALLOWED",
                    "Attendance punches are not allowed from this network");
        }
    }

    public MyAttendanceResponse my(
            LocalDate from, LocalDate to, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        return transactionCallback.executeInTenant(tenantId, () -> {
            Employee self = accessGuard.requireSelf(principal);
            LocalDate today = calculation.tenantToday(tenantId);
            LocalDate effectiveFrom = from == null ? today.withDayOfMonth(1) : from;
            LocalDate effectiveTo = to == null ? today : to;
            AttendanceValidation.validateRange(effectiveFrom, effectiveTo);

            List<AttendanceRecord> records = recordRepository.findForEmployee(
                    self.getEmployeeId(), effectiveFrom, effectiveTo);
            List<AttendanceRecordResponse> responses = records.stream()
                    .map(record -> AttendanceMapper.toResponse(record, self))
                    .toList();
            AttendanceSummaryResponse summary = calculation.summarize(
                    tenantId, self, effectiveFrom, effectiveTo, records);
            return new MyAttendanceResponse(
                    self.getEmployeeId(),
                    self.getEmployeeCode(),
                    calculation.employeeName(self),
                    effectiveFrom,
                    effectiveTo,
                    responses,
                    summary);
        });
    }

    public AttendanceSummaryResponse summary(
            UUID employeeId,
            LocalDate from,
            LocalDate to,
            AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        return transactionCallback.executeInTenant(tenantId, () -> {
            Employee employee = employeeId == null
                    ? accessGuard.requireSelf(principal)
                    : loadEmployee(employeeId);
            if (employeeId != null) {
                accessGuard.requireAttendanceRead(employee, principal);
            }
            LocalDate today = calculation.tenantToday(tenantId);
            LocalDate effectiveFrom = from == null ? today.withDayOfMonth(1) : from;
            LocalDate effectiveTo = to == null ? today : to;
            AttendanceValidation.validateRange(effectiveFrom, effectiveTo);
            List<AttendanceRecord> records = recordRepository.findForEmployee(
                    employee.getEmployeeId(), effectiveFrom, effectiveTo);
            return calculation.summarize(
                    tenantId, employee, effectiveFrom, effectiveTo, records);
        });
    }

    /**
     * Tenant-wide totals for the admin records page. Only stored records are
     * counted; not-marked is the remainder of active employee-days.
     */
    public AttendanceCompanySummaryResponse companySummary(
            LocalDate from,
            LocalDate to,
            AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        LocalDate today = calculation.tenantToday(tenantId);
        LocalDate effectiveFrom = from == null ? today.withDayOfMonth(1) : from;
        LocalDate effectiveTo = to == null ? today : (to.isAfter(today) ? today : to);
        AttendanceValidation.validateRange(effectiveFrom, effectiveTo);
        return transactionCallback.executeInTenant(tenantId, () -> {
            Map<String, Long> counts = new HashMap<>();
            for (Object[] row : recordRepository.countByStatusForRange(
                    effectiveFrom, effectiveTo)) {
                counts.put((String) row[0], ((Number) row[1]).longValue());
            }
            long present = counts.getOrDefault(AttendanceRecord.STATUS_PRESENT, 0L);
            long workFromHome = counts.getOrDefault(
                    AttendanceRecord.STATUS_WORK_FROM_HOME, 0L);
            long halfDay = counts.getOrDefault(AttendanceRecord.STATUS_HALF_DAY, 0L);
            long absent = counts.getOrDefault(AttendanceRecord.STATUS_ABSENT, 0L);
            long onLeave = counts.getOrDefault(AttendanceRecord.STATUS_ON_LEAVE, 0L);
            long marked = present + workFromHome + halfDay + absent + onLeave;
            long employeeDays = expectedEmployeeDays(tenantId, effectiveFrom, effectiveTo);
            return new AttendanceCompanySummaryResponse(
                    effectiveFrom,
                    effectiveTo,
                    marked,
                    present,
                    workFromHome,
                    halfDay,
                    absent,
                    onLeave,
                    Math.max(0L, employeeDays - marked),
                    recordRepository.countLateForRange(effectiveFrom, effectiveTo));
        });
    }

    /**
     * Expected employee-days for the company summary (PA-06). Each employee's
     * window starts no earlier than their joining date, ends no later than
     * their exit last-working day, and counts only shift working days that are
     * not holidays for the employee's work location.
     */
    private long expectedEmployeeDays(UUID tenantId, LocalDate from, LocalDate to) {
        AttendancePolicy policy = calculation.requirePolicy(tenantId);
        long total = 0L;
        for (Employee employee : employeeRepository.findAttendanceWorkforce(to)) {
            LocalDate start = employee.getDateOfJoining() != null
                    && employee.getDateOfJoining().isAfter(from)
                    ? employee.getDateOfJoining()
                    : from;
            Optional<EmployeeExitProcess> exit =
                    exitProcessRepository.findOpenByEmployee(employee.getEmployeeId());
            LocalDate end = to;
            if (exit.isPresent() && exit.get().getLastWorkingDay() != null
                    && exit.get().getLastWorkingDay().isBefore(end)) {
                end = exit.get().getLastWorkingDay();
            }
            boolean workingStatus = Employee.STATUS_ACTIVE.equals(employee.getEmploymentStatus())
                    || Employee.STATUS_ON_NOTICE.equals(employee.getEmploymentStatus());
            if (!workingStatus && exit.isEmpty()) {
                continue;
            }
            if (start.isAfter(end)) {
                continue;
            }
            total += calculation.expectedWorkingDays(employee, start, end, policy);
        }
        return total;
    }

    public PageResponse<AttendanceRecordResponse> list(
            LocalDate from,
            LocalDate to,
            UUID employeeId,
            String status,
            Pageable pageable,
            AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        LocalDate today = calculation.tenantToday(tenantId);
        LocalDate effectiveFrom = from == null ? today.withDayOfMonth(1) : from;
        LocalDate effectiveTo = to == null ? today : to;
        AttendanceValidation.validateRange(effectiveFrom, effectiveTo);
        String normalizedStatus = status == null
                ? null
                : AttendanceValidation.normalizeStatus(status);

        return transactionCallback.executeInTenant(tenantId, () -> {
            Set<UUID> readableEmployees = accessGuard.readableEmployeeIds(principal);
            if (employeeId != null && readableEmployees != null
                    && !readableEmployees.contains(employeeId)) {
                throw new BusinessException(
                        HttpStatus.FORBIDDEN,
                        "FORBIDDEN",
                        "You do not have permission to view this employee's attendance");
            }
            Page<AttendanceRecord> page;
            if (readableEmployees == null) {
                page = recordRepository.searchTenant(
                        effectiveFrom, effectiveTo, employeeId, normalizedStatus, pageable);
            } else if (readableEmployees.isEmpty()) {
                page = new PageImpl<>(List.of(), pageable, 0);
            } else {
                page = recordRepository.searchScoped(
                        effectiveFrom,
                        effectiveTo,
                        employeeId,
                        normalizedStatus,
                        readableEmployees,
                        pageable);
            }

            Map<UUID, Employee> employees = employeeMap(page.getContent());
            List<AttendanceRecordResponse> content = page.getContent().stream()
                    .map(record -> AttendanceMapper.toResponse(
                            record, employees.get(record.getEmployeeId())))
                    .toList();
            return PageResponse.of(page, content);
        });
    }

    public AttendanceRecordResponse get(UUID attendanceId, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        return transactionCallback.executeInTenant(tenantId, () -> {
            AttendanceRecord record = loadRecord(attendanceId);
            Employee employee = loadEmployee(record.getEmployeeId());
            accessGuard.requireAttendanceRead(employee, principal);
            return AttendanceMapper.toResponse(record, employee);
        });
    }

    public List<AttendanceHistoryResponse> history(
            UUID attendanceId, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        return transactionCallback.executeInTenant(tenantId, () -> {
            AttendanceRecord record = loadRecord(attendanceId);
            Employee employee = loadEmployee(record.getEmployeeId());
            accessGuard.requireAttendanceRead(employee, principal);
            return historyRepository.findForAttendance(attendanceId).stream()
                    .map(AttendanceMapper::toResponse)
                    .toList();
        });
    }

    /**
     * HR attendance entry. Locked periods are deliberately not blocked: only
     * holders of ATTENDANCE_WRITE can reach this method, and the README allows
     * authorized administrators to correct locked periods while recording an
     * audit trail. Employee self-service remains blocked by the lock.
     */
    public AttendanceRecordResponse manualEntry(
            AttendanceManualEntryRequest request, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        String status = AttendanceValidation.normalizeStatus(request.status());
        if (AttendanceRecord.STATUS_NOT_MARKED.equals(status)) {
            throw AttendanceValidation.validationError(
                    "NOT_MARKED cannot be set manually");
        }
        LocalDate today = calculation.tenantToday(tenantId);
        if (request.attendanceDate().isAfter(today)) {
            throw AttendanceValidation.futureDate();
        }

        return transactionCallback.executeInTenant(tenantId, () -> {
            Employee employee = loadEmployee(request.employeeId());
            ZoneId zone = calculation.tenantZone(tenantId);
            Instant checkIn = toInstant(request.checkInAt(), zone);
            Instant checkOut = toInstant(request.checkOutAt(), zone);
            AttendanceValidation.validateStatusTimes(status, checkIn, checkOut);
            AttendancePolicy policy = calculation.requirePolicy(tenantId);

            Optional<AttendanceRecord> existing = recordRepository
                    .findActiveByEmployeeAndDate(employee.getEmployeeId(), request.attendanceDate());
            if (existing.isPresent()
                    && !AttendanceRecord.STATUS_NOT_MARKED.equals(
                            existing.get().getAttendanceStatus())) {
                throw AttendanceValidation.alreadyExists(request.attendanceDate());
            }

            AttendanceRecord record = existing.orElseGet(() -> new AttendanceRecord(
                    tenantId, employee.getEmployeeId(), request.attendanceDate(), actorId));
            ObjectNode oldValue = existing.map(this::snapshot).orElse(null);

            AttendanceCalculationService.ExpectedWindow window =
                    calculation.expectedWindow(tenantId, employee, request.attendanceDate());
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
            String checkInSource = AttendanceRecord.SOURCE_HR;
            String checkOutSource = AttendanceRecord.SOURCE_HR;
            UUID checkInPunchTypeId = null;
            UUID checkOutPunchTypeId = null;
            if (request.checkInPunchTypeId() != null) {
                SysPunchType type = requirePunchType(request.checkInPunchTypeId());
                checkInSource = type.getCode();
                checkInPunchTypeId = type.getPunchTypeId();
            }
            if (request.checkOutPunchTypeId() != null) {
                SysPunchType type = requirePunchType(request.checkOutPunchTypeId());
                checkOutSource = type.getCode();
                checkOutPunchTypeId = type.getPunchTypeId();
            }
            applyTimes(
                    record,
                    status,
                    checkIn,
                    checkOut,
                    checkInSource,
                    checkOutSource,
                    checkInPunchTypeId,
                    checkOutPunchTypeId,
                    window,
                    policy,
                    AttendanceValidation.normalizeOptional(request.remarks()),
                    actorId);

            AttendanceRecord saved = recordRepository.saveAndFlush(record);
            writeHistory(
                    tenantId,
                    saved,
                    AttendanceHistory.CHANGE_HR_ENTRY,
                    oldValue,
                    snapshot(saved),
                    actorId,
                    request.remarks());
            auditService.record("ATTENDANCE_MANUAL_ENTRY", "ATTENDANCE",
                    saved.getAttendanceId(),
                    Map.of(
                            "employeeId", employee.getEmployeeId(),
                            "attendanceDate", saved.getAttendanceDate(),
                            "status", saved.getAttendanceStatus()));
            return AttendanceMapper.toResponse(saved, employee);
        });
    }

    public AttendanceRecordResponse correct(
            UUID attendanceId,
            AttendanceCorrectionRequest request,
            AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        String status = AttendanceValidation.normalizeStatus(request.status());
        if (AttendanceRecord.STATUS_NOT_MARKED.equals(status)) {
            throw AttendanceValidation.validationError(
                    "NOT_MARKED cannot be set manually");
        }
        String changeReason = AttendanceValidation.requireReason(request.changeReason());

        return transactionCallback.executeInTenant(tenantId, () -> {
            AttendanceRecord record = recordRepository.findActiveByIdForUpdate(attendanceId)
                    .orElseThrow(() -> AttendanceValidation.notFound("Attendance record"));
            Employee employee = loadEmployee(record.getEmployeeId());
            ZoneId zone = calculation.tenantZone(tenantId);
            Instant checkIn = toInstant(request.checkInAt(), zone);
            Instant checkOut = toInstant(request.checkOutAt(), zone);
            AttendanceValidation.validateStatusTimes(status, checkIn, checkOut);
            AttendancePolicy policy = calculation.requirePolicy(tenantId);
            AttendanceCalculationService.ExpectedWindow window =
                    windowFor(record, tenantId, employee, policy);
            ObjectNode oldValue = snapshot(record);

            String checkInSource = record.getCheckInSource() == null
                    ? AttendanceRecord.SOURCE_HR
                    : record.getCheckInSource();
            String checkOutSource = AttendanceRecord.SOURCE_HR;
            UUID checkInPunchTypeId = request.checkInAt() == null
                    ? record.getCheckInPunchTypeId()
                    : null;
            UUID checkOutPunchTypeId = request.checkOutAt() == null
                    ? record.getCheckOutPunchTypeId()
                    : null;
            if (request.checkInPunchTypeId() != null) {
                SysPunchType type = requirePunchType(request.checkInPunchTypeId());
                checkInSource = type.getCode();
                checkInPunchTypeId = type.getPunchTypeId();
            }
            if (request.checkOutPunchTypeId() != null) {
                SysPunchType type = requirePunchType(request.checkOutPunchTypeId());
                checkOutSource = type.getCode();
                checkOutPunchTypeId = type.getPunchTypeId();
            }
            applyTimes(
                    record,
                    status,
                    checkIn,
                    checkOut,
                    checkInSource,
                    checkOutSource,
                    checkInPunchTypeId,
                    checkOutPunchTypeId,
                    window,
                    policy,
                    AttendanceValidation.normalizeOptional(request.remarks()),
                    actorId);

            AttendanceRecord saved = recordRepository.saveAndFlush(record);
            writeHistory(
                    tenantId,
                    saved,
                    AttendanceHistory.CHANGE_HR_CORRECTION,
                    oldValue,
                    snapshot(saved),
                    actorId,
                    changeReason);
            auditService.record("ATTENDANCE_CORRECTED", "ATTENDANCE",
                    saved.getAttendanceId(),
                    Map.of(
                            "employeeId", employee.getEmployeeId(),
                            "attendanceDate", saved.getAttendanceDate(),
                            "status", saved.getAttendanceStatus()));
            return AttendanceMapper.toResponse(saved, employee);
        });
    }

    /**
     * Applies an approved regularization inside the reviewer's existing tenant
     * transaction. The requested times replace the matching stamp; a stamp the
     * request does not mention is preserved. The existing attendance snapshot
     * is kept so a later shift edit cannot rewrite the historical calculation.
     */
    public AttendanceRecord applyRegularization(
            UUID tenantId,
            Employee employee,
            LocalDate attendanceDate,
            Instant requestedCheckIn,
            Instant requestedCheckOut,
            UUID actorId,
            String remarks) {
        AttendancePolicy policy = calculation.requirePolicy(tenantId);
        Optional<AttendanceRecord> existing = recordRepository
                .findActiveByEmployeeAndDate(employee.getEmployeeId(), attendanceDate);
        AttendanceRecord record = existing.orElseGet(() -> new AttendanceRecord(
                tenantId, employee.getEmployeeId(), attendanceDate, actorId));
        AttendanceCalculationService.ExpectedWindow window =
                windowFor(record, tenantId, employee, policy);

        Instant checkIn = requestedCheckIn != null
                ? requestedCheckIn
                : record.getCheckInAt();
        Instant checkOut = requestedCheckOut != null
                ? requestedCheckOut
                : record.getCheckOutAt();
        if (checkIn == null) {
            throw AttendanceValidation.validationError(
                    "An approved regularization that adds a check-out requires an existing check-in");
        }
        // PA-10: never silently drop a conflicting existing check-out. The
        // approver must correct both times in one request.
        if (checkOut != null && !checkOut.isAfter(checkIn)) {
            throw AttendanceValidation.validationError(
                    "Check-out time must be after check-in time; correct both times in one request");
        }
        AttendanceValidation.validateStatusTimes(AttendanceRecord.STATUS_PRESENT, checkIn, checkOut);

        boolean workFromHome =
                AttendanceRecord.STATUS_WORK_FROM_HOME.equals(record.getAttendanceStatus());
        String status;
        if (checkOut == null) {
            status = calculation.presenceStatus(workFromHome);
        } else {
            int workedMinutes = calculation.workedMinutes(
                    checkIn, checkOut, record.getBreakMinutes());
            status = calculation.completedPresenceStatus(
                    workFromHome, workedMinutes, policy);
        }

        ObjectNode oldValue = existing.map(this::snapshot).orElse(null);
        String checkInSource = requestedCheckIn != null
                ? AttendanceRecord.SOURCE_SELF
                : (record.getCheckInSource() == null
                        ? AttendanceRecord.SOURCE_SELF
                        : record.getCheckInSource());
        String checkOutSource = requestedCheckOut != null
                ? AttendanceRecord.SOURCE_SELF
                : (record.getCheckOutSource() == null
                        ? AttendanceRecord.SOURCE_SELF
                        : record.getCheckOutSource());
        applyTimes(
                record,
                status,
                checkIn,
                checkOut,
                checkInSource,
                checkOutSource,
                record.getCheckInPunchTypeId(),
                record.getCheckOutPunchTypeId(),
                window,
                policy,
                remarks,
                actorId);
        AttendanceRecord saved = recordRepository.saveAndFlush(record);
        writeHistory(
                tenantId,
                saved,
                AttendanceHistory.CHANGE_REGULARIZATION_APPROVED,
                oldValue,
                snapshot(saved),
                actorId,
                remarks);
        return saved;
    }

    private void applyTimes(
            AttendanceRecord record,
            String status,
            Instant checkIn,
            Instant checkOut,
            String checkInSource,
            String checkOutSource,
            UUID checkInPunchTypeId,
            UUID checkOutPunchTypeId,
            AttendanceCalculationService.ExpectedWindow window,
            AttendancePolicy policy,
            String remarks,
            UUID actorId) {
        boolean presence = AttendanceValidation.PRESENCE_STATUSES.contains(status);
        Integer workedMinutes = null;
        int lateMinutes = 0;
        int earlyDepartureMinutes = 0;
        if (presence) {
            lateMinutes = calculation.lateMinutes(checkIn, window);
            if (checkOut != null) {
                workedMinutes = calculation.workedMinutes(
                        checkIn, checkOut, record.getBreakMinutes());
                earlyDepartureMinutes = calculation.earlyDepartureMinutes(
                        checkOut, window, policy.getEarlyDepartureGraceMinutes());
            }
        }
        record.applyValues(
                status,
                presence ? checkIn : null,
                presence ? checkOut : null,
                presence ? checkInSource : null,
                presence && checkOut != null ? checkOutSource : null,
                workedMinutes,
                lateMinutes,
                earlyDepartureMinutes,
                remarks,
                actorId);
        record.linkPunchTypes(
                presence ? checkInPunchTypeId : null,
                presence && checkOut != null ? checkOutPunchTypeId : null);
    }

    private UUID punchTypeId(String code) {
        return punchTypeRepository.findByCodeAndIsDeletedFalse(code)
                .filter(SysPunchType::isActive)
                .map(SysPunchType::getPunchTypeId)
                .orElse(null);
    }

    private SysPunchType requirePunchType(UUID punchTypeId) {
        return punchTypeRepository.findById(punchTypeId)
                .filter(type -> !type.isDeleted() && type.isActive())
                .orElseThrow(() -> AttendanceValidation.validationError(
                        "Punch type does not exist in the global masters"));
    }

    private AttendanceCalculationService.ExpectedWindow windowFor(
            AttendanceRecord record,
            UUID tenantId,
            Employee employee,
            AttendancePolicy policy) {
        if (record.getExpectedStartAt() != null && record.getExpectedEndAt() != null) {
            return new AttendanceCalculationService.ExpectedWindow(
                    record.getShiftId(),
                    record.getShiftCode(),
                    record.getShiftName(),
                    record.getShiftStartTime(),
                    record.getShiftEndTime(),
                    Boolean.TRUE.equals(record.getShiftIsOvernight()),
                    record.getExpectedStartAt(),
                    record.getExpectedEndAt(),
                    policy.getGracePeriodMinutes(),
                    record.getBreakMinutes());
        }
        AttendanceCalculationService.ExpectedWindow window =
                calculation.expectedWindow(tenantId, employee, record.getAttendanceDate());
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
        return window;
    }

    private void ensureUnlocked(LocalDate attendanceDate) {
        if (periodLockService.isLocked(attendanceDate)) {
            throw AttendanceValidation.periodLocked(attendanceDate);
        }
    }

    private AttendanceRecord loadRecord(UUID attendanceId) {
        return recordRepository.findActiveById(attendanceId)
                .orElseThrow(() -> AttendanceValidation.notFound("Attendance record"));
    }

    private Employee loadEmployee(UUID employeeId) {
        return employeeRepository.findActiveById(employeeId)
                .orElseThrow(() -> AttendanceValidation.employeeNotFound(employeeId));
    }

    private Map<UUID, Employee> employeeMap(List<AttendanceRecord> records) {
        Set<UUID> ids = new HashSet<>();
        for (AttendanceRecord record : records) {
            ids.add(record.getEmployeeId());
        }
        Map<UUID, Employee> employees = new HashMap<>();
        if (!ids.isEmpty()) {
            for (Employee employee : employeeRepository.findActiveByIds(ids)) {
                employees.put(employee.getEmployeeId(), employee);
            }
        }
        return employees;
    }

    private void writeHistory(
            UUID tenantId,
            AttendanceRecord record,
            String changeType,
            ObjectNode oldValue,
            ObjectNode newValue,
            UUID actorId,
            String reason) {
        historyRepository.save(new AttendanceHistory(
                tenantId,
                record.getAttendanceId(),
                changeType,
                oldValue,
                newValue,
                Instant.now(),
                actorId,
                AttendanceValidation.normalizeOptional(reason)));
    }

    private ObjectNode snapshot(AttendanceRecord record) {
        ObjectNode node = objectMapper.createObjectNode();
        node.put("attendanceStatus", record.getAttendanceStatus());
        putInstant(node, "checkInAt", record.getCheckInAt());
        putInstant(node, "checkOutAt", record.getCheckOutAt());
        node.put("checkInSource", record.getCheckInSource());
        node.put("checkOutSource", record.getCheckOutSource());
        putInteger(node, "workedMinutes", record.getWorkedMinutes());
        node.put("lateMinutes", record.getLateMinutes());
        node.put("earlyDepartureMinutes", record.getEarlyDepartureMinutes());
        node.put("remarks", record.getRemarks());
        return node;
    }

    private void putInstant(ObjectNode node, String field, Instant value) {
        if (value == null) {
            node.putNull(field);
        } else {
            node.put(field, value.toString());
        }
    }

    private void putInteger(ObjectNode node, String field, Integer value) {
        if (value == null) {
            node.putNull(field);
        } else {
            node.put(field, value);
        }
    }

    private Instant toInstant(LocalDateTime value, ZoneId zone) {
        return value == null ? null : value.atZone(zone).toInstant();
    }
}
