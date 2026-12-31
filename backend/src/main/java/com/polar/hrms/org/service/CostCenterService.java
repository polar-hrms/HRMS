package com.polar.hrms.org.service;

import com.polar.hrms.audit.service.AuditService;
import com.polar.hrms.common.audit.AuditActor;
import com.polar.hrms.common.dto.PageResponse;
import com.polar.hrms.org.dto.OrgDepthDtos.CostCenterRequest;
import com.polar.hrms.org.dto.OrgDepthDtos.CostCenterResponse;
import com.polar.hrms.org.dto.OrgStatusUpdateRequest;
import com.polar.hrms.org.entity.CostCenter;
import com.polar.hrms.org.repository.CostCenterRepository;
import com.polar.hrms.org.validation.OrgValidation;
import com.polar.hrms.security.AuthenticatedUser;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

@Service
public class CostCenterService {

    private static final int MAX_HIERARCHY_DEPTH = 50;

    private final CostCenterRepository costCenterRepository;
    private final OrgDepthLookup lookup;
    private final TenantAwareTransactionCallback transactionCallback;
    private final AuditActor auditActor;
    private final AuditService auditService;

    @PersistenceContext
    private EntityManager entityManager;

    public CostCenterService(CostCenterRepository costCenterRepository,
                             OrgDepthLookup lookup,
                             TenantAwareTransactionCallback transactionCallback,
                             AuditActor auditActor,
                             AuditService auditService) {
        this.costCenterRepository = costCenterRepository;
        this.lookup = lookup;
        this.transactionCallback = transactionCallback;
        this.auditActor = auditActor;
        this.auditService = auditService;
    }

    public PageResponse<CostCenterResponse> list(AuthenticatedUser principal, String q,
                                                 Pageable pageable) {
        UUID tenantId = auditActor.requireTenantId(principal);
        String pattern = OrgDepthLookup.searchPattern(q);
        return transactionCallback.executeInTenant(tenantId, () -> {
            Page<CostCenter> page = costCenterRepository.search(pattern, pageable);
            Map<UUID, String> names = names();
            return PageResponse.of(page, page.getContent().stream()
                    .map(center -> toResponse(center, names)).toList());
        });
    }

    public CostCenterResponse get(UUID costCenterId, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        return transactionCallback.executeInTenant(tenantId,
                () -> toResponse(loadActive(costCenterId), names()));
    }

    public CostCenterResponse create(CostCenterRequest request, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        String code = OrgValidation.normalizeCode(request.costCenterCode());
        return transactionCallback.executeInTenant(tenantId, () -> {
            OrgValidation.requireAvailableCode(
                    costCenterRepository.existsActiveCode(code), "Cost center");
            if (request.parentCostCenterId() != null) {
                loadActive(request.parentCostCenterId());
            }
            lookup.requireEmployee(request.managerEmployeeId());
            CostCenter center = new CostCenter(tenantId, code,
                    OrgValidation.normalizeName(request.costCenterName()),
                    request.parentCostCenterId(), request.managerEmployeeId(),
                    OrgValidation.normalizeOptional(request.description()), actorId);
            costCenterRepository.saveAndFlush(center);
            auditService.record("ORG_COST_CENTER_CREATED", "COST_CENTER",
                    center.getCostCenterId(),
                    Map.of("costCenterCode", center.getCostCenterCode()));
            return toResponse(center, names());
        });
    }

    public CostCenterResponse update(UUID costCenterId, CostCenterRequest request,
                                     AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        String code = OrgValidation.normalizeCode(request.costCenterCode());
        return transactionCallback.executeInTenant(tenantId, () -> {
            CostCenter center = loadActive(costCenterId);
            OrgValidation.requireAvailableCode(
                    costCenterRepository.existsActiveCodeExcluding(code, costCenterId),
                    "Cost center");
            validateParent(costCenterId, request.parentCostCenterId());
            lookup.requireEmployee(request.managerEmployeeId());
            center.update(code, OrgValidation.normalizeName(request.costCenterName()),
                    request.parentCostCenterId(), request.managerEmployeeId(),
                    OrgValidation.normalizeOptional(request.description()), actorId);
            costCenterRepository.saveAndFlush(center);
            auditService.record("ORG_COST_CENTER_UPDATED", "COST_CENTER",
                    center.getCostCenterId(),
                    Map.of("costCenterCode", center.getCostCenterCode()));
            return toResponse(center, names());
        });
    }

