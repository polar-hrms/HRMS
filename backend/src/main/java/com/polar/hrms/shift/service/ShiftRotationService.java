package com.polar.hrms.shift.service;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;
import com.polar.hrms.audit.service.AuditService;
import com.polar.hrms.common.audit.AuditActor;
import com.polar.hrms.emp.entity.Employee;
import com.polar.hrms.emp.repository.EmployeeRepository;
import com.polar.hrms.notif.service.WorkflowNotifier;
import com.polar.hrms.security.AuthenticatedUser;
import com.polar.hrms.shift.dto.ResolvedShiftResponse;
import com.polar.hrms.shift.dto.RotationAssignmentRequest;
import com.polar.hrms.shift.dto.RotationAssignmentResponse;
import com.polar.hrms.shift.dto.RotationPatternRequest;
import com.polar.hrms.shift.dto.RotationPatternResponse;
import com.polar.hrms.shift.dto.RotationSequenceItem;
import com.polar.hrms.shift.entity.Shift;
import com.polar.hrms.shift.entity.ShiftRotationAssignment;
import com.polar.hrms.shift.entity.ShiftRotationPattern;
import com.polar.hrms.shift.repository.ShiftAssignmentRepository;
import com.polar.hrms.shift.repository.ShiftRepository;
import com.polar.hrms.shift.repository.ShiftRotationAssignmentRepository;
import com.polar.hrms.shift.repository.ShiftRotationPatternRepository;
import com.polar.hrms.shift.validation.ShiftValidation;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
public class ShiftRotationService {

    private static final LocalDate OPEN_ENDED = LocalDate.of(9999, 12, 31);

    private final ShiftRotationPatternRepository patternRepository;
    private final ShiftRotationAssignmentRepository assignmentRepository;
    private final ShiftAssignmentRepository shiftAssignmentRepository;
    private final ShiftRepository shiftRepository;
    private final EmployeeRepository employeeRepository;
    private final TenantAwareTransactionCallback transactionCallback;
    private final AuditActor auditActor;
    private final AuditService auditService;
    private final JsonMapper objectMapper;
    private final WorkflowNotifier workflowNotifier;

    public ShiftRotationService(
            ShiftRotationPatternRepository patternRepository,
            ShiftRotationAssignmentRepository assignmentRepository,
            ShiftAssignmentRepository shiftAssignmentRepository,
            ShiftRepository shiftRepository,
            EmployeeRepository employeeRepository,
            TenantAwareTransactionCallback transactionCallback,
            AuditActor auditActor,
            AuditService auditService,
            JsonMapper objectMapper,
            WorkflowNotifier workflowNotifier) {
        this.patternRepository = patternRepository;
        this.assignmentRepository = assignmentRepository;
        this.shiftAssignmentRepository = shiftAssignmentRepository;
        this.shiftRepository = shiftRepository;
        this.employeeRepository = employeeRepository;
        this.transactionCallback = transactionCallback;
        this.auditActor = auditActor;
        this.auditService = auditService;
        this.objectMapper = objectMapper;
        this.workflowNotifier = workflowNotifier;
    }

    public List<RotationPatternResponse> listPatterns(AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        return transactionCallback.executeInTenant(tenantId, () -> {
            List<ShiftRotationPattern> patterns = patternRepository.findAllVisible();
            Map<UUID, Shift> shifts = shiftMap(patterns);
            return patterns.stream()
                    .map(pattern -> toResponse(pattern, shifts))
                    .toList();
        });
    }

    public RotationPatternResponse createPattern(
            RotationPatternRequest request, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        String code = request.patternCode().trim().toUpperCase();
        return transactionCallback.executeInTenant(tenantId, () -> {
            JsonNode sequence = sequence(request, tenantId);
            if (patternRepository.existsActiveCode(code, null)) {
                throw ShiftValidation.validationError(
                        "A rotation pattern with this code already exists");
            }
            ShiftRotationPattern pattern = new ShiftRotationPattern(
                    tenantId,
                    code,
                    request.patternName().trim(),
                    request.cycleDays(),
                    sequence,
                    trimToNull(request.description()),
                    actorId);
            if (request.active() != null && !request.active()) {
                pattern.changeActive(false, actorId);
            }
            ShiftRotationPattern saved = patternRepository.saveAndFlush(pattern);
            auditService.record("SHIFT_ROTATION_PATTERN_CREATED", "SHIFT_ROTATION_PATTERN",
                    saved.getRotationPatternId(),
                    Map.of("patternCode", saved.getPatternCode()));
            return toResponse(saved, shiftMap(List.of(saved)));
        });
    }

