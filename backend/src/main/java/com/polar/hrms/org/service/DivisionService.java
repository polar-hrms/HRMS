package com.polar.hrms.org.service;

import com.polar.hrms.audit.service.AuditService;
import com.polar.hrms.common.audit.AuditActor;
import com.polar.hrms.common.dto.PageResponse;
import com.polar.hrms.org.dto.OrgDepthDtos.DivisionRequest;
import com.polar.hrms.org.dto.OrgDepthDtos.DivisionResponse;
import com.polar.hrms.org.dto.OrgStatusUpdateRequest;
import com.polar.hrms.org.entity.Division;
import com.polar.hrms.org.repository.DivisionRepository;
import com.polar.hrms.org.repository.TeamRepository;
import com.polar.hrms.org.validation.OrgValidation;
import com.polar.hrms.security.AuthenticatedUser;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.UUID;

@Service
public class DivisionService {

    private final DivisionRepository divisionRepository;
    private final TeamRepository teamRepository;
    private final OrgDepthLookup lookup;
    private final TenantAwareTransactionCallback transactionCallback;
    private final AuditActor auditActor;
    private final AuditService auditService;

    public DivisionService(DivisionRepository divisionRepository,
                           TeamRepository teamRepository,
                           OrgDepthLookup lookup,
                           TenantAwareTransactionCallback transactionCallback,
                           AuditActor auditActor,
                           AuditService auditService) {
        this.divisionRepository = divisionRepository;
        this.teamRepository = teamRepository;
        this.lookup = lookup;
        this.transactionCallback = transactionCallback;
        this.auditActor = auditActor;
        this.auditService = auditService;
    }

    public PageResponse<DivisionResponse> list(AuthenticatedUser principal, String q,
                                               Pageable pageable) {
        UUID tenantId = auditActor.requireTenantId(principal);
        String pattern = OrgDepthLookup.searchPattern(q);
        return transactionCallback.executeInTenant(tenantId, () -> {
            Page<Division> page = divisionRepository.search(pattern, pageable);
            return PageResponse.of(page, page.getContent().stream()
                    .map(this::toResponse).toList());
        });
    }

    public DivisionResponse get(UUID divisionId, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        return transactionCallback.executeInTenant(tenantId,
                () -> toResponse(loadActive(divisionId)));
    }

    public DivisionResponse create(DivisionRequest request, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        String code = OrgValidation.normalizeCode(request.divisionCode());
        return transactionCallback.executeInTenant(tenantId, () -> {
            OrgValidation.requireAvailableCode(
                    divisionRepository.existsActiveCode(code), "Division");
            lookup.requireEmployee(request.headEmployeeId());
            Division division = new Division(tenantId, code,
                    OrgValidation.normalizeName(request.divisionName()),
                    request.headEmployeeId(),
                    OrgValidation.normalizeOptional(request.description()), actorId);
            divisionRepository.saveAndFlush(division);
            auditService.record("ORG_DIVISION_CREATED", "DIVISION", division.getDivisionId(),
                    Map.of("divisionCode", division.getDivisionCode()));
            return toResponse(division);
        });
    }

    public DivisionResponse update(UUID divisionId, DivisionRequest request,
                                   AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        String code = OrgValidation.normalizeCode(request.divisionCode());
        return transactionCallback.executeInTenant(tenantId, () -> {
            Division division = loadActive(divisionId);
            OrgValidation.requireAvailableCode(
                    divisionRepository.existsActiveCodeExcluding(code, divisionId), "Division");
            lookup.requireEmployee(request.headEmployeeId());
            division.update(code, OrgValidation.normalizeName(request.divisionName()),
                    request.headEmployeeId(),
                    OrgValidation.normalizeOptional(request.description()), actorId);
            divisionRepository.saveAndFlush(division);
            auditService.record("ORG_DIVISION_UPDATED", "DIVISION", division.getDivisionId(),
                    Map.of("divisionCode", division.getDivisionCode()));
            return toResponse(division);
        });
    }

    public DivisionResponse updateStatus(UUID divisionId, OrgStatusUpdateRequest request,
                                         AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        boolean active = "ACTIVE".equals(request.status());
        return transactionCallback.executeInTenant(tenantId, () -> {
            Division division = loadActive(divisionId);
            division.changeActive(active, actorId);
            divisionRepository.saveAndFlush(division);
            auditService.record("ORG_DIVISION_UPDATED", "DIVISION", division.getDivisionId(),
                    Map.of("active", active));
            return toResponse(division);
        });
    }

    public void delete(UUID divisionId, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        transactionCallback.executeInTenant(tenantId, () -> {
            Division division = loadActive(divisionId);
            if (teamRepository.countByDivisionIdAndIsDeletedFalse(divisionId) > 0) {
                throw OrgValidation.validationError(
                        "Division has active teams and cannot be deleted");
            }
            division.softDelete(actorId);
            divisionRepository.saveAndFlush(division);
            auditService.record("ORG_DIVISION_DELETED", "DIVISION", division.getDivisionId(),
                    Map.of("divisionCode", division.getDivisionCode()));
            return null;
        });
    }

    private Division loadActive(UUID divisionId) {
        return divisionRepository.findActiveById(divisionId)
                .orElseThrow(() -> OrgValidation.notFound("Division"));
    }

    private DivisionResponse toResponse(Division division) {
        return new DivisionResponse(
                division.getDivisionId(),
                division.getDivisionCode(),
                division.getDivisionName(),
                division.getHeadEmployeeId(),
                lookup.employeeName(division.getHeadEmployeeId()),
                division.getDescription(),
                division.isActive(),
                division.getCreatedAt(),
                division.getUpdatedAt());
    }
}
