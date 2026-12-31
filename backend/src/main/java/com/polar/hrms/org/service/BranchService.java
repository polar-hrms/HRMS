package com.polar.hrms.org.service;

import com.polar.hrms.audit.service.AuditService;
import com.polar.hrms.common.audit.AuditActor;
import com.polar.hrms.common.dto.PageResponse;
import com.polar.hrms.org.dto.BranchRequest;
import com.polar.hrms.org.dto.BranchResponse;
import com.polar.hrms.org.dto.OrgStatusUpdateRequest;
import com.polar.hrms.org.entity.Branch;
import com.polar.hrms.org.mapper.OrgMapper;
import com.polar.hrms.org.repository.BranchRepository;
import com.polar.hrms.org.repository.EstablishmentTypeRepository;
import com.polar.hrms.org.validation.OrgValidation;
import com.polar.hrms.platform.service.PlatformReferenceLookup;
import com.polar.hrms.security.AuthenticatedUser;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.UUID;

@Service
public class BranchService {

    private final BranchRepository branchRepository;
    private final EstablishmentTypeRepository establishmentTypeRepository;
    private final OrgReferenceGuard referenceGuard;
    private final TenantAwareTransactionCallback transactionCallback;
    private final AuditActor auditActor;
    private final AuditService auditService;
    private final PlatformReferenceLookup referenceLookup;
    private final com.polar.hrms.platform.service.TenantSubscriptionService subscriptionService;

    public BranchService(
            BranchRepository branchRepository,
            EstablishmentTypeRepository establishmentTypeRepository,
            OrgReferenceGuard referenceGuard,
            TenantAwareTransactionCallback transactionCallback,
            AuditActor auditActor,
            AuditService auditService,
            PlatformReferenceLookup referenceLookup,
            com.polar.hrms.platform.service.TenantSubscriptionService subscriptionService) {
        this.branchRepository = branchRepository;
        this.establishmentTypeRepository = establishmentTypeRepository;
        this.referenceGuard = referenceGuard;
        this.transactionCallback = transactionCallback;
        this.auditActor = auditActor;
        this.auditService = auditService;
        this.referenceLookup = referenceLookup;
        this.subscriptionService = subscriptionService;
    }

    public PageResponse<BranchResponse> list(
            AuthenticatedUser principal, String q, Pageable pageable) {
        UUID tenantId = auditActor.requireTenantId(principal);
        String pattern = searchPattern(q);
        return transactionCallback.executeInTenant(tenantId, () -> PageResponse.from(
                branchRepository.search(pattern, pageable).map(OrgMapper::toResponse)));
    }

    public BranchResponse get(UUID branchId, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        return transactionCallback.executeInTenant(tenantId,
                () -> OrgMapper.toResponse(loadActive(branchId)));
    }

    public BranchResponse create(BranchRequest request, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        String code = OrgValidation.normalizeCode(request.branchCode());

        return transactionCallback.executeInTenant(tenantId, () -> {
            subscriptionService.requireCapacity(tenantId, "MAX_BRANCHES");
            OrgValidation.requireAvailableCode(branchRepository.existsActiveCode(code), "Branch");
            Geography geography = resolveGeography(request);
            validateEstablishmentType(request.establishmentTypeId());
            Branch branch = new Branch(
                    tenantId,
                    code,
                    OrgValidation.normalizeName(request.branchName()),
                    OrgValidation.normalizeOptional(request.addressLine1()),
                    OrgValidation.normalizeOptional(request.addressLine2()),
                    OrgValidation.normalizeOptional(request.city()),
                    OrgValidation.normalizeOptional(request.state()),
                    OrgValidation.normalizeOptional(request.pinCode()),
                    geography.countryCode() == null
                            ? OrgValidation.normalizeCountry(request.country())
                            : geography.countryCode(),
                    OrgValidation.normalizeOptional(request.timezone()),
                    geography.countryId(),
                    geography.stateId(),
                    geography.cityId(),
                    actorId,
                    request.establishmentTypeId(),
                    OrgValidation.normalizeOptional(request.workingConditions()),
                    OrgValidation.normalizeOptional(request.exemptionFlags()));
            branchRepository.saveAndFlush(branch);
            auditService.record("ORG_BRANCH_CREATED", "BRANCH", branch.getBranchId(),
                    Map.of("branchCode", branch.getBranchCode()));
            return OrgMapper.toResponse(branch);
        });
    }