    public RotationPatternResponse updatePattern(
            UUID patternId,
            RotationPatternRequest request,
            AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        String code = request.patternCode().trim().toUpperCase();
        return transactionCallback.executeInTenant(tenantId, () -> {
            JsonNode sequence = sequence(request, tenantId);
            ShiftRotationPattern pattern = patternRepository.findActiveById(patternId)
                    .orElseThrow(() -> ShiftValidation.notFound("Rotation pattern"));
            if (patternRepository.existsActiveCode(code, patternId)) {
                throw ShiftValidation.validationError(
                        "A rotation pattern with this code already exists");
            }
            pattern.update(
                    code,
                    request.patternName().trim(),
                    request.cycleDays(),
                    sequence,
                    trimToNull(request.description()),
                    request.active() == null ? pattern.isActive() : request.active(),
                    actorId);
            ShiftRotationPattern saved = patternRepository.saveAndFlush(pattern);
            auditService.record("SHIFT_ROTATION_PATTERN_UPDATED", "SHIFT_ROTATION_PATTERN",
                    saved.getRotationPatternId(),
                    Map.of("patternCode", saved.getPatternCode()));
            return toResponse(saved, shiftMap(List.of(saved)));
        });
    }

    public void deletePattern(UUID patternId, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        transactionCallback.executeInTenant(tenantId, () -> {
            ShiftRotationPattern pattern = patternRepository.findActiveById(patternId)
                    .orElseThrow(() -> ShiftValidation.notFound("Rotation pattern"));
            if (assignmentRepository.existsForPattern(patternId)) {
                throw ShiftValidation.validationError(
                        "This rotation pattern is assigned to employees and cannot be deleted");
            }
            pattern.softDelete(actorId);
            patternRepository.saveAndFlush(pattern);
            auditService.record("SHIFT_ROTATION_PATTERN_DELETED", "SHIFT_ROTATION_PATTERN",
                    pattern.getRotationPatternId(), Map.of());
            return null;
        });
    }

    public RotationAssignmentResponse assign(
            RotationAssignmentRequest request, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        if (request.effectiveTo() != null
                && request.effectiveTo().isBefore(request.effectiveFrom())) {
            throw ShiftValidation.validationError(
                    "Effective-to cannot be before effective-from");
        }
        return transactionCallback.executeInTenant(tenantId, () -> {
            Employee employee = employeeRepository.findActiveById(request.employeeId())
                    .orElseThrow(() -> ShiftValidation.notFound("Employee"));
            ShiftRotationPattern pattern = patternRepository
                    .findActiveById(request.rotationPatternId())
                    .orElseThrow(() -> ShiftValidation.notFound("Rotation pattern"));
            if (!pattern.isActive()) {
                throw ShiftValidation.validationError(
                        "Inactive rotation patterns cannot be assigned");
            }
            int offset = request.patternOffset() == null ? 0 : request.patternOffset();
            if (offset >= pattern.getCycleDays()) {
                throw ShiftValidation.validationError(
                        "Pattern offset must be smaller than the cycle length");
            }
            LocalDate upperBound = request.effectiveTo() == null
                    ? OPEN_ENDED : request.effectiveTo();
            if (assignmentRepository.existsOverlapping(
                    employee.getEmployeeId(), request.effectiveFrom(), upperBound)) {
                throw ShiftValidation.validationError(
                        "The employee already has an overlapping rotation assignment");
            }
            // WF-SHIFT-004: a rotation and a plain assignment cannot shadow each
            // other on the same dates; one authoritative shift plan per date.
            if (shiftAssignmentRepository.existsOverlapping(
                    employee.getEmployeeId(), request.effectiveFrom(), upperBound)) {
                throw ShiftValidation.overlap();
            }
            ShiftRotationAssignment assignment = new ShiftRotationAssignment(
                    tenantId,
                    employee.getEmployeeId(),
                    pattern.getRotationPatternId(),
                    offset,
                    request.effectiveFrom(),
                    request.effectiveTo(),
                    actorId,
                    trimToNull(request.changeReason()));
            ShiftRotationAssignment saved = assignmentRepository.saveAndFlush(assignment);
            auditService.record("SHIFT_ROTATION_ASSIGNED", "SHIFT_ROTATION_ASSIGNMENT",
                    saved.getRotationAssignmentId(),
                    Map.of(
                            "employeeId", employee.getEmployeeId(),
                            "rotationPatternId", pattern.getRotationPatternId()));
            workflowNotifier.notifyEmployee(
                    tenantId,
                    employee.getEmployeeId(),
                    "SHIFT_ROTATION_ASSIGNED",
                    "SHIFT_ROTATION_ASSIGNMENT",
                    saved.getRotationAssignmentId(),
                    "/my-shift",
                    Map.of(
                            "employeeName", safe(employeeName(employee)),
                            "patternName", safe(pattern.getPatternName()),
                            "date", saved.getEffectiveFrom().toString()));
            return toResponse(saved, employee, pattern);
        });
    }