    public CostCenterResponse updateStatus(UUID costCenterId, OrgStatusUpdateRequest request,
                                           AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        boolean active = "ACTIVE".equals(request.status());
        return transactionCallback.executeInTenant(tenantId, () -> {
            CostCenter center = loadActive(costCenterId);
            center.changeActive(active, actorId);
            costCenterRepository.saveAndFlush(center);
            auditService.record("ORG_COST_CENTER_UPDATED", "COST_CENTER",
                    center.getCostCenterId(), Map.of("active", active));
            return toResponse(center, names());
        });
    }

    public void delete(UUID costCenterId, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        transactionCallback.executeInTenant(tenantId, () -> {
            CostCenter center = loadActive(costCenterId);
            if (costCenterRepository.hasActiveChildren(costCenterId)) {
                throw OrgValidation.validationError(
                        "Cost center has active child cost centers and cannot be deleted");
            }
            Number departments = (Number) entityManager.createNativeQuery("""
                    SELECT COUNT(*) FROM polar_org.org_departments
                    WHERE cost_center_id = ?1 AND is_deleted = FALSE
                    """).setParameter(1, costCenterId).getSingleResult();
            if (departments.longValue() > 0) {
                throw OrgValidation.validationError(
                        "Cost center is linked to departments and cannot be deleted");
            }
            center.softDelete(actorId);
            costCenterRepository.saveAndFlush(center);
            auditService.record("ORG_COST_CENTER_DELETED", "COST_CENTER",
                    center.getCostCenterId(),
                    Map.of("costCenterCode", center.getCostCenterCode()));
            return null;
        });
    }

    private void validateParent(UUID costCenterId, UUID parentId) {
        if (parentId == null) {
            return;
        }
        if (parentId.equals(costCenterId)) {
            throw OrgValidation.validationError("A cost center cannot be its own parent");
        }
        CostCenter cursor = loadActive(parentId);
        int depth = 0;
        while (cursor != null) {
            if (++depth > MAX_HIERARCHY_DEPTH) {
                throw OrgValidation.validationError(
                        "Cost center hierarchy exceeds the maximum supported depth");
            }
            if (cursor.getCostCenterId().equals(costCenterId)) {
                throw OrgValidation.validationError(
                        "Cost center hierarchy cannot contain a cycle");
            }
            UUID next = cursor.getParentCostCenterId();
            cursor = next == null ? null
                    : costCenterRepository.findActiveById(next).orElse(null);
        }
    }

    private CostCenter loadActive(UUID costCenterId) {
        return costCenterRepository.findActiveById(costCenterId)
                .orElseThrow(() -> OrgValidation.notFound("Cost center"));
    }

    private Map<UUID, String> names() {
        Map<UUID, String> names = new HashMap<>();
        for (CostCenter center : costCenterRepository.findAllActive()) {
            names.put(center.getCostCenterId(), center.getCostCenterName());
        }
        return names;
    }

    private CostCenterResponse toResponse(CostCenter center, Map<UUID, String> names) {
        return new CostCenterResponse(
                center.getCostCenterId(),
                center.getCostCenterCode(),
                center.getCostCenterName(),
                center.getParentCostCenterId(),
                center.getParentCostCenterId() == null
                        ? null : names.get(center.getParentCostCenterId()),
                center.getManagerEmployeeId(),
                lookup.employeeName(center.getManagerEmployeeId()),
                center.getDescription(),
                center.isActive(),
                center.getCreatedAt(),
                center.getUpdatedAt());
    }
}
