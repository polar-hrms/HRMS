package com.polar.hrms.org.service;

import com.polar.hrms.audit.service.AuditService;
import com.polar.hrms.common.audit.AuditActor;
import com.polar.hrms.common.dto.PageResponse;
import com.polar.hrms.org.dto.OrgStatusUpdateRequest;
import com.polar.hrms.org.dto.WorkLocationRequest;
import com.polar.hrms.org.dto.WorkLocationResponse;
import com.polar.hrms.org.entity.Branch;
import com.polar.hrms.org.entity.WorkLocation;
import com.polar.hrms.org.mapper.OrgMapper;
import com.polar.hrms.org.repository.BranchRepository;
import com.polar.hrms.org.repository.WorkLocationRepository;
import com.polar.hrms.org.validation.OrgValidation;
import com.polar.hrms.platform.service.PlatformReferenceLookup;
import com.polar.hrms.security.AuthenticatedUser;
import com.polar.hrms.security.IpAllowlist;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

@Service
public class WorkLocationService {

    private final WorkLocationRepository workLocationRepository;
    private final BranchRepository branchRepository;
    private final OrgReferenceGuard referenceGuard;
    private final TenantAwareTransactionCallback transactionCallback;
    private final AuditActor auditActor;
    private final AuditService auditService;
    private final PlatformReferenceLookup referenceLookup;

    public WorkLocationService(
            WorkLocationRepository workLocationRepository,
            BranchRepository branchRepository,
            OrgReferenceGuard referenceGuard,
            TenantAwareTransactionCallback transactionCallback,
            AuditActor auditActor,
            AuditService auditService,
            PlatformReferenceLookup referenceLookup) {
        this.workLocationRepository = workLocationRepository;
        this.branchRepository = branchRepository;
        this.referenceGuard = referenceGuard;
        this.transactionCallback = transactionCallback;
        this.auditActor = auditActor;
        this.auditService = auditService;
        this.referenceLookup = referenceLookup;
    }

    public PageResponse<WorkLocationResponse> list(
            AuthenticatedUser principal, String q, UUID branchId, Pageable pageable) {
        UUID tenantId = auditActor.requireTenantId(principal);
        String pattern = searchPattern(q);
        return transactionCallback.executeInTenant(tenantId, () -> {
            Map<UUID, String> branchNames = branchNames();
            return PageResponse.from(workLocationRepository.search(pattern, branchId, pageable)
                    .map(location -> OrgMapper.toResponse(
                            location, branchNames.get(location.getBranchId()))));
        });
    }

    public WorkLocationResponse get(UUID workLocationId, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        return transactionCallback.executeInTenant(tenantId, () -> {
            WorkLocation location = loadActive(workLocationId);
            return OrgMapper.toResponse(location, branchName(location.getBranchId()));
        });
    }

    public WorkLocationResponse create(
            WorkLocationRequest request, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        String code = OrgValidation.normalizeCode(request.workLocationCode());

        return transactionCallback.executeInTenant(tenantId, () -> {
            Branch branch = loadBranch(request.branchId());
            OrgValidation.requireAvailableCode(
                    workLocationRepository.existsActiveCode(code), "Work location");
            Geography geography = resolveGeography(request);
            String ipAllowlist = normalizeIpAllowlist(request.ipAllowlist());
            WorkLocation location = new WorkLocation(
                    tenantId,
                    request.branchId(),
                    code,
                    OrgValidation.normalizeName(request.workLocationName()),
                    OrgValidation.normalizeOptional(request.addressLine1()),
                    OrgValidation.normalizeOptional(request.addressLine2()),
                    OrgValidation.normalizeOptional(request.city()),
                    OrgValidation.normalizeOptional(request.state()),
                    OrgValidation.normalizeOptional(request.pinCode()),
                    geography.countryId(),
                    geography.stateId(),
                    geography.cityId(),
                    ipAllowlist,
                    actorId);
            workLocationRepository.saveAndFlush(location);
            auditService.record("ORG_WORK_LOCATION_CREATED", "WORK_LOCATION",
                    location.getWorkLocationId(),
                    Map.of("workLocationCode", location.getWorkLocationCode()));
            return OrgMapper.toResponse(location, branch.getBranchName());
        });
    }

