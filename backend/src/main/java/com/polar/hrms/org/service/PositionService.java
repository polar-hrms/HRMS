package com.polar.hrms.org.service;

import com.polar.hrms.audit.service.AuditService;
import com.polar.hrms.common.audit.AuditActor;
import com.polar.hrms.common.dto.PageResponse;
import com.polar.hrms.emp.repository.EmployeeRepository;
import com.polar.hrms.org.dto.OrgDepthDtos.PositionIncumbentRequest;
import com.polar.hrms.org.dto.OrgDepthDtos.PositionRequest;
import com.polar.hrms.org.dto.OrgDepthDtos.PositionResponse;
import com.polar.hrms.org.entity.JobGrade;
import com.polar.hrms.org.entity.Position;
import com.polar.hrms.org.repository.JobGradeRepository;
import com.polar.hrms.org.repository.PositionRepository;
import com.polar.hrms.org.validation.OrgValidation;
import com.polar.hrms.security.AuthenticatedUser;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@Service
public class PositionService {

    private static final List<String> STATUSES =
            List.of(Position.STATUS_OPEN, Position.STATUS_FILLED, Position.STATUS_ON_HOLD);

    private final PositionRepository positionRepository;
    private final JobGradeRepository jobGradeRepository;
    private final EmployeeRepository employeeRepository;
    private final OrgDepthLookup lookup;
    private final TenantAwareTransactionCallback transactionCallback;
    private final AuditActor auditActor;
    private final AuditService auditService;

    public PositionService(PositionRepository positionRepository,
                           JobGradeRepository jobGradeRepository,
                           EmployeeRepository employeeRepository,
                           OrgDepthLookup lookup,
                           TenantAwareTransactionCallback transactionCallback,
                           AuditActor auditActor,
                           AuditService auditService) {
        this.positionRepository = positionRepository;
        this.jobGradeRepository = jobGradeRepository;
        this.employeeRepository = employeeRepository;
        this.lookup = lookup;
        this.transactionCallback = transactionCallback;
        this.auditActor = auditActor;
        this.auditService = auditService;
    }

    public PageResponse<PositionResponse> list(AuthenticatedUser principal, String q,
                                               String status, UUID departmentId,
                                               Pageable pageable) {
        UUID tenantId = auditActor.requireTenantId(principal);
        String pattern = OrgDepthLookup.searchPattern(q);
        String normalizedStatus = status == null || status.isBlank()
                ? null : normalizeStatus(status);
        return transactionCallback.executeInTenant(tenantId, () -> {
            Page<Position> page = positionRepository.search(
                    pattern, normalizedStatus, departmentId, pageable);
            return PageResponse.of(page, page.getContent().stream()
                    .map(this::toResponse).toList());
        });
    }

    public PositionResponse get(UUID positionId, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        return transactionCallback.executeInTenant(tenantId,
                () -> toResponse(loadActive(positionId)));
    }

    public PositionResponse create(PositionRequest request, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        String code = OrgValidation.normalizeCode(request.positionCode());
        String status = normalizeStatus(request.status());
        if (Position.STATUS_FILLED.equals(status)) {
            throw OrgValidation.validationError(
                    "Create the position as OPEN and assign an incumbent separately");
        }
        return transactionCallback.executeInTenant(tenantId, () -> {
            OrgValidation.requireAvailableCode(
                    positionRepository.existsActiveCode(code), "Position");
            validateReferences(request);
            Position position = new Position(tenantId, code,
                    OrgValidation.normalizeName(request.positionTitle()),
                    request.jobGradeId(), request.departmentId(), request.workLocationId(),
                    request.designationId(), request.fteBudget(), status,
                    OrgValidation.normalizeOptional(request.description()), actorId);
            positionRepository.saveAndFlush(position);
            auditService.record("ORG_POSITION_CREATED", "POSITION", position.getPositionId(),
                    Map.of("positionCode", position.getPositionCode()));
            return toResponse(position);
        });
    }

