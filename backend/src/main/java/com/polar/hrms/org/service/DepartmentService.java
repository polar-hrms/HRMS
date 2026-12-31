package com.polar.hrms.org.service;

import com.polar.hrms.audit.service.AuditService;
import com.polar.hrms.common.audit.AuditActor;
import com.polar.hrms.common.dto.PageResponse;
import com.polar.hrms.org.dto.DepartmentRequest;
import com.polar.hrms.org.dto.DepartmentResponse;
import com.polar.hrms.org.dto.OrgStatusUpdateRequest;
import com.polar.hrms.org.entity.Department;
import com.polar.hrms.org.mapper.OrgMapper;
import com.polar.hrms.org.repository.DepartmentRepository;
import com.polar.hrms.org.validation.OrgValidation;
import com.polar.hrms.security.AuthenticatedUser;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

@Service
public class DepartmentService {

    private static final int MAX_HIERARCHY_DEPTH = 50;

    private final DepartmentRepository departmentRepository;
    private final OrgReferenceGuard referenceGuard;
    private final TenantAwareTransactionCallback transactionCallback;
    private final AuditActor auditActor;
    private final AuditService auditService;

    public DepartmentService(
            DepartmentRepository departmentRepository,
            OrgReferenceGuard referenceGuard,
            TenantAwareTransactionCallback transactionCallback,
            AuditActor auditActor,
            AuditService auditService) {
        this.departmentRepository = departmentRepository;
        this.referenceGuard = referenceGuard;
        this.transactionCallback = transactionCallback;
        this.auditActor = auditActor;
        this.auditService = auditService;
    }

    public PageResponse<DepartmentResponse> list(
            AuthenticatedUser principal, String q, Pageable pageable) {
        UUID tenantId = auditActor.requireTenantId(principal);
        String pattern = searchPattern(q);
        return transactionCallback.executeInTenant(tenantId, () -> {
            Page<Department> page = departmentRepository.search(pattern, pageable);
            Map<UUID, String> names = departmentNames();
            return PageResponse.from(page.map(department -> OrgMapper.toResponse(
                    department, names.get(department.getParentDepartmentId()))));
        });
    }

    public DepartmentResponse get(UUID departmentId, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        return transactionCallback.executeInTenant(tenantId, () -> {
            Department department = loadActive(departmentId);
            return OrgMapper.toResponse(department, parentName(department.getParentDepartmentId()));
        });
    }

    public DepartmentResponse create(DepartmentRequest request, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        String code = OrgValidation.normalizeCode(request.departmentCode());

        return transactionCallback.executeInTenant(tenantId, () -> {
            OrgValidation.requireAvailableCode(
                    departmentRepository.existsActiveCode(code), "Department");
            if (request.parentDepartmentId() != null) {
                loadActive(request.parentDepartmentId());
            }

            Department department = new Department(
                    tenantId,
                    code,
                    OrgValidation.normalizeName(request.departmentName()),
                    request.parentDepartmentId(),
                    OrgValidation.normalizeOptional(request.description()),
                    actorId);
            departmentRepository.saveAndFlush(department);
            auditService.record("ORG_DEPARTMENT_CREATED", "DEPARTMENT",
                    department.getDepartmentId(),
                    Map.of("departmentCode", department.getDepartmentCode()));
            return OrgMapper.toResponse(department, parentName(department.getParentDepartmentId()));
        });
    }

    public DepartmentResponse update(
            UUID departmentId, DepartmentRequest request, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        String code = OrgValidation.normalizeCode(request.departmentCode());

        return transactionCallback.executeInTenant(tenantId, () -> {
            Department department = loadActive(departmentId);
            OrgValidation.requireAvailableCode(
                    departmentRepository.existsActiveCodeExcluding(code, departmentId),
                    "Department");
            validateParent(departmentId, request.parentDepartmentId());

            department.update(
                    code,
                    OrgValidation.normalizeName(request.departmentName()),
                    request.parentDepartmentId(),
                    OrgValidation.normalizeOptional(request.description()),
                    actorId);
            departmentRepository.saveAndFlush(department);
            auditService.record("ORG_DEPARTMENT_UPDATED", "DEPARTMENT",
                    department.getDepartmentId(),
                    Map.of("departmentCode", department.getDepartmentCode()));
            return OrgMapper.toResponse(department, parentName(department.getParentDepartmentId()));
        });
    }

    public DepartmentResponse updateStatus(
            UUID departmentId, OrgStatusUpdateRequest request, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        boolean active = "ACTIVE".equals(request.status());

        return transactionCallback.executeInTenant(tenantId, () -> {
            Department department = loadActive(departmentId);
            department.changeActive(active, actorId);
            departmentRepository.saveAndFlush(department);
            auditService.record("ORG_DEPARTMENT_UPDATED", "DEPARTMENT",
                    department.getDepartmentId(), Map.of("active", active));
            return OrgMapper.toResponse(department, parentName(department.getParentDepartmentId()));
        });
    }

    public void delete(UUID departmentId, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();

        transactionCallback.executeInTenant(tenantId, () -> {
            Department department = loadActive(departmentId);
            if (departmentRepository.hasActiveChildren(departmentId)) {
                throw OrgValidation.validationError(
                        "Department has active child departments and cannot be deleted");
            }
            referenceGuard.assertNoActiveEmployeesForDepartment(tenantId, departmentId);
            department.softDelete(actorId);
            departmentRepository.saveAndFlush(department);
            auditService.record("ORG_DEPARTMENT_DELETED", "DEPARTMENT",
                    department.getDepartmentId(),
                    Map.of("departmentCode", department.getDepartmentCode()));
            return null;
        });
    }

    private void validateParent(UUID departmentId, UUID parentDepartmentId) {
        if (parentDepartmentId == null) {
            return;
        }
        if (parentDepartmentId.equals(departmentId)) {
            throw OrgValidation.validationError("A department cannot be its own parent");
        }
        Department cursor = loadActive(parentDepartmentId);
        int depth = 0;
        while (cursor != null) {
            if (++depth > MAX_HIERARCHY_DEPTH) {
                throw OrgValidation.validationError(
                        "Department hierarchy exceeds the maximum supported depth");
            }
            if (cursor.getDepartmentId().equals(departmentId)) {
                throw OrgValidation.validationError(
                        "Department hierarchy cannot contain a cycle");
            }
            UUID next = cursor.getParentDepartmentId();
            cursor = next == null ? null : departmentRepository.findActiveById(next).orElse(null);
        }
    }

    private Department loadActive(UUID departmentId) {
        return departmentRepository.findActiveById(departmentId)
                .orElseThrow(() -> OrgValidation.notFound("Department"));
    }

    private String parentName(UUID parentDepartmentId) {
        if (parentDepartmentId == null) {
            return null;
        }
        return departmentRepository.findActiveById(parentDepartmentId)
                .map(Department::getDepartmentName)
                .orElse(null);
    }

    private Map<UUID, String> departmentNames() {
        Map<UUID, String> names = new HashMap<>();
        for (Department department : departmentRepository.findAllActive()) {
            names.put(department.getDepartmentId(), department.getDepartmentName());
        }
        return names;
    }

    private String searchPattern(String q) {
        String normalized = OrgValidation.normalizeOptional(q);
        return normalized == null ? null : "%" + normalized.toLowerCase() + "%";
    }
}
