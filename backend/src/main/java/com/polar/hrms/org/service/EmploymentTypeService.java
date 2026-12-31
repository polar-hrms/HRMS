package com.polar.hrms.org.service;

import com.polar.hrms.audit.service.AuditService;
import com.polar.hrms.common.audit.AuditActor;
import com.polar.hrms.common.dto.PageResponse;
import com.polar.hrms.org.dto.EmploymentTypeRequest;
import com.polar.hrms.org.dto.EmploymentTypeResponse;
import com.polar.hrms.org.dto.OrgStatusUpdateRequest;
import com.polar.hrms.org.entity.EmploymentType;
import com.polar.hrms.org.mapper.OrgMapper;
import com.polar.hrms.org.repository.EmploymentTypeRepository;
import com.polar.hrms.org.validation.OrgValidation;
import com.polar.hrms.security.AuthenticatedUser;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import com.polar.hrms.tenant.service.TenantMasterSeedService;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.UUID;

@Service
public class EmploymentTypeService {

    private final EmploymentTypeRepository employmentTypeRepository;
    private final OrgReferenceGuard referenceGuard;
    private final TenantAwareTransactionCallback transactionCallback;
    private final AuditActor auditActor;
    private final AuditService auditService;
    private final TenantMasterSeedService masterSeedService;

    public EmploymentTypeService(
            EmploymentTypeRepository employmentTypeRepository,
            OrgReferenceGuard referenceGuard,
            TenantAwareTransactionCallback transactionCallback,
            AuditActor auditActor,
            AuditService auditService,
            TenantMasterSeedService masterSeedService) {
        this.employmentTypeRepository = employmentTypeRepository;
        this.referenceGuard = referenceGuard;
        this.transactionCallback = transactionCallback;
        this.auditActor = auditActor;
        this.auditService = auditService;
        this.masterSeedService = masterSeedService;
    }

    /** Recovery path for tenants that already created their own employment types. */
    public Map<String, Integer> importPlatformDefaults(AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();

        return transactionCallback.executeInTenant(tenantId, () -> {
            TenantMasterSeedService.SeedResult result = masterSeedService.seedMissing(
                    tenantId, actorId,
                    java.util.EnumSet.of(TenantMasterSeedService.MasterKind.EMPLOYMENT_TYPES));
            int skipped = (int) Math.max(0,
                    masterSeedService.countActivePlatformMasters(
                            TenantMasterSeedService.MasterKind.EMPLOYMENT_TYPES)
                            - result.employmentTypesInserted());
            auditService.record("ORG_EMPLOYMENT_TYPES_IMPORTED", "EMPLOYMENT_TYPE", tenantId,
                    Map.of("inserted", result.employmentTypesInserted(), "skipped", skipped));
            return Map.of("inserted", result.employmentTypesInserted(), "skipped", skipped);
        });
    }

    public PageResponse<EmploymentTypeResponse> list(
            AuthenticatedUser principal, String q, Pageable pageable) {
        UUID tenantId = auditActor.requireTenantId(principal);
        String pattern = searchPattern(q);
        return transactionCallback.executeInTenant(tenantId, () -> PageResponse.from(
                employmentTypeRepository.search(pattern, pageable).map(OrgMapper::toResponse)));
    }

    public EmploymentTypeResponse get(UUID employmentTypeId, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        return transactionCallback.executeInTenant(tenantId,
                () -> OrgMapper.toResponse(loadActive(employmentTypeId)));
    }

    public EmploymentTypeResponse create(
            EmploymentTypeRequest request, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        String code = OrgValidation.normalizeCode(request.employmentTypeCode());

        return transactionCallback.executeInTenant(tenantId, () -> {
            OrgValidation.requireAvailableCode(
                    employmentTypeRepository.existsActiveCode(code), "Employment type");
            short probationMonths = probationMonths(request.probationPeriodMonths(), 0);
            boolean autoConfirm = request.autoConfirmEnabled() != null
                    && request.autoConfirmEnabled();
            validateProbation(probationMonths, autoConfirm);
            EmploymentType employmentType = new EmploymentType(
                    tenantId,
                    code,
                    OrgValidation.normalizeName(request.employmentTypeName()),
                    OrgValidation.normalizeOptional(request.description()),
                    actorId);
            employmentType.configureProbation(probationMonths, autoConfirm, actorId);
            employmentTypeRepository.saveAndFlush(employmentType);
            auditService.record("ORG_EMPLOYMENT_TYPE_CREATED", "EMPLOYMENT_TYPE",
                    employmentType.getEmploymentTypeId(),
                    Map.of("employmentTypeCode", employmentType.getEmploymentTypeCode()));
            return OrgMapper.toResponse(employmentType);
        });
    }

