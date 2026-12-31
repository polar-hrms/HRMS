package com.polar.hrms.shift.service;

import com.polar.hrms.audit.service.AuditService;
import com.polar.hrms.common.audit.AuditActor;
import com.polar.hrms.common.dto.PageResponse;
import com.polar.hrms.org.entity.Department;
import com.polar.hrms.org.entity.WorkLocation;
import com.polar.hrms.org.repository.DepartmentRepository;
import com.polar.hrms.org.repository.WorkLocationRepository;
import com.polar.hrms.security.AuthenticatedUser;
import com.polar.hrms.shift.dto.ShiftRequest;
import com.polar.hrms.shift.dto.ShiftResponse;
import com.polar.hrms.shift.dto.ShiftStatusUpdateRequest;
import com.polar.hrms.shift.entity.Shift;
import com.polar.hrms.shift.entity.ShiftWorkingDay;
import com.polar.hrms.shift.mapper.ShiftMapper;
import com.polar.hrms.shift.mapper.ShiftViewAssembler;
import com.polar.hrms.shift.repository.ShiftAssignmentRepository;
import com.polar.hrms.shift.repository.ShiftRepository;
import com.polar.hrms.shift.repository.ShiftWorkingDayRepository;
import com.polar.hrms.shift.validation.ShiftValidation;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@Service
public class ShiftService {

    private final ShiftRepository shiftRepository;
    private final ShiftWorkingDayRepository workingDayRepository;
    private final ShiftAssignmentRepository assignmentRepository;
    private final WorkLocationRepository workLocationRepository;
    private final DepartmentRepository departmentRepository;
    private final ShiftViewAssembler assembler;
    private final TenantAwareTransactionCallback transactionCallback;
    private final AuditActor auditActor;
    private final AuditService auditService;

    public ShiftService(
            ShiftRepository shiftRepository,
            ShiftWorkingDayRepository workingDayRepository,
            ShiftAssignmentRepository assignmentRepository,
            WorkLocationRepository workLocationRepository,
            DepartmentRepository departmentRepository,
            ShiftViewAssembler assembler,
            TenantAwareTransactionCallback transactionCallback,
            AuditActor auditActor,
            AuditService auditService) {
        this.shiftRepository = shiftRepository;
        this.workingDayRepository = workingDayRepository;
        this.assignmentRepository = assignmentRepository;
        this.workLocationRepository = workLocationRepository;
        this.departmentRepository = departmentRepository;
        this.assembler = assembler;
        this.transactionCallback = transactionCallback;
        this.auditActor = auditActor;
        this.auditService = auditService;
    }

    public PageResponse<ShiftResponse> list(
            AuthenticatedUser principal,
            String q,
            Boolean active,
            UUID applicableWorkLocationId,
            Pageable pageable) {
        UUID tenantId = auditActor.requireTenantId(principal);
        String pattern = searchPattern(q);
        return transactionCallback.executeInTenant(tenantId, () -> {
            Page<Shift> page = shiftRepository.search(
                    pattern, active, applicableWorkLocationId, pageable);
            return PageResponse.of(page, assembler.toResponses(page.getContent()));
        });
    }

    public ShiftResponse get(UUID shiftId, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        return transactionCallback.executeInTenant(tenantId, () ->
                assembler.toResponse(loadActive(shiftId)));
    }

    public ShiftResponse create(ShiftRequest request, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        String code = ShiftValidation.normalizeCode(request.shiftCode());
        String name = ShiftValidation.normalizeName(request.shiftName());
        List<Integer> workingDays = ShiftValidation.normalizeWorkingDays(request.workingDays());
        ShiftValidation.validateTimeRange(request.startTime(), request.endTime());
        int breakMinutes = request.breakDurationMinutes() == null ? 0 : request.breakDurationMinutes();
        int graceMinutes = request.gracePeriodMinutes() == null ? 0 : request.gracePeriodMinutes();
        boolean active = request.active() == null || request.active();

        return transactionCallback.executeInTenant(tenantId, () -> {
            ShiftValidation.requireAvailableCode(shiftRepository.existsActiveCode(code));
            WorkLocation applicableLocation =
                    resolveApplicableWorkLocation(request.applicableWorkLocationId());
            Department applicableDepartment =
                    resolveApplicableDepartment(request.applicableDepartmentId());
            Shift shift = new Shift(
                    tenantId,
                    code,
                    name,
                    request.startTime(),
                    request.endTime(),
                    breakMinutes,
                    graceMinutes,
                    applicableLocation == null ? null : applicableLocation.getWorkLocationId(),
                    applicableDepartment == null
                            ? null : applicableDepartment.getDepartmentId(),
                    ShiftValidation.normalizeOptional(request.description()),
                    actorId);
            if (!active) {
                shift.changeActive(false, actorId);
            }
            saveShift(shift);
            saveWorkingDays(tenantId, shift.getShiftId(), workingDays, actorId);
            auditService.record("SHIFT_CREATED", "SHIFT", shift.getShiftId(),
                    Map.of("shiftCode", shift.getShiftCode()));
            return ShiftMapper.toResponse(
                    shift,
                    workingDays,
                    locationName(applicableLocation),
                    departmentName(applicableDepartment));
        });
    }