    public RotationAssignmentResponse end(
            UUID assignmentId, LocalDate effectiveTo, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        return transactionCallback.executeInTenant(tenantId, () -> {
            ShiftRotationAssignment assignment = assignmentRepository.findById(assignmentId)
                    .filter(row -> !row.isDeleted())
                    .orElseThrow(() -> ShiftValidation.notFound("Rotation assignment"));
            if (effectiveTo == null || effectiveTo.isBefore(assignment.getEffectiveFrom())) {
                throw ShiftValidation.validationError(
                        "Effective-to must be on or after effective-from");
            }
            assignment.endOn(effectiveTo, actorId);
            ShiftRotationAssignment saved = assignmentRepository.saveAndFlush(assignment);
            // WF-SHIFT-005: ending a rotation is an audit-worthy transition.
            auditService.record("SHIFT_ROTATION_ENDED", "SHIFT_ROTATION_ASSIGNMENT",
                    saved.getRotationAssignmentId(),
                    Map.of(
                            "employeeId", saved.getEmployeeId(),
                            "effectiveTo", effectiveTo));
            Employee employee = employeeRepository.findActiveById(saved.getEmployeeId())
                    .orElse(null);
            ShiftRotationPattern pattern = patternRepository
                    .findActiveById(saved.getRotationPatternId()).orElse(null);
            workflowNotifier.notifyEmployee(
                    tenantId,
                    saved.getEmployeeId(),
                    "SHIFT_ROTATION_ENDED",
                    "SHIFT_ROTATION_ASSIGNMENT",
                    saved.getRotationAssignmentId(),
                    "/my-shift",
                    Map.of(
                            "employeeName", safe(employeeName(employee)),
                            "patternName", safe(pattern == null ? null : pattern.getPatternName()),
                            "date", saved.getEffectiveTo().toString()));
            return toResponse(saved, employee, pattern);
        });
    }