    public EmploymentTypeResponse update(
            UUID employmentTypeId,
            EmploymentTypeRequest request,
            AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        String code = OrgValidation.normalizeCode(request.employmentTypeCode());

        return transactionCallback.executeInTenant(tenantId, () -> {
            EmploymentType employmentType = loadActive(employmentTypeId);
            OrgValidation.requireAvailableCode(
                    employmentTypeRepository.existsActiveCodeExcluding(code, employmentTypeId),
                    "Employment type");
            short probationMonths = probationMonths(request.probationPeriodMonths(),
                    employmentType.getProbationPeriodMonths());
            boolean autoConfirm = request.autoConfirmEnabled() == null
                    ? employmentType.isAutoConfirmEnabled()
                    : request.autoConfirmEnabled();
            validateProbation(probationMonths, autoConfirm);
            employmentType.update(
                    code,
                    OrgValidation.normalizeName(request.employmentTypeName()),
                    OrgValidation.normalizeOptional(request.description()),
                    actorId);
            employmentType.configureProbation(probationMonths, autoConfirm, actorId);
            employmentTypeRepository.saveAndFlush(employmentType);
            auditService.record("ORG_EMPLOYMENT_TYPE_UPDATED", "EMPLOYMENT_TYPE",
                    employmentType.getEmploymentTypeId(),
                    Map.of("employmentTypeCode", employmentType.getEmploymentTypeCode()));
            return OrgMapper.toResponse(employmentType);
        });
    }

    private short probationMonths(Integer requested, int fallback) {
        int value = requested == null ? fallback : requested;
        if (value < 0 || value > 24) {
            throw OrgValidation.validationError(
                    "Probation period must be between 0 and 24 months");
        }
        return (short) value;
    }

    private void validateProbation(short probationMonths, boolean autoConfirm) {
        if (autoConfirm && probationMonths <= 0) {
            throw OrgValidation.validationError(
                    "Auto-confirmation needs a probation period longer than 0 months");
        }
    }

    public EmploymentTypeResponse updateStatus(
            UUID employmentTypeId,
            OrgStatusUpdateRequest request,
            AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();

        return transactionCallback.executeInTenant(tenantId, () -> {
            EmploymentType employmentType = loadActive(employmentTypeId);
            employmentType.changeActive("ACTIVE".equals(request.status()), actorId);
            employmentTypeRepository.saveAndFlush(employmentType);
            auditService.record("ORG_EMPLOYMENT_TYPE_UPDATED", "EMPLOYMENT_TYPE",
                    employmentType.getEmploymentTypeId(),
                    Map.of("active", "ACTIVE".equals(request.status())));
            return OrgMapper.toResponse(employmentType);
        });
    }

    public void delete(UUID employmentTypeId, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();

        transactionCallback.executeInTenant(tenantId, () -> {
            EmploymentType employmentType = loadActive(employmentTypeId);
            referenceGuard.assertNoActiveEmployeesForEmploymentType(tenantId, employmentTypeId);
            employmentType.softDelete(actorId);
            employmentTypeRepository.saveAndFlush(employmentType);
            auditService.record("ORG_EMPLOYMENT_TYPE_DELETED", "EMPLOYMENT_TYPE",
                    employmentType.getEmploymentTypeId(),
                    Map.of("employmentTypeCode", employmentType.getEmploymentTypeCode()));
            return null;
        });
    }

    private EmploymentType loadActive(UUID employmentTypeId) {
        return employmentTypeRepository.findActiveById(employmentTypeId)
                .orElseThrow(() -> OrgValidation.notFound("Employment type"));
    }

    private String searchPattern(String q) {
        String normalized = OrgValidation.normalizeOptional(q);
        return normalized == null ? null : "%" + normalized.toLowerCase() + "%";
    }
}
