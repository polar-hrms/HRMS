package com.polar.hrms.emp.service;

import com.polar.hrms.audit.service.AuditService;
import com.polar.hrms.common.audit.AuditActor;
import com.polar.hrms.emp.dto.EmpProfileDtos.FamilyRequest;
import com.polar.hrms.emp.dto.EmpProfileDtos.FamilyResponse;
import com.polar.hrms.emp.entity.Employee;
import com.polar.hrms.emp.entity.EmployeeFamily;
import com.polar.hrms.emp.repository.EmployeeFamilyRepository;
import com.polar.hrms.emp.repository.EmployeeRepository;
import com.polar.hrms.org.validation.OrgValidation;
import com.polar.hrms.platform.repository.SysGenderRepository;
import com.polar.hrms.platform.repository.SysMaritalStatusRepository;
import com.polar.hrms.security.AuthenticatedUser;
import com.polar.hrms.security.encryption.EncryptionService;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
public class EmployeeFamilyService {

    private static final Set<String> RELATIONS = Set.of(
            "SPOUSE", "CHILD", "PARENT", "SIBLING", "DOMESTIC_PARTNER", "OTHER");
    private static final Set<String> ID_TYPES = Set.of("PAN", "AADHAAR", "PASSPORT");
    private static final Set<String> NOMINATION_KEYS = Set.of("pf", "gratuity", "lifeInsurance");

    private final EmployeeFamilyRepository familyRepository;
    private final EmployeeRepository employeeRepository;
    private final EmployeeAccessGuard accessGuard;
    private final EncryptionService encryptionService;
    private final TenantAwareTransactionCallback transactionCallback;
    private final AuditActor auditActor;
    private final AuditService auditService;
    private final SysGenderRepository genderRepository;
    private final SysMaritalStatusRepository maritalStatusRepository;

    public EmployeeFamilyService(EmployeeFamilyRepository familyRepository,
                                 EmployeeRepository employeeRepository,
                                 EmployeeAccessGuard accessGuard,
                                 EncryptionService encryptionService,
                                 TenantAwareTransactionCallback transactionCallback,
                                 AuditActor auditActor,
                                 AuditService auditService,
                                 SysGenderRepository genderRepository,
                                 SysMaritalStatusRepository maritalStatusRepository) {
        this.familyRepository = familyRepository;
        this.employeeRepository = employeeRepository;
        this.accessGuard = accessGuard;
        this.encryptionService = encryptionService;
        this.transactionCallback = transactionCallback;
        this.auditActor = auditActor;
        this.auditService = auditService;
        this.genderRepository = genderRepository;
        this.maritalStatusRepository = maritalStatusRepository;
    }

    public List<FamilyResponse> list(UUID employeeId, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        return transactionCallback.executeInTenant(tenantId, () -> {
            loadReadable(employeeId, principal);
            return familyRepository.findActiveByEmployee(employeeId).stream()
                    .map(this::toResponse).toList();
        });
    }

    public FamilyResponse create(UUID employeeId, FamilyRequest request,
                                 AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        String relation = normalizeRelation(request.relation());
        String idType = normalizeIdTypeOrNull(request.idType());
        String idValue = optional(request.idValue());
        if (idValue != null && idType == null) {
            throw OrgValidation.validationError("An id type is required with an id value");
        }
        if (idValue == null && idType != null) {
            throw OrgValidation.validationError("An id value is required with an id type");
        }
        validateIdValue(idType, idValue);
        validatePlatformReferences(request);
        Map<String, Object> nomination = nomination(request.nominationDetails());
        return transactionCallback.executeInTenant(tenantId, () -> {
            loadReadable(employeeId, principal);
            EmployeeFamily member = new EmployeeFamily(tenantId, employeeId, relation,
                    requireText(request.fullName(), "Full name"), request.dateOfBirth(),
                    request.genderId(), request.maritalStatusId(), request.nominee(),
                    request.dependent(), optional(request.contactNumber()),
                    idType,
                    idValue == null ? null : encryptionService.encrypt(tenantId, idValue),
                    idValue == null ? null : EncryptionService.mask(idValue),
                    nomination, actorId);
            familyRepository.saveAndFlush(member);
            auditService.record("EMPLOYEE_FAMILY_CREATED", "EMPLOYEE_FAMILY",
                    member.getFamilyMemberId(),
                    Map.of("employeeId", employeeId.toString(), "relation", relation));
            return toResponse(member);
        });
    }