    /**
     * GAP-M7-03: ends active and future rotation assignments when an employee
     * becomes INACTIVE or TERMINATED. Must be called inside the caller's tenant
     * transaction. Idempotent. Future assignments that never became effective
     * are soft-deleted; past history is preserved.
     */
    public int endAllForEmployee(
            UUID employeeId, LocalDate effectiveDate, String reason, UUID actorId) {
        Employee employee = employeeRepository.findById(employeeId).orElse(null);
        LocalDate endDate = effectiveDate.minusDays(1);
        Map<UUID, ShiftRotationPattern> patterns = new HashMap<>();
        int ended = 0;
        for (ShiftRotationAssignment assignment : assignmentRepository.findHistory(employeeId)) {
            if (assignment.getEffectiveFrom().isAfter(endDate)) {
                assignment.softDelete(actorId);
                assignmentRepository.saveAndFlush(assignment);
                Map<String, Object> metadata = new java.util.LinkedHashMap<>();
                metadata.put("employeeId", employeeId);
                metadata.put("reason", reason);
                metadata.put("effectiveFrom", assignment.getEffectiveFrom());
                metadata.put("autoEnded", true);
                auditService.record("SHIFT_ROTATION_ENDED", "SHIFT_ROTATION_ASSIGNMENT",
                        assignment.getRotationAssignmentId(), metadata);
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
            auditService.record("SHIFT_ROTATION_ENDED", "SHIFT_ROTATION_ASSIGNMENT",
                    assignment.getRotationAssignmentId(), metadata);
            ShiftRotationPattern pattern = patterns.computeIfAbsent(
                    assignment.getRotationPatternId(),
                    key -> patternRepository.findActiveById(key).orElse(null));
            workflowNotifier.notifyEmployee(
                    assignment.getTenantId(),
                    employeeId,
                    "SHIFT_ROTATION_ENDED",
                    "SHIFT_ROTATION_ASSIGNMENT",
                    assignment.getRotationAssignmentId(),
                    "/my-shift",
                    Map.of(
                            "employeeName", safe(employeeName(employee)),
                            "patternName", safe(pattern == null ? null : pattern.getPatternName()),
                            "date", endDate.toString()));
            ended++;
        }
        return ended;
    }

    public List<RotationAssignmentResponse> listAssignments(
            UUID employeeId, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        return transactionCallback.executeInTenant(tenantId, () -> {
            List<ShiftRotationAssignment> assignments = assignmentRepository
                    .findHistory(employeeId);
            Map<UUID, Employee> employees = new HashMap<>();
            employeeRepository.findActiveById(employeeId)
                    .ifPresent(employee -> employees.put(employeeId, employee));
            Map<UUID, ShiftRotationPattern> patterns = new HashMap<>();
            for (ShiftRotationAssignment assignment : assignments) {
                patterns.computeIfAbsent(
                        assignment.getRotationPatternId(),
                        key -> patternRepository.findActiveById(key).orElse(null));
            }
            return assignments.stream()
                    .map(assignment -> toResponse(
                            assignment,
                            employees.get(assignment.getEmployeeId()),
                            patterns.get(assignment.getRotationPatternId())))
                    .toList();
        });
    }

    /**
     * Resolves the rotation shift for one employee and date. Returns null when
     * the employee has no rotation assignment covering the date.
     */
    public ResolvedShiftResponse resolve(
            UUID employeeId, LocalDate date, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        return transactionCallback.executeInTenant(tenantId, () -> {
            LocalDate asOf = date == null ? LocalDate.now() : date;
            return assignmentRepository.findCurrent(employeeId, asOf)
                    .flatMap(assignment -> patternRepository
                            .findActiveById(assignment.getRotationPatternId())
                            .flatMap(pattern -> RotationShiftResolver
                                    .shiftIdFor(pattern, assignment, asOf)
                                    .flatMap(shiftId -> shiftRepository.findActiveById(shiftId)
                                            .map(shift -> toResolved(
                                                    employeeId, asOf, shift, pattern, assignment)))))
                    .orElse(null);
        });
    }

    /**
     * Rotation-aware shift lookup used by EmployeeShiftLookup. Must be called
     * inside a tenant transaction.
     */
    public java.util.Optional<Shift> shiftOn(UUID employeeId, LocalDate date) {
        return assignmentRepository.findCurrent(employeeId, date)
                .flatMap(assignment -> patternRepository
                        .findActiveById(assignment.getRotationPatternId())
                        .flatMap(pattern -> RotationShiftResolver
                                .shiftIdFor(pattern, assignment, date)
                                .flatMap(shiftRepository::findActiveById)));
    }

    private ResolvedShiftResponse toResolved(
            UUID employeeId,
            LocalDate date,
            Shift shift,
            ShiftRotationPattern pattern,
            ShiftRotationAssignment assignment) {
        long elapsed = ChronoUnit.DAYS.between(assignment.getEffectiveFrom(), date);
        int cycleDay = (int) Math.floorMod(
                elapsed + assignment.getPatternOffset(), pattern.getCycleDays()) + 1;
        return new ResolvedShiftResponse(
                employeeId,
                date,
                shift.getShiftId(),
                shift.getShiftCode(),
                shift.getShiftName(),
                shift.getStartTime(),
                shift.getEndTime(),
                shift.isOvernight(),
                "ROTATION",
                pattern.getRotationPatternId(),
                cycleDay);
    }

    private JsonNode sequence(RotationPatternRequest request, UUID tenantId) {
        int total = 0;
        Set<UUID> shiftIds = new HashSet<>();
        for (RotationSequenceItem item : request.shiftSequence()) {
            total += item.daysCount();
            shiftIds.add(item.shiftId());
        }
        if (total != request.cycleDays()) {
            throw ShiftValidation.validationError(
                    "The sequence must add up to exactly " + request.cycleDays() + " days");
        }
        List<Shift> shifts = shiftRepository.findAllById(shiftIds);
        if (shifts.size() != shiftIds.size()) {
            throw ShiftValidation.notFound("Shift");
        }
        for (Shift shift : shifts) {
            if (shift.isDeleted() || !shift.isActive()) {
                throw ShiftValidation.validationError(
                        "Only active shifts can be used in a rotation pattern");
            }
        }
        ArrayNode array = objectMapper.createArrayNode();
        for (RotationSequenceItem item : request.shiftSequence()) {
            ObjectNode node = array.addObject();
            node.put("shiftId", item.shiftId().toString());
            node.put("daysCount", item.daysCount());
        }
        return array;
    }

    private Map<UUID, Shift> shiftMap(List<ShiftRotationPattern> patterns) {
        Set<UUID> ids = new HashSet<>();
        for (ShiftRotationPattern pattern : patterns) {
            if (pattern.getShiftSequence() != null) {
                for (JsonNode item : pattern.getShiftSequence()) {
                    String id = item.path("shiftId").asString(null);
                    if (id != null) {
                        ids.add(UUID.fromString(id));
                    }
                }
            }
        }
        Map<UUID, Shift> shifts = new HashMap<>();
        if (!ids.isEmpty()) {
            for (Shift shift : shiftRepository.findAllById(ids)) {
                shifts.put(shift.getShiftId(), shift);
            }
        }
        return shifts;
    }

    private RotationPatternResponse toResponse(
            ShiftRotationPattern pattern, Map<UUID, Shift> shifts) {
        List<RotationPatternResponse.RotationSequenceItemResponse> sequence =
                new ArrayList<>();
        if (pattern.getShiftSequence() != null) {
            for (JsonNode item : pattern.getShiftSequence()) {
                String id = item.path("shiftId").asString(null);
                UUID shiftId = id == null ? null : UUID.fromString(id);
                Shift shift = shiftId == null ? null : shifts.get(shiftId);
                sequence.add(new RotationPatternResponse.RotationSequenceItemResponse(
                        shiftId,
                        shift == null ? null : shift.getShiftCode(),
                        shift == null ? null : shift.getShiftName(),
                        item.path("daysCount").asInt(0)));
            }
        }
        return new RotationPatternResponse(
                pattern.getRotationPatternId(),
                pattern.getPatternCode(),
                pattern.getPatternName(),
                pattern.getCycleDays(),
                sequence,
                pattern.getDescription(),
                pattern.isActive(),
                pattern.getCreatedAt(),
                pattern.getUpdatedAt());
    }

    private RotationAssignmentResponse toResponse(
            ShiftRotationAssignment assignment,
            Employee employee,
            ShiftRotationPattern pattern) {
        return new RotationAssignmentResponse(
                assignment.getRotationAssignmentId(),
                assignment.getEmployeeId(),
                employee == null ? null : employee.getEmployeeCode(),
                employeeName(employee),
                assignment.getRotationPatternId(),
                pattern == null ? null : pattern.getPatternCode(),
                pattern == null ? null : pattern.getPatternName(),
                assignment.getPatternOffset(),
                assignment.getEffectiveFrom(),
                assignment.getEffectiveTo(),
                assignment.getChangeReason(),
                assignment.getCreatedAt());
    }

    private String employeeName(Employee employee) {
        if (employee == null) {
            return null;
        }
        return (employee.getFirstName() + " " + employee.getLastName()).trim();
    }

    private String safe(String value) {
        return value == null ? "" : value;
    }

    private String trimToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
