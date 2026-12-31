package com.polar.hrms.emp.service;

import com.polar.hrms.audit.service.AuditService;
import com.polar.hrms.common.audit.AuditActor;
import com.polar.hrms.emp.dto.EmpProfileDtos.StatutoryIdRequest;
import com.polar.hrms.emp.dto.EmpProfileDtos.StatutoryIdResponse;
import com.polar.hrms.emp.entity.Employee;
import com.polar.hrms.emp.entity.EmployeeStatutoryId;
import com.polar.hrms.emp.repository.EmployeeRepository;
import com.polar.hrms.emp.repository.EmployeeStatutoryIdRepository;
import com.polar.hrms.exception.BusinessException;
import com.polar.hrms.org.validation.OrgValidation;
import com.polar.hrms.privacy.service.PrivacyService;
import com.polar.hrms.security.AuthenticatedUser;
import com.polar.hrms.security.AuthorityChecker;
import com.polar.hrms.security.encryption.EncryptionService;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Field-level security for statutory identifiers.
 *
 * <p>Responses always carry only the masked value; plaintext is never returned
 * to the frontend, even to a caller holding {@code EMPLOYEE_STATUTORY_READ}.
 * A caller with that permission viewing the list writes a
 * {@code STATUTORY_ID_VIEWED} audit event. Plaintext is never logged and never
 * stored.</p>
 */
@Service
public class EmployeeStatutoryIdService {

    private static final Set<String> ID_TYPES =
            Set.of("PAN", "AADHAAR", "UAN", "PASSPORT", "DRIVING_LICENSE", "VOTER_ID");

    private final EmployeeStatutoryIdRepository statutoryIdRepository;
    private final EmployeeRepository employeeRepository;
    private final EmployeeAccessGuard accessGuard;
    private final EncryptionService encryptionService;
    private final AuthorityChecker authorityChecker;
    private final TenantAwareTransactionCallback transactionCallback;
    private final AuditActor auditActor;
    private final AuditService auditService;
    private final PrivacyService privacyService;

    public EmployeeStatutoryIdService(EmployeeStatutoryIdRepository statutoryIdRepository,
                                      EmployeeRepository employeeRepository,
                                      EmployeeAccessGuard accessGuard,
                                      EncryptionService encryptionService,
                                      AuthorityChecker authorityChecker,
                                      TenantAwareTransactionCallback transactionCallback,
                                      AuditActor auditActor,
                                      AuditService auditService,
                                      PrivacyService privacyService) {
        this.statutoryIdRepository = statutoryIdRepository;
        this.employeeRepository = employeeRepository;
        this.accessGuard = accessGuard;
        this.encryptionService = encryptionService;
        this.authorityChecker = authorityChecker;
        this.transactionCallback = transactionCallback;
        this.auditActor = auditActor;
        this.auditService = auditService;
        this.privacyService = privacyService;
    }

    public List<StatutoryIdResponse> list(UUID employeeId, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        boolean canReveal = authorityChecker.has("EMPLOYEE_STATUTORY_READ");
        return transactionCallback.executeInTenant(tenantId, () -> {
            requireOptionalConsent(tenantId, loadReadable(employeeId, principal));
            List<EmployeeStatutoryId> records =
                    statutoryIdRepository.findActiveByEmployee(employeeId);
            if (canReveal) {
                for (EmployeeStatutoryId record : records) {
                    auditService.record("STATUTORY_ID_VIEWED", "EMPLOYEE_STATUTORY_ID",
                            record.getStatutoryIdId(),
                            Map.of("employeeId", employeeId.toString(),
                                    "idType", record.getIdType(),
                                    "maskedValue", record.getMaskedValue()));
                }
            }
            return records.stream().map(this::toResponse).toList();
        });
    }

    public StatutoryIdResponse create(UUID employeeId, StatutoryIdRequest request,
                                      AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        String idType = normalizeIdType(request.idType());
        String value = validateValue(idType, request.idValue());
        return transactionCallback.executeInTenant(tenantId, () -> {
            requireOptionalConsent(tenantId, loadReadable(employeeId, principal));
            statutoryIdRepository.findActiveByType(employeeId, idType)
                    .ifPresent(existing -> {
                        throw new BusinessException(HttpStatus.CONFLICT,
                                "STATUTORY_ID_ALREADY_EXISTS",
                                "A " + idType + " record already exists for this employee");
                    });
            EmployeeStatutoryId record = new EmployeeStatutoryId(tenantId, employeeId, idType,
                    encryptionService.encrypt(tenantId, value),
                    EncryptionService.mask(value),
                    normalizeSource(request.source()), actorId);
            statutoryIdRepository.saveAndFlush(record);
            auditService.record("STATUTORY_ID_CREATED", "EMPLOYEE_STATUTORY_ID",
                    record.getStatutoryIdId(),
                    Map.of("employeeId", employeeId.toString(), "idType", idType,
                            "maskedValue", record.getMaskedValue()));
            return toResponse(record);
        });
    }