    public FamilyResponse update(UUID employeeId, UUID familyMemberId, FamilyRequest request,
                                 AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        String relation = normalizeRelation(request.relation());
        String idType = normalizeIdTypeOrNull(request.idType());
        validateIdValue(idType, optional(request.idValue()));
        validatePlatformReferences(request);
        Map<String, Object> nomination = nomination(request.nominationDetails());
        return transactionCallback.executeInTenant(tenantId, () -> {
            loadReadable(employeeId, principal);
            EmployeeFamily member = familyRepository
                    .findActiveById(familyMemberId, employeeId)
                    .orElseThrow(() -> OrgValidation.notFound("Family member"));
            byte[] encrypted = member.getIdValueEncrypted();
            String masked = member.getMaskedValue();
            String idValue = optional(request.idValue());
            if (idValue != null) {
                encrypted = encryptionService.encrypt(tenantId, idValue);
                masked = EncryptionService.mask(idValue);
            } else if (idType == null) {
                encrypted = null;
                masked = null;
            }
            member.update(relation, requireText(request.fullName(), "Full name"),
                    request.dateOfBirth(), request.genderId(), request.maritalStatusId(),
                    request.nominee(), request.dependent(), optional(request.contactNumber()),
                    idType, encrypted, masked, nomination, actorId);
            familyRepository.saveAndFlush(member);
            auditService.record("EMPLOYEE_FAMILY_UPDATED", "EMPLOYEE_FAMILY",
                    member.getFamilyMemberId(),
                    Map.of("employeeId", employeeId.toString(), "relation", relation));
            return toResponse(member);
        });
    }

    public void delete(UUID employeeId, UUID familyMemberId, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        transactionCallback.executeInTenant(tenantId, () -> {
            loadReadable(employeeId, principal);
            EmployeeFamily member = familyRepository
                    .findActiveById(familyMemberId, employeeId)
                    .orElseThrow(() -> OrgValidation.notFound("Family member"));
            member.softDelete(actorId);
            familyRepository.saveAndFlush(member);
            auditService.record("EMPLOYEE_FAMILY_DELETED", "EMPLOYEE_FAMILY",
                    member.getFamilyMemberId(),
                    Map.of("employeeId", employeeId.toString()));
            return null;
        });
    }

    private void validatePlatformReferences(FamilyRequest request) {
        if (request.genderId() != null && genderRepository.findById(request.genderId())
                .filter(gender -> !gender.isDeleted() && gender.isActive()).isEmpty()) {
            throw OrgValidation.validationError("Gender does not exist in the global masters");
        }
        if (request.maritalStatusId() != null && maritalStatusRepository
                .findById(request.maritalStatusId())
                .filter(status -> !status.isDeleted() && status.isActive()).isEmpty()) {
            throw OrgValidation.validationError(
                    "Marital status does not exist in the global masters");
        }
    }

    private Employee loadReadable(UUID employeeId, AuthenticatedUser principal) {
        Employee employee = employeeRepository.findActiveById(employeeId)
                .orElseThrow(() -> OrgValidation.notFound("Employee"));
        accessGuard.requireReadable(employee, principal);
        return employee;
    }

    private FamilyResponse toResponse(EmployeeFamily member) {
        return new FamilyResponse(
                member.getFamilyMemberId(),
                member.getEmployeeId(),
                member.getRelation(),
                member.getFullName(),
                member.getDateOfBirth(),
                member.getGenderId(),
                member.getMaritalStatusId(),
                member.isNominee(),
                member.isDependent(),
                member.getContactNumber(),
                member.getIdType(),
                member.getMaskedValue(),
                member.getNominationDetails(),
                member.getVerificationStatus(),
                member.getCreatedAt(),
                member.getUpdatedAt());
    }

    private String normalizeRelation(String value) {
        String relation = value == null ? "" : value.trim().toUpperCase(Locale.ROOT);
        if (!RELATIONS.contains(relation)) {
            throw OrgValidation.validationError("Unknown family relation");
        }
        return relation;
    }

    private String normalizeIdTypeOrNull(String value) {
        String idType = optional(value);
        if (idType == null) {
            return null;
        }
        idType = idType.toUpperCase(Locale.ROOT);
        if (!ID_TYPES.contains(idType)) {
            throw OrgValidation.validationError("Family id type must be PAN, AADHAAR or PASSPORT");
        }
        return idType;
    }

    private void validateIdValue(String idType, String idValue) {
        if (idType == null || idValue == null) {
            return;
        }
        String normalized = idValue.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "");
        boolean valid = switch (idType) {
            case "PAN" -> normalized.matches("^[A-Z]{5}[0-9]{4}[A-Z]$");
            case "AADHAAR" -> normalized.matches("^[0-9]{12}$");
            case "PASSPORT" -> normalized.matches("^[A-Z][0-9]{7}$");
            default -> false;
        };
        if (!valid) {
            throw OrgValidation.validationError(
                    "The " + idType + " number does not match the expected format");
        }
    }

    private Map<String, Object> nomination(Map<String, Integer> details) {
        if (details == null || details.isEmpty()) {
            return null;
        }
        Map<String, Object> normalized = new LinkedHashMap<>();
        details.forEach((key, value) -> {
            if (!NOMINATION_KEYS.contains(key)) {
                throw OrgValidation.validationError(
                        "Unknown nomination benefit '" + key + "'");
            }
            if (value == null || value < 0 || value > 100) {
                throw OrgValidation.validationError(
                        "Nomination percentage must be between 0 and 100");
            }
            normalized.put(key, value);
        });
        return normalized;
    }

    private String requireText(String value, String label) {
        String normalized = optional(value);
        if (normalized == null) {
            throw OrgValidation.validationError(label + " is required");
        }
        return normalized;
    }

    private String optional(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
