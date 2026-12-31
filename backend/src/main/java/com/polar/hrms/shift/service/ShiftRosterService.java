package com.polar.hrms.shift.service;

import com.polar.hrms.att.entity.AttendanceHoliday;
import com.polar.hrms.att.service.AttendanceHolidayResolver;
import com.polar.hrms.common.audit.AuditActor;
import com.polar.hrms.emp.entity.Employee;
import com.polar.hrms.emp.repository.EmployeeRepository;
import com.polar.hrms.exception.BusinessException;
import com.polar.hrms.lev.entity.LeaveRequest;
import com.polar.hrms.lev.entity.LeaveType;
import com.polar.hrms.lev.repository.LeaveRequestRepository;
import com.polar.hrms.lev.repository.LeaveTypeRepository;
import com.polar.hrms.org.entity.Department;
import com.polar.hrms.org.entity.WorkLocation;
import com.polar.hrms.org.repository.DepartmentRepository;
import com.polar.hrms.org.repository.WorkLocationRepository;
import com.polar.hrms.org.service.TeamLeadLookup;
import com.polar.hrms.security.AuthenticatedUser;
import com.polar.hrms.shift.dto.ShiftAssignmentRequest;
import com.polar.hrms.shift.dto.ShiftRosterDtos.BulkAssignError;
import com.polar.hrms.shift.dto.ShiftRosterDtos.BulkAssignRequest;
import com.polar.hrms.shift.dto.ShiftRosterDtos.BulkAssignResponse;
import com.polar.hrms.shift.dto.ShiftRosterDtos.RosterEntry;
import com.polar.hrms.shift.dto.ShiftRosterDtos.RosterResponse;
import com.polar.hrms.shift.entity.Shift;
import com.polar.hrms.shift.entity.ShiftAssignment;
import com.polar.hrms.shift.repository.ShiftAssignmentRepository;
import com.polar.hrms.shift.repository.ShiftRepository;
import com.polar.hrms.shift.repository.ShiftRotationAssignmentRepository;
import com.polar.hrms.shift.validation.ShiftValidation;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * GAP-M7-01: bulk shift assignment and roster grid.
 */
@Service
public class ShiftRosterService {

    private static final int MAX_ROSTER_DAYS = 62;
    private static final LocalDate OPEN_ENDED = LocalDate.of(9999, 12, 31);

    private final ShiftAssignmentService assignmentService;
    private final EmployeeShiftLookup shiftLookup;
    private final ShiftRotationService rotationService;
    private final ShiftAssignmentRepository assignmentRepository;
    private final ShiftRotationAssignmentRepository rotationAssignmentRepository;
    private final ShiftRepository shiftRepository;
    private final EmployeeRepository employeeRepository;
    private final DepartmentRepository departmentRepository;
    private final WorkLocationRepository workLocationRepository;
    private final LeaveRequestRepository leaveRequestRepository;
    private final LeaveTypeRepository leaveTypeRepository;
    private final AttendanceHolidayResolver holidayResolver;
    private final TeamLeadLookup teamLeadLookup;
    private final TenantAwareTransactionCallback transactionCallback;
    private final AuditActor auditActor;
    private final boolean autoClosePreviousOnReassign;

    public ShiftRosterService(
            ShiftAssignmentService assignmentService,
            EmployeeShiftLookup shiftLookup,
            ShiftRotationService rotationService,
            ShiftAssignmentRepository assignmentRepository,
            ShiftRotationAssignmentRepository rotationAssignmentRepository,
            ShiftRepository shiftRepository,
            EmployeeRepository employeeRepository,
            DepartmentRepository departmentRepository,
            WorkLocationRepository workLocationRepository,
            LeaveRequestRepository leaveRequestRepository,
            LeaveTypeRepository leaveTypeRepository,
            AttendanceHolidayResolver holidayResolver,
            TeamLeadLookup teamLeadLookup,
            TenantAwareTransactionCallback transactionCallback,
            AuditActor auditActor,
            @Value("${app.shift.auto-close-previous-on-reassign:true}")
            boolean autoClosePreviousOnReassign) {
        this.assignmentService = assignmentService;
        this.shiftLookup = shiftLookup;
        this.rotationService = rotationService;
        this.assignmentRepository = assignmentRepository;
        this.rotationAssignmentRepository = rotationAssignmentRepository;
        this.shiftRepository = shiftRepository;
        this.employeeRepository = employeeRepository;
        this.departmentRepository = departmentRepository;
        this.workLocationRepository = workLocationRepository;
        this.leaveRequestRepository = leaveRequestRepository;
        this.leaveTypeRepository = leaveTypeRepository;
        this.holidayResolver = holidayResolver;
        this.teamLeadLookup = teamLeadLookup;
        this.transactionCallback = transactionCallback;
        this.auditActor = auditActor;
        this.autoClosePreviousOnReassign = autoClosePreviousOnReassign;
    }