    public BranchResponse update(
            UUID branchId, BranchRequest request, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        String code = OrgValidation.normalizeCode(request.branchCode());

        return transactionCallback.executeInTenant(tenantId, () -> {
            Branch branch = loadActive(branchId);
            OrgValidation.requireAvailableCode(
                    branchRepository.existsActiveCodeExcluding(code, branchId), "Branch");
            Geography geography = resolveGeography(request);
            validateEstablishmentType(request.establishmentTypeId());
            branch.update(
                    code,
                    OrgValidation.normalizeName(request.branchName()),
                    OrgValidation.normalizeOptional(request.addressLine1()),
                    OrgValidation.normalizeOptional(request.addressLine2()),
                    OrgValidation.normalizeOptional(request.city()),
                    OrgValidation.normalizeOptional(request.state()),
                    OrgValidation.normalizeOptional(request.pinCode()),
                    geography.countryCode() == null
                            ? OrgValidation.normalizeCountry(request.country())
                            : geography.countryCode(),
                    OrgValidation.normalizeOptional(request.timezone()),
                    geography.countryId(),
                    geography.stateId(),
                    geography.cityId(),
                    actorId,
                    request.establishmentTypeId(),
                    OrgValidation.normalizeOptional(request.workingConditions()),
                    OrgValidation.normalizeOptional(request.exemptionFlags()));
            branchRepository.saveAndFlush(branch);
            auditService.record("ORG_BRANCH_UPDATED", "BRANCH", branch.getBranchId(),
                    Map.of("branchCode", branch.getBranchCode()));
            return OrgMapper.toResponse(branch);
        });
    }

    public BranchResponse updateStatus(
            UUID branchId, OrgStatusUpdateRequest request, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();

        return transactionCallback.executeInTenant(tenantId, () -> {
            Branch branch = loadActive(branchId);
            branch.changeActive("ACTIVE".equals(request.status()), actorId);
            branchRepository.saveAndFlush(branch);
            auditService.record("ORG_BRANCH_UPDATED", "BRANCH", branch.getBranchId(),
                    Map.of("active", "ACTIVE".equals(request.status())));
            return OrgMapper.toResponse(branch);
        });
    }

    public void delete(UUID branchId, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();

        transactionCallback.executeInTenant(tenantId, () -> {
            Branch branch = loadActive(branchId);
            referenceGuard.assertNoActiveEmployeesForBranch(tenantId, branchId);
            // A branch with active work locations must not be deleted: the
            // children would remain with a dangling branch reference.
            referenceGuard.assertNoActiveWorkLocationsForBranch(tenantId, branchId);
            branch.softDelete(actorId);
            branchRepository.saveAndFlush(branch);
            auditService.record("ORG_BRANCH_DELETED", "BRANCH", branch.getBranchId(),
                    Map.of("branchCode", branch.getBranchCode()));
            return null;
        });
    }

    private Geography resolveGeography(BranchRequest request) {
        UUID countryId = request.countryId();
        UUID stateId = request.stateId();
        UUID cityId = request.cityId();
        if (stateId != null && countryId == null) {
            throw OrgValidation.validationError("Select a country before a state");
        }
        if (cityId != null && stateId == null) {
            throw OrgValidation.validationError("Select a state before a city");
        }
        String countryCode = null;
        if (countryId != null) {
            referenceLookup.requireCountryById(countryId);
            countryCode = referenceLookup.countryIsoById(countryId);
        }
        if (stateId != null) {
            referenceLookup.requireStateForCountry(countryId, stateId);
        }
        if (cityId != null) {
            referenceLookup.requireCityForState(stateId, cityId);
        }
        return new Geography(countryId, stateId, cityId, countryCode);
    }

    private record Geography(UUID countryId, UUID stateId, UUID cityId, String countryCode) {
    }

    private Branch loadActive(UUID branchId) {
        return branchRepository.findActiveById(branchId)
                .orElseThrow(() -> OrgValidation.notFound("Branch"));
    }

    private String searchPattern(String q) {
        String normalized = OrgValidation.normalizeOptional(q);
        return normalized == null ? null : "%" + normalized.toLowerCase() + "%";
    }

    private void validateEstablishmentType(UUID establishmentTypeId) {
        if (establishmentTypeId != null
                && establishmentTypeRepository.findActiveById(establishmentTypeId).isEmpty()) {
            throw new com.polar.hrms.exception.BusinessException(
                    org.springframework.http.HttpStatus.NOT_FOUND,
                    "NOT_FOUND",
                    "Establishment type was not found");
        }
    }
}