    public WorkLocationResponse update(
            UUID workLocationId, WorkLocationRequest request, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        String code = OrgValidation.normalizeCode(request.workLocationCode());

        return transactionCallback.executeInTenant(tenantId, () -> {
            WorkLocation location = loadActive(workLocationId);
            Branch branch = loadBranch(request.branchId());
            OrgValidation.requireAvailableCode(
                    workLocationRepository.existsActiveCodeExcluding(code, workLocationId),
                    "Work location");
            Geography geography = resolveGeography(request);
            String ipAllowlist = normalizeIpAllowlist(request.ipAllowlist());
            location.update(
                    request.branchId(),
                    code,
                    OrgValidation.normalizeName(request.workLocationName()),
                    OrgValidation.normalizeOptional(request.addressLine1()),
                    OrgValidation.normalizeOptional(request.addressLine2()),
                    OrgValidation.normalizeOptional(request.city()),
                    OrgValidation.normalizeOptional(request.state()),
                    OrgValidation.normalizeOptional(request.pinCode()),
                    geography.countryId(),
                    geography.stateId(),
                    geography.cityId(),
                    ipAllowlist,
                    actorId);
            workLocationRepository.saveAndFlush(location);
            auditService.record("ORG_WORK_LOCATION_UPDATED", "WORK_LOCATION",
                    location.getWorkLocationId(),
                    Map.of("workLocationCode", location.getWorkLocationCode()));
            return OrgMapper.toResponse(location, branch.getBranchName());
        });
    }

    public WorkLocationResponse updateStatus(
            UUID workLocationId, OrgStatusUpdateRequest request, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();

        return transactionCallback.executeInTenant(tenantId, () -> {
            WorkLocation location = loadActive(workLocationId);
            location.changeActive("ACTIVE".equals(request.status()), actorId);
            workLocationRepository.saveAndFlush(location);
            auditService.record("ORG_WORK_LOCATION_UPDATED", "WORK_LOCATION",
                    location.getWorkLocationId(),
                    Map.of("active", "ACTIVE".equals(request.status())));
            return OrgMapper.toResponse(location, branchName(location.getBranchId()));
        });
    }

    public void delete(UUID workLocationId, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();

        transactionCallback.executeInTenant(tenantId, () -> {
            WorkLocation location = loadActive(workLocationId);
            referenceGuard.assertNoActiveEmployeesForWorkLocation(tenantId, workLocationId);
            location.softDelete(actorId);
            workLocationRepository.saveAndFlush(location);
            auditService.record("ORG_WORK_LOCATION_DELETED", "WORK_LOCATION",
                    location.getWorkLocationId(),
                    Map.of("workLocationCode", location.getWorkLocationCode()));
            return null;
        });
    }

    private String normalizeIpAllowlist(String value) {
        try {
            return IpAllowlist.normalize(value);
        } catch (IllegalArgumentException exception) {
            throw OrgValidation.validationError(
                    "IP allow-list must contain valid IP addresses or CIDR ranges");
        }
    }

    private Geography resolveGeography(WorkLocationRequest request) {
        UUID countryId = request.countryId();
        UUID stateId = request.stateId();
        UUID cityId = request.cityId();
        if (stateId != null && countryId == null) {
            throw OrgValidation.validationError("Select a country before a state");
        }
        if (cityId != null && stateId == null) {
            throw OrgValidation.validationError("Select a state before a city");
        }
        if (countryId != null) {
            referenceLookup.requireCountryById(countryId);
        }
        if (stateId != null) {
            referenceLookup.requireStateForCountry(countryId, stateId);
        }
        if (cityId != null) {
            referenceLookup.requireCityForState(stateId, cityId);
        }
        return new Geography(countryId, stateId, cityId);
    }

    private record Geography(UUID countryId, UUID stateId, UUID cityId) {
    }

    private WorkLocation loadActive(UUID workLocationId) {
        return workLocationRepository.findActiveById(workLocationId)
                .orElseThrow(() -> OrgValidation.notFound("Work location"));
    }

    private Branch loadBranch(UUID branchId) {
        return branchRepository.findActiveById(branchId)
                .orElseThrow(() -> OrgValidation.validationError(
                        "Branch does not exist in this tenant"));
    }

    private String branchName(UUID branchId) {
        return branchRepository.findActiveById(branchId)
                .map(Branch::getBranchName)
                .orElse(null);
    }

    private Map<UUID, String> branchNames() {
        Map<UUID, String> names = new HashMap<>();
        for (Branch branch : branchRepository.findAllActive()) {
            names.put(branch.getBranchId(), branch.getBranchName());
        }
        return names;
    }

    private String searchPattern(String q) {
        String normalized = OrgValidation.normalizeOptional(q);
        return normalized == null ? null : "%" + normalized.toLowerCase() + "%";
    }
}