    public StatutoryIdResponse update(UUID employeeId, UUID statutoryIdId,
                                      StatutoryIdRequest request,
                                      AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        return transactionCallback.executeInTenant(tenantId, () -> {
            requireOptionalConsent(tenantId, loadReadable(employeeId, principal));
            EmployeeStatutoryId record = statutoryIdRepository
                    .findActiveById(statutoryIdId, employeeId)
                    .orElseThrow(() -> OrgValidation.notFound("Statutory identifier"));
            String idType = normalizeIdType(
                    request.idType() == null ? record.getIdType() : request.idType());
            if (!idType.equals(record.getIdType())) {
                throw OrgValidation.validationError("The identifier type cannot be changed");
            }
            String value = validateValue(idType, request.idValue());
            record.updateValue(encryptionService.encrypt(tenantId, value),
                    EncryptionService.mask(value), normalizeSource(request.source()), actorId);
            statutoryIdRepository.saveAndFlush(record);
            auditService.record("STATUTORY_ID_UPDATED", "EMPLOYEE_STATUTORY_ID",
                    record.getStatutoryIdId(),
                    Map.of("employeeId", employeeId.toString(), "idType", idType,
                            "maskedValue", record.getMaskedValue()));
            return toResponse(record);
        });
    }

    public StatutoryIdResponse verify(UUID employeeId, UUID statutoryIdId,
                                      AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        return transactionCallback.executeInTenant(tenantId, () -> {
            requireOptionalConsent(tenantId, loadReadable(employeeId, principal));
            EmployeeStatutoryId record = statutoryIdRepository
                    .findActiveById(statutoryIdId, employeeId)
                    .orElseThrow(() -> OrgValidation.notFound("Statutory identifier"));
            record.verify(actorId);
            statutoryIdRepository.saveAndFlush(record);
            auditService.record("STATUTORY_ID_VERIFIED", "EMPLOYEE_STATUTORY_ID",
                    record.getStatutoryIdId(),
                    Map.of("employeeId", employeeId.toString(),
                            "idType", record.getIdType()));
            return toResponse(record);
        });
    }

    public void delete(UUID employeeId, UUID statutoryIdId, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        transactionCallback.executeInTenant(tenantId, () -> {
            requireOptionalConsent(tenantId, loadReadable(employeeId, principal));
            EmployeeStatutoryId record = statutoryIdRepository
                    .findActiveById(statutoryIdId, employeeId)
                    .orElseThrow(() -> OrgValidation.notFound("Statutory identifier"));
            record.softDelete(actorId);
            statutoryIdRepository.saveAndFlush(record);
            auditService.record("STATUTORY_ID_DELETED", "EMPLOYEE_STATUTORY_ID",
                    record.getStatutoryIdId(),
                    Map.of("employeeId", employeeId.toString(),
                            "idType", record.getIdType()));
            return null;
        });
    }

    private Employee loadReadable(UUID employeeId, AuthenticatedUser principal) {
        Employee employee = employeeRepository.findActiveById(employeeId)
                .orElseThrow(() -> OrgValidation.notFound("Employee"));
        accessGuard.requireReadable(employee, principal);
        return employee;
    }

    private void requireOptionalConsent(UUID tenantId, Employee employee) {
        privacyService.requireOptionalProcessingAllowed(tenantId, employee.getTenantUserId());
    }

    private StatutoryIdResponse toResponse(EmployeeStatutoryId record) {
        return new StatutoryIdResponse(
                record.getStatutoryIdId(),
                record.getEmployeeId(),
                record.getIdType(),
                null,
                record.getMaskedValue(),
                false,
                record.getVerificationStatus(),
                record.getVerifiedAt(),
                record.getSource(),
                record.getCreatedAt(),
                record.getUpdatedAt());
    }

    private String normalizeIdType(String value) {
        String idType = value == null ? "" : value.trim().toUpperCase(Locale.ROOT);
        if (!ID_TYPES.contains(idType)) {
            throw OrgValidation.validationError("Unknown statutory identifier type");
        }
        return idType;
    }

    private String validateValue(String idType, String rawValue) {
        if (rawValue == null || rawValue.isBlank()) {
            throw OrgValidation.validationError("Identifier value is required");
        }
        String value = rawValue.trim().toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "");
        boolean valid = switch (idType) {
            case "PAN" -> value.matches("^[A-Z]{5}[0-9]{4}[A-Z]$");
            case "AADHAAR", "UAN" -> value.matches("^[0-9]{12}$");
            case "PASSPORT" -> value.matches("^[A-Z][0-9]{7}$");
            case "DRIVING_LICENSE" -> value.matches("^[A-Z0-9]{8,20}$");
            case "VOTER_ID" -> value.matches("^[A-Z]{3}[0-9]{7}$");
            default -> false;
        };
        if (!valid) {
            throw OrgValidation.validationError(
                    "The " + idType + " value does not match the expected format");
        }
        return value;
    }

    private String normalizeSource(String value) {
        String source = value == null || value.isBlank()
                ? "HR_VERIFIED" : value.trim().toUpperCase(Locale.ROOT);
        if (!"EMPLOYEE_UPLOAD".equals(source) && !"HR_VERIFIED".equals(source)) {
            throw OrgValidation.validationError(
                    "Source must be EMPLOYEE_UPLOAD or HR_VERIFIED");
        }
        return source;
    }
}
