package com.polar.hrms.org.service;

import com.polar.hrms.audit.service.AuditService;
import com.polar.hrms.common.audit.AuditActor;
import com.polar.hrms.exception.BusinessException;
import com.polar.hrms.org.dto.LabourCodeDtos.EmployeeCategoryResponse;
import com.polar.hrms.org.dto.LabourCodeDtos.EstablishmentTypeResponse;
import com.polar.hrms.org.dto.LabourCodeDtos.MasterRequest;
import com.polar.hrms.org.entity.EmployeeCategory;
import com.polar.hrms.org.entity.EstablishmentType;
import com.polar.hrms.org.repository.EmployeeCategoryRepository;
import com.polar.hrms.org.repository.EstablishmentTypeRepository;
import com.polar.hrms.security.AuthenticatedUser;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * GAP-M6-10: tenant labour-code configuration masters (employee categories
 * and establishment types). Existing tenants receive seeded defaults; every
 * change is audited and tenant scoped by RLS.
 */
@Service
public class LabourCodeConfigService {

    private final EmployeeCategoryRepository categoryRepository;
    private final EstablishmentTypeRepository establishmentTypeRepository;
    private final TenantAwareTransactionCallback transactionCallback;
    private final AuditActor auditActor;
    private final AuditService auditService;

    public LabourCodeConfigService(
            EmployeeCategoryRepository categoryRepository,
            EstablishmentTypeRepository establishmentTypeRepository,
            TenantAwareTransactionCallback transactionCallback,
            AuditActor auditActor,
            AuditService auditService) {
        this.categoryRepository = categoryRepository;
        this.establishmentTypeRepository = establishmentTypeRepository;
        this.transactionCallback = transactionCallback;
        this.auditActor = auditActor;
        this.auditService = auditService;
    }

    public List<EmployeeCategoryResponse> listCategories(AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        return transactionCallback.executeInTenant(tenantId, () ->
                categoryRepository.findActive().stream()
                        .map(LabourCodeConfigService::toResponse).toList());
    }

    public EmployeeCategoryResponse createCategory(
            MasterRequest request, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        String code = normalizeCode(request.code());
        return transactionCallback.executeInTenant(tenantId, () -> {
            if (categoryRepository.existsActiveCode(code)) {
                throw new BusinessException(HttpStatus.CONFLICT,
                        "DUPLICATE_EMPLOYEE_CATEGORY",
                        "An employee category with this code already exists");
            }
            EmployeeCategory category = new EmployeeCategory(
                    tenantId, code, normalizeName(request.name()),
                    normalizeOptional(request.description()),
                    Boolean.TRUE.equals(request.defaultCategory()), actorId);
            if (request.active() != null && !request.active()) {
                category.changeActive(false, actorId);
            }
            categoryRepository.saveAndFlush(category);
            auditService.record("EMPLOYEE_CATEGORY_CREATED", "EMPLOYEE_CATEGORY",
                    category.getEmployeeCategoryId(), Map.of("code", code));
            return toResponse(category);
        });
    }

    public EmployeeCategoryResponse updateCategory(
            UUID categoryId, MasterRequest request, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        String code = normalizeCode(request.code());
        return transactionCallback.executeInTenant(tenantId, () -> {
            EmployeeCategory category = categoryRepository.findActiveById(categoryId)
                    .orElseThrow(() -> notFound("Employee category"));
            if (categoryRepository.existsActiveCodeExcluding(code, categoryId)) {
                throw new BusinessException(HttpStatus.CONFLICT,
                        "DUPLICATE_EMPLOYEE_CATEGORY",
                        "An employee category with this code already exists");
            }
            boolean active = request.active() == null
                    ? category.isActive() : request.active();
            category.update(code, normalizeName(request.name()),
                    normalizeOptional(request.description()),
                    request.defaultCategory() == null
                            ? category.isDefault() : request.defaultCategory(),
                    active, actorId);
            categoryRepository.saveAndFlush(category);
            auditService.record("EMPLOYEE_CATEGORY_UPDATED", "EMPLOYEE_CATEGORY",
                    category.getEmployeeCategoryId(), Map.of("code", code));
            return toResponse(category);
        });
    }

    public List<EstablishmentTypeResponse> listEstablishmentTypes(
            AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        return transactionCallback.executeInTenant(tenantId, () ->
                establishmentTypeRepository.findActive().stream()
                        .map(LabourCodeConfigService::toResponse).toList());
    }

    public EstablishmentTypeResponse createEstablishmentType(
            MasterRequest request, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        String code = normalizeCode(request.code());
        return transactionCallback.executeInTenant(tenantId, () -> {
            if (establishmentTypeRepository.existsActiveCode(code)) {
                throw new BusinessException(HttpStatus.CONFLICT,
                        "DUPLICATE_ESTABLISHMENT_TYPE",
                        "An establishment type with this code already exists");
            }
            EstablishmentType type = new EstablishmentType(
                    tenantId, code, normalizeName(request.name()),
                    normalizeOptional(request.description()), actorId);
            if (request.active() != null && !request.active()) {
                type.changeActive(false, actorId);
            }
            establishmentTypeRepository.saveAndFlush(type);
            auditService.record("ESTABLISHMENT_TYPE_CREATED", "ESTABLISHMENT_TYPE",
                    type.getEstablishmentTypeId(), Map.of("code", code));
            return toResponse(type);
        });
    }

    public EstablishmentTypeResponse updateEstablishmentType(
            UUID typeId, MasterRequest request, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        String code = normalizeCode(request.code());
        return transactionCallback.executeInTenant(tenantId, () -> {
            EstablishmentType type = establishmentTypeRepository.findActiveById(typeId)
                    .orElseThrow(() -> notFound("Establishment type"));
            if (establishmentTypeRepository.existsActiveCodeExcluding(code, typeId)) {
                throw new BusinessException(HttpStatus.CONFLICT,
                        "DUPLICATE_ESTABLISHMENT_TYPE",
                        "An establishment type with this code already exists");
            }
            boolean active = request.active() == null ? type.isActive() : request.active();
            type.update(code, normalizeName(request.name()),
                    normalizeOptional(request.description()), active, actorId);
            establishmentTypeRepository.saveAndFlush(type);
            auditService.record("ESTABLISHMENT_TYPE_UPDATED", "ESTABLISHMENT_TYPE",
                    type.getEstablishmentTypeId(), Map.of("code", code));
            return toResponse(type);
        });
    }

    private static EmployeeCategoryResponse toResponse(EmployeeCategory category) {
        return new EmployeeCategoryResponse(
                category.getEmployeeCategoryId(),
                category.getCategoryCode(),
                category.getCategoryName(),
                category.getDescription(),
                category.isDefault(),
                category.isActive(),
                category.getCreatedAt(),
                category.getUpdatedAt());
    }

    private static EstablishmentTypeResponse toResponse(EstablishmentType type) {
        return new EstablishmentTypeResponse(
                type.getEstablishmentTypeId(),
                type.getTypeCode(),
                type.getTypeName(),
                type.getDescription(),
                type.isActive(),
                type.getCreatedAt(),
                type.getUpdatedAt());
    }

    private static BusinessException notFound(String label) {
        return new BusinessException(HttpStatus.NOT_FOUND, "NOT_FOUND",
                label + " was not found");
    }

    private String normalizeCode(String value) {
        if (value == null || value.isBlank()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
                    "Code is required");
        }
        return value.trim().toUpperCase(Locale.ROOT);
    }

    private String normalizeName(String value) {
        if (value == null || value.isBlank()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
                    "Name is required");
        }
        return value.trim();
    }

    private String normalizeOptional(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }
}
