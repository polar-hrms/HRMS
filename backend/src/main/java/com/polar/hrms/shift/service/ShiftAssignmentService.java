package com.polar.hrms.shift.service;

import com.polar.hrms.audit.service.AuditService;
import com.polar.hrms.common.audit.AuditActor;
import com.polar.hrms.emp.entity.Employee;
import com.polar.hrms.emp.repository.EmployeeRepository;
import com.polar.hrms.notif.service.WorkflowNotifier;
import com.polar.hrms.org.repository.OrganizationProfileRepository;
import com.polar.hrms.security.AuthenticatedUser;
import com.polar.hrms.shift.dto.CurrentShiftResponse;
import com.polar.hrms.shift.dto.EndShiftAssignmentRequest;
import com.polar.hrms.shift.dto.MyShiftResponse;
import com.polar.hrms.shift.dto.ShiftAssignmentRequest;
import com.polar.hrms.shift.dto.ShiftAssignmentResponse;
import com.polar.hrms.shift.entity.Shift;
import com.polar.hrms.shift.entity.ShiftAssignment;
import com.polar.hrms.shift.entity.ShiftSwapRequest;
import com.polar.hrms.shift.mapper.ShiftMapper;
import com.polar.hrms.shift.mapper.ShiftViewAssembler;
import com.polar.hrms.shift.repository.ShiftAssignmentRepository;
import com.polar.hrms.shift.repository.ShiftRepository;
import com.polar.hrms.shift.repository.ShiftRotationAssignmentRepository;
import com.polar.hrms.shift.validation.ShiftValidation;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class ShiftAssignmentService {

    /**
     * Sentinel used only in the inclusive-overlap probe so an open-ended
     * assignment never compares against a null upper bound.
     */
    private static final LocalDate OPEN_ENDED_UPPER_BOUND = LocalDate.of(9999, 12, 31);

    private final ShiftAssignmentRepository assignmentRepository;
    private final ShiftRotationAssignmentRepository rotationAssignmentRepository;
    private final EmployeeShiftLookup shiftLookup;
    private final ShiftRepository shiftRepository;
    private final EmployeeRepository employeeRepository;
    private final OrganizationProfileRepository organizationProfileRepository;
    private final ShiftViewAssembler assembler;
    private final ShiftAccessGuard accessGuard;
    private final TenantAwareTransactionCallback transactionCallback;
    private final AuditActor auditActor;
    private final AuditService auditService;
    private final WorkflowNotifier workflowNotifier;
    private final boolean autoClosePreviousOnReassign;

    public ShiftAssignmentService(
            ShiftAssignmentRepository assignmentRepository,
            ShiftRotationAssignmentRepository rotationAssignmentRepository,
            EmployeeShiftLookup shiftLookup,
            ShiftRepository shiftRepository,
            EmployeeRepository employeeRepository,
            OrganizationProfileRepository organizationProfileRepository,
            ShiftViewAssembler assembler,
            ShiftAccessGuard accessGuard,
            TenantAwareTransactionCallback transactionCallback,
            AuditActor auditActor,
            AuditService auditService,
            WorkflowNotifier workflowNotifier,
            @Value("${app.shift.auto-close-previous-on-reassign:true}")
            boolean autoClosePreviousOnReassign) {
        this.assignmentRepository = assignmentRepository;
        this.rotationAssignmentRepository = rotationAssignmentRepository;
        this.shiftLookup = shiftLookup;
        this.shiftRepository = shiftRepository;
        this.employeeRepository = employeeRepository;
        this.organizationProfileRepository = organizationProfileRepository;
        this.assembler = assembler;
        this.accessGuard = accessGuard;
        this.transactionCallback = transactionCallback;
        this.auditActor = auditActor;
        this.auditService = auditService;
        this.workflowNotifier = workflowNotifier;
        this.autoClosePreviousOnReassign = autoClosePreviousOnReassign;
    }

    public List<ShiftAssignmentResponse> list(UUID employeeId, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        return transactionCallback.executeInTenant(tenantId, () -> {
            accessGuard.requireAssignmentRead(employeeId, principal);
            loadActiveEmployee(employeeId);
            return assembler.toAssignmentResponses(
                    assignmentRepository.findHistory(employeeId));
        });
    }

    /**
     * Returns the assignment effective on the requested date. A null body with
     * HTTP 204 means the employee has no assignment on that date.
     */
    public CurrentShiftResponse current(
            UUID employeeId, LocalDate asOfDate, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        return transactionCallback.executeInTenant(tenantId, () -> {
            accessGuard.requireAssignmentRead(employeeId, principal);
            Employee employee = loadActiveEmployee(employeeId);
            LocalDate asOf = asOfDate == null ? tenantToday(tenantId) : asOfDate;
            return resolveCurrent(employee, asOf);
        });
    }

    public MyShiftResponse myShift(AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        return transactionCallback.executeInTenant(tenantId, () -> {
            Employee self = accessGuard.requireSelf(principal);
            LocalDate today = tenantToday(tenantId);
            CurrentShiftResponse current = resolveCurrent(self, today);
            List<ShiftAssignmentResponse> history = assembler.toAssignmentResponses(
                    assignmentRepository.findHistory(self.getEmployeeId()));
            return new MyShiftResponse(
                    self.getEmployeeId(),
                    self.getEmployeeCode(),
                    ShiftMapper.employeeName(self),
                    current,
                    history);
        });
    }

    public List<ShiftAssignmentResponse> listForShift(
            UUID shiftId, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        return transactionCallback.executeInTenant(tenantId, () -> {
            shiftRepository.findActiveById(shiftId)
                    .orElseThrow(() -> ShiftValidation.notFound("Shift"));
            return assembler.toAssignmentResponses(
                    assignmentRepository.findForShift(shiftId));
        });
    }

    public ShiftAssignmentResponse assign(
            UUID employeeId, ShiftAssignmentRequest request, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        ShiftValidation.validateEffectiveDates(request.effectiveFrom(), request.effectiveTo());
        LocalDate upperBound = request.effectiveTo() == null
                ? OPEN_ENDED_UPPER_BOUND
                : request.effectiveTo();

        return transactionCallback.executeInTenant(tenantId, () -> {
            Employee employee = loadActiveEmployee(employeeId);
            Shift shift = shiftRepository.findActiveById(request.shiftId())
                    .orElseThrow(() -> ShiftValidation.notFound("Shift"));
            if (!shift.isActive()) {
                throw ShiftValidation.validationError(
                        "Inactive shifts cannot be assigned to employees");
            }
            validateWorkLocation(employee, shift);
            validateDepartment(employee, shift);
            // WF-SHIFT-004: a plain assignment cannot shadow an active rotation.
            if (rotationAssignmentRepository.existsOverlapping(
                    employeeId, request.effectiveFrom(), upperBound)) {
                throw ShiftValidation.overlap();
            }
            if (assignmentRepository.existsOverlapping(
                    employeeId, request.effectiveFrom(), upperBound)) {
                closePreviousOpenAssignment(employee, request, actorId);
                if (assignmentRepository.existsOverlapping(
                        employeeId, request.effectiveFrom(), upperBound)) {
                    throw ShiftValidation.overlap();
                }
            }

            ShiftAssignment assignment = new ShiftAssignment(
                    tenantId,
                    employeeId,
                    request.shiftId(),
                    request.effectiveFrom(),
                    request.effectiveTo(),
                    actorId,
                    ShiftValidation.normalizeOptional(request.changeReason()));
            try {
                assignmentRepository.saveAndFlush(assignment);
            } catch (DataIntegrityViolationException exception) {
                if (ShiftValidation.isExclusionViolation(exception)) {
                    throw ShiftValidation.overlap();
                }
                throw exception;
            }
            auditService.record("SHIFT_ASSIGNED", "SHIFT_ASSIGNMENT",
                    assignment.getShiftAssignmentId(),
                    Map.of(
                            "employeeId", employee.getEmployeeId(),
                            "shiftId", assignment.getShiftId(),
                            "effectiveFrom", assignment.getEffectiveFrom()));
            workflowNotifier.notifyEmployee(
                    tenantId,
                    employee.getEmployeeId(),
                    "SHIFT_ASSIGNED",
                    "SHIFT_ASSIGNMENT",
                    assignment.getShiftAssignmentId(),
                    "/my-shift",
                    Map.of(
                            "employeeName", employeeName(employee),
                            "date", assignment.getEffectiveFrom().toString(),
                            "shiftName", shift.getShiftName()));
            return assembler.toAssignmentResponse(assignment);
        });
    }

    public ShiftAssignmentResponse end(
            UUID employeeId,
            UUID assignmentId,
            EndShiftAssignmentRequest request,
            AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();

        return transactionCallback.executeInTenant(tenantId, () -> {
            ShiftAssignment assignment = assignmentRepository
                    .findActiveByIdAndEmployee(assignmentId, employeeId)
                    .orElseThrow(() -> ShiftValidation.notFound("Shift assignment"));
            ShiftValidation.validateEffectiveDates(
                    assignment.getEffectiveFrom(), request.effectiveTo());
            assignment.endOn(request.effectiveTo(), actorId);
            assignmentRepository.saveAndFlush(assignment);
            auditService.record("SHIFT_ASSIGNMENT_ENDED", "SHIFT_ASSIGNMENT",
                    assignment.getShiftAssignmentId(),
                    Map.of(
                            "employeeId", employeeId,
                            "effectiveTo", assignment.getEffectiveTo()));
            Employee employee = employeeRepository.findActiveById(employeeId).orElse(null);
            workflowNotifier.notifyEmployee(
                    tenantId,
                    employeeId,
                    "SHIFT_ASSIGNMENT_ENDED",
                    "SHIFT_ASSIGNMENT",
                    assignment.getShiftAssignmentId(),
                    "/my-shift",
                    Map.of(
                            "employeeName", employeeName(employee),
                            "date", assignment.getEffectiveTo().toString()));
            return assembler.toAssignmentResponse(assignment);
        });
    }

    /**
     * GAP-M7-03: ends active and future plain shift assignments when an employee
     * becomes INACTIVE or TERMINATED. Must be called inside the caller's tenant
     * transaction. Idempotent: assignments already ended on or before the date
     * are untouched. Future assignments that never became effective are
     * soft-deleted so no shift resolves after the status date; past history is
     * preserved.
     */
    public int endAllForEmployee(
            UUID employeeId, LocalDate effectiveDate, String reason, UUID actorId) {
        Employee employee = employeeRepository.findById(employeeId).orElse(null);
        LocalDate endDate = effectiveDate.minusDays(1);
        int ended = 0;
        for (ShiftAssignment assignment : assignmentRepository.findHistory(employeeId)) {
            if (assignment.getEffectiveFrom().isAfter(endDate)) {
                assignment.softDelete(actorId);
                assignmentRepository.saveAndFlush(assignment);
                Map<String, Object> metadata = new java.util.LinkedHashMap<>();
                metadata.put("employeeId", employeeId);
                metadata.put("reason", reason);
                metadata.put("effectiveFrom", assignment.getEffectiveFrom());
                metadata.put("autoEnded", true);
                auditService.record("SHIFT_ASSIGNMENT_ENDED", "SHIFT_ASSIGNMENT",
                        assignment.getShiftAssignmentId(), metadata);
                ended++;
                continue;
            }
            if (assignment.getEffectiveTo() != null
                    && !assignment.getEffectiveTo().isAfter(endDate)) {
                continue;
            }
            assignment.autoEndOn(endDate, reason, actorId);
            assignmentRepository.saveAndFlush(assignment);
            Map<String, Object> metadata = new java.util.LinkedHashMap<>();
            metadata.put("employeeId", employeeId);
            metadata.put("reason", reason);
            metadata.put("effectiveTo", endDate);
            metadata.put("autoEnded", true);
            auditService.record("SHIFT_ASSIGNMENT_ENDED", "SHIFT_ASSIGNMENT",
                    assignment.getShiftAssignmentId(), metadata);
            workflowNotifier.notifyEmployee(
                    tenantIdOf(assignment),
                    employeeId,
                    "SHIFT_ASSIGNMENT_ENDED",
                    "SHIFT_ASSIGNMENT",
                    assignment.getShiftAssignmentId(),
                    "/my-shift",
                    Map.of(
                            "employeeName", employeeName(employee),
                            "date", endDate.toString()));
            ended++;
        }
        return ended;
    }

    private UUID tenantIdOf(ShiftAssignment assignment) {
        return assignment.getTenantId();
    }

    /**
     * D-31: when a shift names an applicable work location, the employee must
     * belong to that same location. A null employee location does not match a
     * location-scoped shift; a shift without a location applies everywhere.
     */
    private void validateDepartment(Employee employee, Shift shift) {
        UUID requiredDepartmentId = shift.getApplicableDepartmentId();
        if (requiredDepartmentId != null
                && !requiredDepartmentId.equals(employee.getDepartmentId())) {
            throw ShiftValidation.validationError(
                    "This shift is restricted to another department");
        }
    }

    private void validateWorkLocation(Employee employee, Shift shift) {
        UUID requiredLocationId = shift.getApplicableWorkLocationId();
        if (requiredLocationId != null
                && !requiredLocationId.equals(employee.getWorkLocationId())) {
            throw ShiftValidation.workLocationMismatch();
        }
    }

    /**
     * D-32: replacing an open assignment with one that starts later closes the
     * previous range on the day before the new start. Reusing the same start
     * date is ambiguous (it would create an empty previous range), so it stays
     * a 409 overlap. The database exclusion constraint remains authoritative.
     */
    private void closePreviousOpenAssignment(
            Employee employee, ShiftAssignmentRequest request, UUID actorId) {
        UUID employeeId = employee.getEmployeeId();
        if (!autoClosePreviousOnReassign) {
            throw ShiftValidation.overlap();
        }
        List<ShiftAssignment> openAssignments =
                assignmentRepository.findOpenAssignments(employeeId);
        if (openAssignments.isEmpty()) {
            throw ShiftValidation.overlap();
        }
        ShiftAssignment previous = openAssignments.get(0);
        if (!request.effectiveFrom().isAfter(previous.getEffectiveFrom())) {
            throw ShiftValidation.overlap();
        }
        previous.endOn(request.effectiveFrom().minusDays(1), actorId);
        assignmentRepository.saveAndFlush(previous);
        workflowNotifier.notifyEmployee(
                previous.getTenantId(),
                employeeId,
                "SHIFT_ASSIGNMENT_ENDED",
                "SHIFT_ASSIGNMENT",
                previous.getShiftAssignmentId(),
                "/my-shift",
                Map.of(
                        "employeeName", employeeName(employee),
                        "date", previous.getEffectiveTo().toString()));
    }

    /**
     * WF-SHIFT-003: every current-shift view uses the D-33 resolution order
     * (approved swap -> rotation -> plain assignment) so "My Shift" shows the
     * shift the employee is actually expected to work.
     */
    private CurrentShiftResponse resolveCurrent(Employee employee, LocalDate asOf) {
        UUID employeeId = employee.getEmployeeId();
        java.util.Optional<ShiftSwapRequest> swap = shiftLookup.swapFor(employeeId, asOf);
        if (swap.isPresent()) {
            UUID counterpartId = shiftLookup.counterpartOf(swap.get(), employeeId);
            Employee counterpart = employeeRepository.findActiveById(counterpartId).orElse(null);
            java.util.Optional<Shift> counterpartShift = shiftLookup.shiftOn(counterpartId, asOf);
            if (counterpartShift.isPresent()) {
                ShiftAssignment counterpartAssignment =
                        assignmentRepository.findCurrent(counterpartId, asOf).orElse(null);
                return assembler.toSwappedCurrentResponse(
                        employee, counterpartAssignment, counterpartShift.get(), asOf, counterpart);
            }
        }
        java.util.Optional<ShiftAssignment> own =
                assignmentRepository.findCurrent(employeeId, asOf);
        if (own.isPresent()) {
            return assembler.toCurrentResponse(own.get(), asOf);
        }
        return shiftLookup.shiftOn(employeeId, asOf)
                .map(shift -> assembler.toRotationCurrentResponse(employee, shift, asOf))
                .orElse(null);
    }

    private Employee loadActiveEmployee(UUID employeeId) {
        return employeeRepository.findActiveById(employeeId)
                .orElseThrow(() -> ShiftValidation.notFound("Employee"));
    }

    /**
     * D-29: shift times are wall-clock values in the tenant timezone. The
     * organization profile is the only timezone source; a shift never carries
     * its own zone.
     */
    private String employeeName(Employee employee) {
        if (employee == null) {
            return "";
        }
        String first = employee.getFirstName() == null ? "" : employee.getFirstName();
        String last = employee.getLastName() == null ? "" : employee.getLastName();
        return (first + " " + last).trim();
    }

    private LocalDate tenantToday(UUID tenantId) {
        return organizationProfileRepository.findActiveByTenantId(tenantId)
                .map(profile -> profile.getTimezone())
                .filter(timezone -> timezone != null && !timezone.isBlank())
                .map(timezone -> {
                    try {
                        return LocalDate.now(ZoneId.of(timezone));
                    } catch (DateTimeException exception) {
                        return LocalDate.now();
                    }
                })
                .orElseGet(LocalDate::now);
    }
}
