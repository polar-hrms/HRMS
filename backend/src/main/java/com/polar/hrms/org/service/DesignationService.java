package com.polar.hrms.org.service;

import com.polar.hrms.audit.service.AuditService;
import com.polar.hrms.common.audit.AuditActor;
import com.polar.hrms.common.dto.PageResponse;
import com.polar.hrms.org.dto.DesignationRequest;
import com.polar.hrms.org.dto.DesignationResponse;
import com.polar.hrms.org.dto.OrgStatusUpdateRequest;
import com.polar.hrms.org.entity.Designation;
import com.polar.hrms.org.mapper.OrgMapper;
import com.polar.hrms.org.repository.DesignationRepository;
import com.polar.hrms.org.validation.OrgValidation;
import com.polar.hrms.security.AuthenticatedUser;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.UUID;

@Service
public class DesignationService {

    private final DesignationRepository designationRepository;
    private final OrgReferenceGuard referenceGuard;
    private final TenantAwareTransactionCallback transactionCallback;
    private final AuditActor auditActor;
    private final AuditService auditService;

    public DesignationService(
            DesignationRepository designationRepository,
            OrgReferenceGuard referenceGuard,
            TenantAwareTransactionCallback transactionCallback,
            AuditActor auditActor,
            AuditService auditService) {
        this.designationRepository = designationRepository;
        this.referenceGuard = referenceGuard;
        this.transactionCallback = transactionCallback;
        this.auditActor = auditActor;
        this.auditService = auditService;
    }

    public PageResponse<DesignationResponse> list(
            AuthenticatedUser principal, String q, Pageable pageable) {
        UUID tenantId = auditActor.requireTenantId(principal);
        String pattern = searchPattern(q);
        return transactionCallback.executeInTenant(tenantId, () -> PageResponse.from(
                designationRepository.search(pattern, pageable).map(OrgMapper::toResponse)));
    }

    public DesignationResponse get(UUID designationId, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        return transactionCallback.executeInTenant(tenantId,
                () -> OrgMapper.toResponse(loadActive(designationId)));
    }

    public DesignationResponse create(DesignationRequest request, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        String code = OrgValidation.normalizeCode(request.designationCode());

        return transactionCallback.executeInTenant(tenantId, () -> {
            OrgValidation.requireAvailableCode(
                    designationRepository.existsActiveCode(code), "Designation");
            Designation designation = new Designation(
                    tenantId,
                    code,
                    OrgValidation.normalizeName(request.designationName()),
                    OrgValidation.normalizeOptional(request.description()),
                    actorId);
            designationRepository.saveAndFlush(designation);
            auditService.record("ORG_DESIGNATION_CREATED", "DESIGNATION",
                    designation.getDesignationId(),
                    Map.of("designationCode", designation.getDesignationCode()));
            return OrgMapper.toResponse(designation);
        });
    }

    public DesignationResponse update(
            UUID designationId, DesignationRequest request, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        String code = OrgValidation.normalizeCode(request.designationCode());

        return transactionCallback.executeInTenant(tenantId, () -> {
            Designation designation = loadActive(designationId);
            OrgValidation.requireAvailableCode(
                    designationRepository.existsActiveCodeExcluding(code, designationId),
                    "Designation");
            designation.update(
                    code,
                    OrgValidation.normalizeName(request.designationName()),
                    OrgValidation.normalizeOptional(request.description()),
                    actorId);
            designationRepository.saveAndFlush(designation);
            auditService.record("ORG_DESIGNATION_UPDATED", "DESIGNATION",
                    designation.getDesignationId(),
                    Map.of("designationCode", designation.getDesignationCode()));
            return OrgMapper.toResponse(designation);
        });
    }

    public DesignationResponse updateStatus(
            UUID designationId, OrgStatusUpdateRequest request, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();

        return transactionCallback.executeInTenant(tenantId, () -> {
            Designation designation = loadActive(designationId);
            designation.changeActive("ACTIVE".equals(request.status()), actorId);
            designationRepository.saveAndFlush(designation);
            auditService.record("ORG_DESIGNATION_UPDATED", "DESIGNATION",
                    designation.getDesignationId(),
                    Map.of("active", "ACTIVE".equals(request.status())));
            return OrgMapper.toResponse(designation);
        });
    }

    public void delete(UUID designationId, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();

        transactionCallback.executeInTenant(tenantId, () -> {
            Designation designation = loadActive(designationId);
            referenceGuard.assertNoActiveEmployeesForDesignation(tenantId, designationId);
            designation.softDelete(actorId);
            designationRepository.saveAndFlush(designation);
            auditService.record("ORG_DESIGNATION_DELETED", "DESIGNATION",
                    designation.getDesignationId(),
                    Map.of("designationCode", designation.getDesignationCode()));
            return null;
        });
    }

    private Designation loadActive(UUID designationId) {
        return designationRepository.findActiveById(designationId)
                .orElseThrow(() -> OrgValidation.notFound("Designation"));
    }

    private String searchPattern(String q) {
        String normalized = OrgValidation.normalizeOptional(q);
        return normalized == null ? null : "%" + normalized.toLowerCase() + "%";
    }
}