    public ShiftResponse update(UUID shiftId, ShiftRequest request, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        String code = ShiftValidation.normalizeCode(request.shiftCode());
        String name = ShiftValidation.normalizeName(request.shiftName());
        List<Integer> workingDays = ShiftValidation.normalizeWorkingDays(request.workingDays());
        ShiftValidation.validateTimeRange(request.startTime(), request.endTime());
        int breakMinutes = request.breakDurationMinutes() == null ? 0 : request.breakDurationMinutes();
        int graceMinutes = request.gracePeriodMinutes() == null ? 0 : request.gracePeriodMinutes();

        return transactionCallback.executeInTenant(tenantId, () -> {
            Shift shift = loadActive(shiftId);
            ShiftValidation.requireAvailableCode(
                    shiftRepository.existsActiveCodeExcluding(code, shiftId));
            WorkLocation applicableLocation =
                    resolveApplicableWorkLocation(request.applicableWorkLocationId());
            Department applicableDepartment =
                    resolveApplicableDepartment(request.applicableDepartmentId());

            // D-28: editing a shift never rewrites assignment history. Only the
            // shift definition and its working-day configuration change here.
            shift.update(
                    code,
                    name,
                    request.startTime(),
                    request.endTime(),
                    breakMinutes,
                    graceMinutes,
                    applicableLocation == null ? null : applicableLocation.getWorkLocationId(),
                    applicableDepartment == null
                            ? null : applicableDepartment.getDepartmentId(),
                    ShiftValidation.normalizeOptional(request.description()),
                    actorId);
            if (request.active() != null && request.active() != shift.isActive()) {
                shift.changeActive(request.active(), actorId);
            }
            saveShift(shift);

            workingDayRepository.deleteByShiftId(shiftId);
            saveWorkingDays(tenantId, shiftId, workingDays, actorId);
            auditService.record("SHIFT_UPDATED", "SHIFT", shift.getShiftId(),
                    Map.of("shiftCode", shift.getShiftCode()));
            return ShiftMapper.toResponse(
                    shift,
                    workingDays,
                    locationName(applicableLocation),
                    departmentName(applicableDepartment));
        });
    }

    public ShiftResponse updateStatus(
            UUID shiftId, ShiftStatusUpdateRequest request, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        boolean active = "ACTIVE".equals(request.status());

        return transactionCallback.executeInTenant(tenantId, () -> {
            Shift shift = loadActive(shiftId);
            shift.changeActive(active, actorId);
            shiftRepository.saveAndFlush(shift);
            auditService.record("SHIFT_STATUS_CHANGED", "SHIFT", shift.getShiftId(),
                    Map.of("active", active));
            return assembler.toResponse(shift);
        });
    }

    public void delete(UUID shiftId, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();

        transactionCallback.executeInTenant(tenantId, () -> {
            Shift shift = loadActive(shiftId);
            if (assignmentRepository.existsForShift(shiftId)) {
                throw ShiftValidation.shiftInUse();
            }
            shift.softDelete(actorId);
            shiftRepository.saveAndFlush(shift);
            auditService.record("SHIFT_DELETED", "SHIFT", shift.getShiftId(),
                    Map.of("shiftCode", shift.getShiftCode()));
            return null;
        });
    }

    private Shift loadActive(UUID shiftId) {
        return shiftRepository.findActiveById(shiftId)
                .orElseThrow(() -> ShiftValidation.notFound("Shift"));
    }

    /**
     * A shift may be scoped to one live work location. A null value means the
     * shift applies to every location in the tenant (D-30). The lookup runs
     * inside the tenant transaction so RLS keeps it tenant-scoped.
     */
    private WorkLocation resolveApplicableWorkLocation(UUID workLocationId) {
        if (workLocationId == null) {
            return null;
        }
        WorkLocation location = workLocationRepository.findActiveById(workLocationId)
                .orElseThrow(ShiftValidation::workLocationNotFound);
        if (!location.isActive()) {
            throw ShiftValidation.workLocationInactive();
        }
        return location;
    }

    private Department resolveApplicableDepartment(UUID departmentId) {
        if (departmentId == null) {
            return null;
        }
        Department department = departmentRepository.findActiveById(departmentId)
                .orElseThrow(() -> ShiftValidation.notFound("Department"));
        if (!department.isActive()) {
            throw ShiftValidation.validationError("The selected department is inactive");
        }
        return department;
    }

    private String locationName(WorkLocation location) {
        return location == null ? null : location.getWorkLocationName();
    }

    private String departmentName(Department department) {
        return department == null ? null : department.getDepartmentName();
    }

    private void saveShift(Shift shift) {
        try {
            shiftRepository.saveAndFlush(shift);
        } catch (DataIntegrityViolationException exception) {
            if (ShiftValidation.isUniqueViolation(exception)) {
                ShiftValidation.requireAvailableCode(true);
            }
            throw exception;
        }
    }

    private void saveWorkingDays(
            UUID tenantId, UUID shiftId, List<Integer> workingDays, UUID actorId) {
        List<ShiftWorkingDay> rows = workingDays.stream()
                .map(day -> new ShiftWorkingDay(tenantId, shiftId, day, actorId))
                .toList();
        workingDayRepository.saveAllAndFlush(rows);
    }

    private String searchPattern(String q) {
        if (q == null || q.isBlank()) {
            return null;
        }
        return "%" + q.trim().toLowerCase(Locale.ROOT) + "%";
    }
}