    public PositionResponse update(UUID positionId, PositionRequest request,
                                   AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        String code = OrgValidation.normalizeCode(request.positionCode());
        String status = normalizeStatus(request.status());
        return transactionCallback.executeInTenant(tenantId, () -> {
            Position position = loadActive(positionId);
            OrgValidation.requireAvailableCode(
                    positionRepository.existsActiveCodeExcluding(code, positionId),
                    "Position");
            validateReferences(request);
            if (Position.STATUS_FILLED.equals(status)
                    && position.getIncumbentEmployeeId() == null) {
                throw OrgValidation.validationError(
                        "Assign an incumbent before marking the position FILLED");
            }
            position.update(code, OrgValidation.normalizeName(request.positionTitle()),
                    request.jobGradeId(), request.departmentId(), request.workLocationId(),
                    request.designationId(), request.fteBudget(), status,
                    OrgValidation.normalizeOptional(request.description()), actorId);
            positionRepository.saveAndFlush(position);
            auditService.record("ORG_POSITION_UPDATED", "POSITION", position.getPositionId(),
                    Map.of("positionCode", position.getPositionCode()));
            return toResponse(position);
        });
    }

    public PositionResponse assignIncumbent(UUID positionId, PositionIncumbentRequest request,
                                            AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        return transactionCallback.executeInTenant(tenantId, () -> {
            Position position = loadActive(positionId);
            if (request.employeeId() == null) {
                position.vacate(actorId);
                positionRepository.saveAndFlush(position);
                auditService.record("ORG_POSITION_VACATED", "POSITION",
                        position.getPositionId(),
                        Map.of("positionCode", position.getPositionCode()));
                return toResponse(position);
            }
            lookup.requireEmployee(request.employeeId());
            if (positionRepository.isEmployeeFilledElsewhere(request.employeeId(), positionId)) {
                throw OrgValidation.validationError(
                        "The employee already fills another position in this tenant");
            }
            position.fill(request.employeeId(), actorId);
            positionRepository.saveAndFlush(position);
            auditService.record("ORG_POSITION_FILLED", "POSITION", position.getPositionId(),
                    Map.of("positionCode", position.getPositionCode(),
                            "employeeId", request.employeeId().toString()));
            return toResponse(position);
        });
    }

    public void delete(UUID positionId, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        transactionCallback.executeInTenant(tenantId, () -> {
            Position position = loadActive(positionId);
            if (Position.STATUS_FILLED.equals(position.getStatus())) {
                throw OrgValidation.validationError(
                        "Vacate the position before deleting it");
            }
            position.softDelete(actorId);
            positionRepository.saveAndFlush(position);
            auditService.record("ORG_POSITION_DELETED", "POSITION", position.getPositionId(),
                    Map.of("positionCode", position.getPositionCode()));
            return null;
        });
    }

    private void validateReferences(PositionRequest request) {
        if (request.jobGradeId() != null) {
            JobGrade grade = jobGradeRepository.findActiveById(request.jobGradeId())
                    .orElseThrow(() -> OrgValidation.validationError(
                            "Job grade does not exist in this tenant"));
            if (!grade.isActive()) {
                throw OrgValidation.validationError("Job grade is inactive");
            }
        }
        lookup.requireDepartment(request.departmentId());
        lookup.requireWorkLocation(request.workLocationId());
        lookup.requireDesignation(request.designationId());
    }

    private String normalizeStatus(String value) {
        String status = value == null ? "" : value.trim().toUpperCase(Locale.ROOT);
        if (!STATUSES.contains(status)) {
            throw OrgValidation.validationError(
                    "Position status must be OPEN, FILLED or ON_HOLD");
        }
        return status;
    }

    private Position loadActive(UUID positionId) {
        return positionRepository.findActiveById(positionId)
                .orElseThrow(() -> OrgValidation.notFound("Position"));
    }

    private PositionResponse toResponse(Position position) {
        String gradeCode = position.getJobGradeId() == null ? null
                : jobGradeRepository.findActiveById(position.getJobGradeId())
                        .map(JobGrade::getGradeCode).orElse(null);
        String incumbentName = position.getIncumbentEmployeeId() == null ? null
                : employeeRepository.findActiveById(position.getIncumbentEmployeeId())
                        .map(OrgDepthLookup::displayName).orElse(null);
        return new PositionResponse(
                position.getPositionId(),
                position.getPositionCode(),
                position.getPositionTitle(),
                position.getJobGradeId(),
                gradeCode,
                position.getDepartmentId(),
                lookup.departmentName(position.getDepartmentId()),
                position.getWorkLocationId(),
                lookup.workLocationName(position.getWorkLocationId()),
                position.getDesignationId(),
                lookup.designationName(position.getDesignationId()),
                position.getFteBudget(),
                position.getStatus(),
                position.getIncumbentEmployeeId(),
                incumbentName,
                position.getDescription(),
                position.isActive(),
                position.getCreatedAt(),
                position.getUpdatedAt());
    }
}