    public BulkAssignResponse bulkAssign(
            BulkAssignRequest request, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        ShiftValidation.validateEffectiveDates(request.effectiveFrom(), request.effectiveTo());
        LocalDate upperBound = request.effectiveTo() == null
                ? OPEN_ENDED : request.effectiveTo();
        return transactionCallback.executeInTenant(tenantId, () -> {
            Shift shift = shiftRepository.findActiveById(request.shiftId())
                    .orElseThrow(() -> ShiftValidation.notFound("Shift"));
            if (!shift.isActive()) {
                throw ShiftValidation.validationError(
                        "Inactive shifts cannot be assigned to employees");
            }
            List<Employee> candidates = resolveCandidates(request, tenantId);
            if (candidates.isEmpty()) {
                throw new BusinessException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
                        "Select at least one employee or a filter that matches employees");
            }
            List<BulkAssignError> errors = new ArrayList<>();
            for (Employee employee : candidates) {
                BulkAssignError error = validateCandidate(
                        employee, shift, request, upperBound);
                if (error != null) {
                    errors.add(error);
                }
            }
            if (!errors.isEmpty()) {
                return new BulkAssignResponse(candidates.size(), 0, errors);
            }
            ShiftAssignmentRequest single = new ShiftAssignmentRequest(
                    request.shiftId(),
                    request.effectiveFrom(),
                    request.effectiveTo(),
                    request.changeReason());
            int applied = 0;
            for (Employee employee : candidates) {
                assignmentService.assign(employee.getEmployeeId(), single, principal);
                applied++;
            }
            return new BulkAssignResponse(candidates.size(), applied, List.of());
        });
    }

    private List<Employee> resolveCandidates(BulkAssignRequest request, UUID tenantId) {
        Map<UUID, Employee> byId = new LinkedHashMap<>();
        if (request.employeeIds() != null && !request.employeeIds().isEmpty()) {
            Set<UUID> seen = new LinkedHashSet<>(request.employeeIds());
            for (UUID employeeId : seen) {
                if (employeeId == null) {
                    continue;
                }
                byId.put(employeeId, employeeRepository.findActiveById(employeeId).orElse(null));
            }
            return new ArrayList<>(byId.values());
        }
        Set<UUID> teamMembers = request.teamId() == null
                ? null : teamLeadLookup.memberIds(tenantId, request.teamId());
        for (Employee employee : employeeRepository.findAttendanceWorkforce(OPEN_ENDED)) {
            if (!employee.isActive()) {
                continue;
            }
            if (request.departmentId() != null
                    && !request.departmentId().equals(employee.getDepartmentId())) {
                continue;
            }
            if (request.workLocationId() != null
                    && !request.workLocationId().equals(employee.getWorkLocationId())) {
                continue;
            }
            if (teamMembers != null && !teamMembers.contains(employee.getEmployeeId())) {
                continue;
            }
            byId.put(employee.getEmployeeId(), employee);
        }
        return new ArrayList<>(byId.values());
    }

    private BulkAssignError validateCandidate(
            Employee employee,
            Shift shift,
            BulkAssignRequest request,
            LocalDate upperBound) {
        if (employee == null) {
            return new BulkAssignError(null, null, "EMPLOYEE_NOT_FOUND",
                    "Employee was not found");
        }
        UUID employeeId = employee.getEmployeeId();
        if (shift.getApplicableWorkLocationId() != null
                && !shift.getApplicableWorkLocationId().equals(employee.getWorkLocationId())) {
            return new BulkAssignError(employeeId, employee.getEmployeeCode(),
                    "SHIFT_WORK_LOCATION_MISMATCH",
                    "This shift is restricted to another work location");
        }
        if (shift.getApplicableDepartmentId() != null
                && !shift.getApplicableDepartmentId().equals(employee.getDepartmentId())) {
            return new BulkAssignError(employeeId, employee.getEmployeeCode(),
                    "VALIDATION_ERROR",
                    "This shift is restricted to another department");
        }
        if (rotationAssignmentRepository.existsOverlapping(
                employeeId, request.effectiveFrom(), upperBound)) {
            return new BulkAssignError(employeeId, employee.getEmployeeCode(),
                    "SHIFT_OVERLAP",
                    "An overlapping shift assignment already exists");
        }
        if (assignmentRepository.existsOverlapping(
                employeeId, request.effectiveFrom(), upperBound)) {
            boolean closeable = false;
            if (autoClosePreviousOnReassign) {
                List<ShiftAssignment> open = assignmentRepository.findOpenAssignments(employeeId);
                closeable = !open.isEmpty()
                        && request.effectiveFrom().isAfter(open.get(0).getEffectiveFrom());
            }
            if (!closeable) {
                return new BulkAssignError(employeeId, employee.getEmployeeCode(),
                        "SHIFT_OVERLAP",
                        "An overlapping shift assignment already exists");
            }
        }
        return null;
    }

    public RosterResponse roster(
            LocalDate from,
            LocalDate to,
            UUID employeeId,
            UUID departmentId,
            UUID workLocationId,
            UUID teamId,
            AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        LocalDate rangeFrom = from == null ? LocalDate.now() : from;
        LocalDate rangeTo = to == null ? rangeFrom.plusDays(6) : to;
        if (rangeTo.isBefore(rangeFrom)) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
                    "The to date must be on or after the from date");
        }
        long inclusiveDays = ChronoUnit.DAYS.between(rangeFrom, rangeTo) + 1;
        if (inclusiveDays > MAX_ROSTER_DAYS) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "ROSTER_RANGE_TOO_LONG",
                    "Roster range cannot exceed " + MAX_ROSTER_DAYS + " days");
        }
        return transactionCallback.executeInTenant(tenantId, () -> {
            Set<UUID> scope = rosterScope(principal, tenantId);
            Set<UUID> teamMembers = teamId == null
                    ? null : teamLeadLookup.memberIds(tenantId, teamId);
            List<Employee> employees = new ArrayList<>();
            for (Employee employee : employeeRepository.findAttendanceWorkforce(OPEN_ENDED)) {
                if (!employee.isActive()) {
                    continue;
                }
                UUID id = employee.getEmployeeId();
                if (scope != null && !scope.contains(id)) {
                    continue;
                }
                if (employeeId != null && !employeeId.equals(id)) {
                    continue;
                }
                if (departmentId != null
                        && !departmentId.equals(employee.getDepartmentId())) {
                    continue;
                }
                if (workLocationId != null
                        && !workLocationId.equals(employee.getWorkLocationId())) {
                    continue;
                }
                if (teamMembers != null && !teamMembers.contains(id)) {
                    continue;
                }
                employees.add(employee);
            }
            Map<UUID, String> departments = new HashMap<>();
            Map<UUID, String> locations = new HashMap<>();
            Set<UUID> employeeIds = new LinkedHashSet<>();
            for (Employee employee : employees) {
                employeeIds.add(employee.getEmployeeId());
            }
            Map<UUID, Map<LocalDate, LeaveRequest>> leaves = new HashMap<>();
            Map<UUID, LeaveType> leaveTypes = new HashMap<>();
            if (!employeeIds.isEmpty()) {
                List<LeaveRequest> approved = leaveRequestRepository
                        .findApprovedForEmployeesBetween(employeeIds, rangeFrom, rangeTo);
                for (LeaveRequest leave : approved) {
                    leaves.computeIfAbsent(leave.getEmployeeId(), ignored -> new HashMap<>())
                            .putIfAbsent(leave.getStartDate().isBefore(rangeFrom)
                                    ? rangeFrom : leave.getStartDate(), leave);
                }
                Set<UUID> typeIds = new HashSet<>();
                for (LeaveRequest leave : approved) {
                    typeIds.add(leave.getLeaveTypeId());
                }
                for (LeaveType type : leaveTypeRepository.findAllById(typeIds)) {
                    leaveTypes.put(type.getLeaveTypeId(), type);
                }
            }
            List<RosterEntry> entries = new ArrayList<>();
            for (Employee employee : employees) {
                UUID empId = employee.getEmployeeId();
                UUID locationId = employee.getWorkLocationId();
                LocalDate date = rangeFrom;
                while (!date.isAfter(rangeTo)) {
                    Shift shift = shiftLookup.shiftOn(empId, date).orElse(null);
                    String source = "NONE";
                    if (shift != null) {
                        if (shiftLookup.swapFor(empId, date).isPresent()) {
                            source = "SWAP";
                        } else if (rotationService.shiftOn(empId, date).isPresent()) {
                            source = "ROTATION";
                        } else if (assignmentRepository.findCurrent(empId, date).isPresent()) {
                            source = "ASSIGNMENT";
                        }
                    }
                    LeaveRequest leave = leaveOverlay(leaves.get(empId), date);
                    LeaveType leaveType = leave == null
                            ? null : leaveTypes.get(leave.getLeaveTypeId());
                    String holidayName = holidayResolver
                            .resolvedHoliday(date, locationId)
                            .map(AttendanceHoliday::getHolidayName)
                            .orElse(null);
                    entries.add(new RosterEntry(
                            empId,
                            employee.getEmployeeCode(),
                            employeeName(employee),
                            employee.getDepartmentId(),
                            departmentName(departments, employee.getDepartmentId()),
                            locationId,
                            locationName(locations, locationId),
                            date,
                            shift == null ? null : shift.getShiftId(),
                            shift == null ? null : shift.getShiftCode(),
                            shift == null ? null : shift.getShiftName(),
                            shift == null ? null : shift.getStartTime(),
                            shift == null ? null : shift.getEndTime(),
                            shift != null && shift.isOvernight(),
                            source,
                            leaveType == null ? null : leaveType.getLeaveTypeCode(),
                            leaveType == null ? null : leaveType.getLeaveTypeName(),
                            holidayName));
                    date = date.plusDays(1);
                }
            }
            return new RosterResponse(rangeFrom, rangeTo, (int) inclusiveDays, entries);
        });
    }

    private LeaveRequest leaveOverlay(
            Map<LocalDate, LeaveRequest> requests, LocalDate date) {
        if (requests == null) {
            return null;
        }
        LeaveRequest covering = null;
        for (Map.Entry<LocalDate, LeaveRequest> entry : requests.entrySet()) {
            LeaveRequest leave = entry.getValue();
            if (!date.isBefore(leave.getStartDate()) && !date.isAfter(leave.getEndDate())) {
                covering = leave;
                break;
            }
        }
        return covering;
    }

    private Set<UUID> rosterScope(AuthenticatedUser principal, UUID tenantId) {
        if (hasAuthority(principal, "SHIFT_ASSIGNMENT_READ")) {
            return null;
        }
        if (!hasAuthority(principal, "SHIFT_ROSTER_TEAM_READ")) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "FORBIDDEN",
                    "You do not have permission to view the shift roster");
        }
        Employee self = employeeRepository.findActiveByTenantUserId(principal.userId())
                .or(() -> employeeRepository.findActiveByOfficialEmail(principal.email()))
                .orElseThrow(() -> new BusinessException(HttpStatus.FORBIDDEN, "FORBIDDEN",
                        "No employee profile is linked to this account"));
        Set<UUID> ids = new HashSet<>(
                employeeRepository.findReportIdsRecursive(self.getEmployeeId()));
        ids.addAll(teamLeadLookup.ledMemberIds(tenantId, self.getEmployeeId()));
        return ids;
    }

    private boolean hasAuthority(AuthenticatedUser principal, String authority) {
        return principal != null && principal.permissions() != null
                && principal.permissions().contains(authority);
    }

    private String departmentName(Map<UUID, String> cache, UUID id) {
        if (id == null) {
            return null;
        }
        return cache.computeIfAbsent(id, key -> departmentRepository.findActiveById(key)
                .map(Department::getDepartmentName).orElse(null));
    }

    private String locationName(Map<UUID, String> cache, UUID id) {
        if (id == null) {
            return null;
        }
        return cache.computeIfAbsent(id, key -> workLocationRepository.findActiveById(key)
                .map(WorkLocation::getWorkLocationName).orElse(null));
    }

    private String employeeName(Employee employee) {
        if (employee == null) {
            return "";
        }
        String first = employee.getFirstName() == null ? "" : employee.getFirstName();
        String last = employee.getLastName() == null ? "" : employee.getLastName();
        return (first + " " + last).trim();
    }
}
