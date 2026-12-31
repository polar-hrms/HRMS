package com.polar.hrms.emp.service;

import com.polar.hrms.common.audit.AuditActor;
import com.polar.hrms.emp.dto.EmployeeContactRequest;
import com.polar.hrms.emp.dto.EmployeeContactResponse;
import com.polar.hrms.emp.entity.Employee;
import com.polar.hrms.emp.entity.EmployeeContact;
import com.polar.hrms.emp.mapper.EmpMapper;
import com.polar.hrms.emp.repository.EmployeeContactRepository;
import com.polar.hrms.emp.repository.EmployeeRepository;
import com.polar.hrms.emp.validation.EmpValidation;
import com.polar.hrms.org.validation.OrgValidation;
import com.polar.hrms.security.AuthenticatedUser;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.UUID;

@Service
public class EmployeeContactService {

    private final EmployeeRepository employeeRepository;
    private final EmployeeContactRepository contactRepository;
    private final EmployeeAccessGuard accessGuard;
    private final TenantAwareTransactionCallback transactionCallback;
    private final AuditActor auditActor;

    public EmployeeContactService(
            EmployeeRepository employeeRepository,
            EmployeeContactRepository contactRepository,
            EmployeeAccessGuard accessGuard,
            TenantAwareTransactionCallback transactionCallback,
            AuditActor auditActor) {
        this.employeeRepository = employeeRepository;
        this.contactRepository = contactRepository;
        this.accessGuard = accessGuard;
        this.transactionCallback = transactionCallback;
        this.auditActor = auditActor;
    }

    public List<EmployeeContactResponse> list(UUID employeeId, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        return transactionCallback.executeInTenant(tenantId, () -> {
            Employee employee = loadEmployee(employeeId);
            accessGuard.requireReadable(employee, principal);
            return contactRepository.findActiveByEmployeeId(employeeId).stream()
                    .map(EmpMapper::toResponse)
                    .toList();
        });
    }

    public EmployeeContactResponse create(
            UUID employeeId, EmployeeContactRequest request, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        String contactType = EmpValidation.normalizeContactType(request.contactType());
        validateContact(contactType, request);

        return transactionCallback.executeInTenant(tenantId, () -> {
            loadEmployee(employeeId);
            EmployeeContact contact = new EmployeeContact(
                    tenantId,
                    employeeId,
                    contactType,
                    EmpValidation.normalizeName(request.contactValue()),
                    EmpValidation.normalizeOptional(request.contactName()),
                    EmpValidation.normalizeOptional(request.relationship()),
                    actorId);
            contactRepository.saveAndFlush(contact);
            return EmpMapper.toResponse(contact);
        });
    }

    public EmployeeContactResponse update(
            UUID employeeId,
            UUID contactId,
            EmployeeContactRequest request,
            AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        String contactType = EmpValidation.normalizeContactType(request.contactType());
        validateContact(contactType, request);

        return transactionCallback.executeInTenant(tenantId, () -> {
            loadEmployee(employeeId);
            EmployeeContact contact = loadContact(employeeId, contactId);
            contact.update(
                    contactType,
                    EmpValidation.normalizeName(request.contactValue()),
                    EmpValidation.normalizeOptional(request.contactName()),
                    EmpValidation.normalizeOptional(request.relationship()),
                    actorId);
            contactRepository.saveAndFlush(contact);
            return EmpMapper.toResponse(contact);
        });
    }

    public void delete(UUID employeeId, UUID contactId, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();

        transactionCallback.executeInTenant(tenantId, () -> {
            loadEmployee(employeeId);
            EmployeeContact contact = loadContact(employeeId, contactId);
            contact.softDelete(actorId);
            contactRepository.saveAndFlush(contact);
            return null;
        });
    }

    private void validateContact(String contactType, EmployeeContactRequest request) {
        if (EmployeeContact.TYPE_PERSONAL_EMAIL.equals(contactType)
                && !request.contactValue().matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")) {
            throw OrgValidation.validationError(
                    "A personal email contact must contain a valid email address");
        }
        if (EmployeeContact.TYPE_EMERGENCY.equals(contactType)
                && (request.contactName() == null || request.contactName().isBlank())) {
            throw OrgValidation.validationError(
                    "An emergency contact requires a contact name");
        }
    }

    private Employee loadEmployee(UUID employeeId) {
        return employeeRepository.findActiveById(employeeId)
                .orElseThrow(() -> OrgValidation.notFound("Employee"));
    }

    private EmployeeContact loadContact(UUID employeeId, UUID contactId) {
        EmployeeContact contact = contactRepository.findActiveById(contactId)
                .orElseThrow(() -> OrgValidation.notFound("Employee contact"));
        if (!contact.getEmployeeId().equals(employeeId)) {
            throw OrgValidation.notFound("Employee contact");
        }
        return contact;
    }
}
