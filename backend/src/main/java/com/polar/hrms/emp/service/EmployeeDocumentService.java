package com.polar.hrms.emp.service;

import com.polar.hrms.audit.service.AuditService;
import com.polar.hrms.common.audit.AuditActor;
import com.polar.hrms.emp.dto.EmployeeDocumentRequest;
import com.polar.hrms.emp.dto.EmployeeDocumentResponse;
import com.polar.hrms.emp.entity.Employee;
import com.polar.hrms.emp.entity.EmployeeDocument;
import com.polar.hrms.emp.mapper.EmpMapper;
import com.polar.hrms.emp.repository.EmployeeDocumentRepository;
import com.polar.hrms.emp.repository.EmployeeRepository;
import com.polar.hrms.emp.validation.EmpValidation;
import com.polar.hrms.org.validation.OrgValidation;
import com.polar.hrms.platform.entity.SysDocumentCategory;
import com.polar.hrms.platform.repository.SysDocumentCategoryRepository;
import com.polar.hrms.security.AuthenticatedUser;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class EmployeeDocumentService {

    private final EmployeeRepository employeeRepository;
    private final EmployeeDocumentRepository documentRepository;
    private final EmployeeAccessGuard accessGuard;
    private final TenantAwareTransactionCallback transactionCallback;
    private final AuditActor auditActor;
    private final SysDocumentCategoryRepository categoryRepository;
    private final AuditService auditService;
    private final EmployeeDocumentFileService documentFileService;

    public EmployeeDocumentService(
            EmployeeRepository employeeRepository,
            EmployeeDocumentRepository documentRepository,
            EmployeeAccessGuard accessGuard,
            TenantAwareTransactionCallback transactionCallback,
            AuditActor auditActor,
            SysDocumentCategoryRepository categoryRepository,
            AuditService auditService,
            EmployeeDocumentFileService documentFileService) {
        this.employeeRepository = employeeRepository;
        this.documentRepository = documentRepository;
        this.accessGuard = accessGuard;
        this.transactionCallback = transactionCallback;
        this.auditActor = auditActor;
        this.categoryRepository = categoryRepository;
        this.auditService = auditService;
        this.documentFileService = documentFileService;
    }

    public List<EmployeeDocumentResponse> list(UUID employeeId, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        return transactionCallback.executeInTenant(tenantId, () -> {
            Employee employee = loadEmployee(employeeId);
            accessGuard.requireReadable(employee, principal);
            List<EmployeeDocument> documents = documentRepository.findActiveByEmployeeId(employeeId);
            java.util.Set<UUID> categoryIds = documents.stream()
                    .map(EmployeeDocument::getDocumentCategoryId)
                    .filter(java.util.Objects::nonNull)
                    .collect(java.util.stream.Collectors.toSet());
            java.util.Map<UUID, SysDocumentCategory> categories = categoryIds.isEmpty()
                    ? java.util.Map.of()
                    : categoryRepository.findAllById(categoryIds).stream()
                            .collect(java.util.stream.Collectors.toMap(
                                    SysDocumentCategory::getDocumentCategoryId,
                                    category -> category));
            java.util.Map<UUID, com.polar.hrms.emp.dto.EmployeeDocumentFileResponse> files =
                    documentFileService.activeFilesByDocument(
                            tenantId,
                            employeeId,
                            documents.stream().map(EmployeeDocument::getEmployeeDocumentId).toList());
            return documents.stream()
                    .map(document -> toResponse(
                            document,
                            categories,
                            files.get(document.getEmployeeDocumentId())))
                    .toList();
        });
    }

    public EmployeeDocumentResponse create(
            UUID employeeId, EmployeeDocumentRequest request, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        validateDates(request.issuedDate(), request.expiryDate());

        return transactionCallback.executeInTenant(tenantId, () -> {
            loadEmployee(employeeId);
            SysDocumentCategory category = resolveCategory(request.documentCategoryId());
            EmployeeDocument document = new EmployeeDocument(
                    tenantId,
                    employeeId,
                    resolveDocumentType(request.documentType(), category),
                    request.documentCategoryId(),
                    EmpValidation.normalizeName(request.documentName()),
                    EmpValidation.normalizeName(request.documentUrl()),
                    request.issuedDate(),
                    request.expiryDate(),
                    actorId);
            documentRepository.saveAndFlush(document);
            auditService.record("EMPLOYEE_DOCUMENT_CREATED", "EMPLOYEE_DOCUMENT",
                    document.getEmployeeDocumentId(), documentAuditMetadata(document));
            return toResponse(document, category, null);
        });
    }

    public EmployeeDocumentResponse update(
            UUID employeeId,
            UUID documentId,
            EmployeeDocumentRequest request,
            AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        validateDates(request.issuedDate(), request.expiryDate());

        return transactionCallback.executeInTenant(tenantId, () -> {
            loadEmployee(employeeId);
            EmployeeDocument document = loadDocument(employeeId, documentId);
            SysDocumentCategory category = resolveCategory(request.documentCategoryId());
            document.update(
                    resolveDocumentType(request.documentType(), category),
                    request.documentCategoryId(),
                    EmpValidation.normalizeName(request.documentName()),
                    EmpValidation.normalizeName(request.documentUrl()),
                    request.issuedDate(),
                    request.expiryDate(),
                    actorId);
            documentRepository.saveAndFlush(document);
            auditService.record("EMPLOYEE_DOCUMENT_UPDATED", "EMPLOYEE_DOCUMENT",
                    document.getEmployeeDocumentId(), documentAuditMetadata(document));
            return toResponse(document, category, documentFileService.findForDocument(
                    tenantId, employeeId, document.getEmployeeDocumentId()));
        });
    }

    public void delete(UUID employeeId, UUID documentId, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();

        transactionCallback.executeInTenant(tenantId, () -> {
            loadEmployee(employeeId);
            EmployeeDocument document = loadDocument(employeeId, documentId);
            document.softDelete(actorId);
            documentRepository.saveAndFlush(document);
            auditService.record("EMPLOYEE_DOCUMENT_DELETED", "EMPLOYEE_DOCUMENT",
                    document.getEmployeeDocumentId(), documentAuditMetadata(document));
            return null;
        });
    }

    private Map<String, Object> documentAuditMetadata(EmployeeDocument document) {
        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("employeeId", document.getEmployeeId().toString());
        if (document.getDocumentType() != null) {
            metadata.put("documentType", document.getDocumentType());
        }
        if (document.getDocumentCategoryId() != null) {
            metadata.put("documentCategoryId", document.getDocumentCategoryId().toString());
        }
        return metadata;
    }

    private SysDocumentCategory resolveCategory(UUID categoryId) {
        if (categoryId == null) {
            return null;
        }
        return categoryRepository.findById(categoryId)
                .filter(category -> !category.isDeleted() && category.isActive())
                .orElseThrow(() -> OrgValidation.validationError(
                        "Document category does not exist in the global masters"));
    }

    private String resolveDocumentType(String requestedType, SysDocumentCategory category) {
        String type = EmpValidation.normalizeOptional(requestedType);
        if (type != null) {
            return type.length() <= 50 ? type : type.substring(0, 50);
        }
        if (category == null) {
            throw OrgValidation.validationError("Document type or category is required");
        }
        String name = category.getName();
        return name.length() <= 50 ? name : name.substring(0, 50);
    }

    private EmployeeDocumentResponse toResponse(
            EmployeeDocument document,
            SysDocumentCategory category,
            com.polar.hrms.emp.dto.EmployeeDocumentFileResponse file) {
        return EmpMapper.toResponse(
                document,
                category == null ? null : category.getCode(),
                category == null ? null : category.getName(),
                file);
    }

    private EmployeeDocumentResponse toResponse(
            EmployeeDocument document,
            java.util.Map<UUID, SysDocumentCategory> categories,
            com.polar.hrms.emp.dto.EmployeeDocumentFileResponse file) {
        UUID categoryId = document.getDocumentCategoryId();
        SysDocumentCategory category = categoryId == null ? null : categories.get(categoryId);
        return toResponse(document, category, file);
    }

    private void validateDates(LocalDate issuedDate, LocalDate expiryDate) {
        if (issuedDate != null && expiryDate != null && expiryDate.isBefore(issuedDate)) {
            throw OrgValidation.validationError(
                    "Document expiry date cannot be before the issued date");
        }
    }

    private Employee loadEmployee(UUID employeeId) {
        return employeeRepository.findActiveById(employeeId)
                .orElseThrow(() -> OrgValidation.notFound("Employee"));
    }

    private EmployeeDocument loadDocument(UUID employeeId, UUID documentId) {
        EmployeeDocument document = documentRepository.findActiveById(documentId)
                .orElseThrow(() -> OrgValidation.notFound("Employee document"));
        if (!document.getEmployeeId().equals(employeeId)) {
            throw OrgValidation.notFound("Employee document");
        }
        return document;
    }
}
