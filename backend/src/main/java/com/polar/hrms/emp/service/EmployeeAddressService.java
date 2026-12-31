package com.polar.hrms.emp.service;

import com.polar.hrms.common.audit.AuditActor;
import com.polar.hrms.emp.dto.EmployeeAddressRequest;
import com.polar.hrms.emp.dto.EmployeeAddressResponse;
import com.polar.hrms.emp.entity.Employee;
import com.polar.hrms.emp.entity.EmployeeAddress;
import com.polar.hrms.emp.mapper.EmpMapper;
import com.polar.hrms.emp.repository.EmployeeAddressRepository;
import com.polar.hrms.emp.repository.EmployeeRepository;
import com.polar.hrms.emp.validation.EmpValidation;
import com.polar.hrms.org.validation.OrgValidation;
import com.polar.hrms.security.AuthenticatedUser;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.UUID;

@Service
public class EmployeeAddressService {

    private final EmployeeRepository employeeRepository;
    private final EmployeeAddressRepository addressRepository;
    private final EmployeeAccessGuard accessGuard;
    private final TenantAwareTransactionCallback transactionCallback;
    private final AuditActor auditActor;

    public EmployeeAddressService(
            EmployeeRepository employeeRepository,
            EmployeeAddressRepository addressRepository,
            EmployeeAccessGuard accessGuard,
            TenantAwareTransactionCallback transactionCallback,
            AuditActor auditActor) {
        this.employeeRepository = employeeRepository;
        this.addressRepository = addressRepository;
        this.accessGuard = accessGuard;
        this.transactionCallback = transactionCallback;
        this.auditActor = auditActor;
    }

    public List<EmployeeAddressResponse> list(UUID employeeId, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        return transactionCallback.executeInTenant(tenantId, () -> {
            Employee employee = loadEmployee(employeeId);
            accessGuard.requireReadable(employee, principal);
            return addressRepository.findActiveByEmployeeId(employeeId).stream()
                    .map(EmpMapper::toResponse)
                    .toList();
        });
    }

    public EmployeeAddressResponse create(
            UUID employeeId, EmployeeAddressRequest request, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        String addressType = EmpValidation.normalizeAddressType(request.addressType());

        return transactionCallback.executeInTenant(tenantId, () -> {
            loadEmployee(employeeId);
            if (addressRepository.existsActiveByEmployeeAndType(employeeId, addressType)) {
                throw OrgValidation.validationError(
                        "An address of type " + addressType + " already exists for this employee");
            }
            EmployeeAddress address = new EmployeeAddress(
                    tenantId,
                    employeeId,
                    addressType,
                    EmpValidation.normalizeName(request.addressLine1()),
                    EmpValidation.normalizeOptional(request.addressLine2()),
                    EmpValidation.normalizeName(request.city()),
                    EmpValidation.normalizeName(request.state()),
                    EmpValidation.normalizeOptional(request.pinCode()),
                    EmpValidation.normalizeCountry(request.country()),
                    actorId);
            addressRepository.saveAndFlush(address);
            return EmpMapper.toResponse(address);
        });
    }

    public EmployeeAddressResponse update(
            UUID employeeId,
            UUID addressId,
            EmployeeAddressRequest request,
            AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        String addressType = EmpValidation.normalizeAddressType(request.addressType());

        return transactionCallback.executeInTenant(tenantId, () -> {
            loadEmployee(employeeId);
            EmployeeAddress address = loadAddress(employeeId, addressId);
            if (addressRepository.existsActiveByEmployeeAndTypeExcluding(
                    employeeId, addressType, addressId)) {
                throw OrgValidation.validationError(
                        "An address of type " + addressType + " already exists for this employee");
            }
            address.update(
                    addressType,
                    EmpValidation.normalizeName(request.addressLine1()),
                    EmpValidation.normalizeOptional(request.addressLine2()),
                    EmpValidation.normalizeName(request.city()),
                    EmpValidation.normalizeName(request.state()),
                    EmpValidation.normalizeOptional(request.pinCode()),
                    EmpValidation.normalizeCountry(request.country()),
                    actorId);
            addressRepository.saveAndFlush(address);
            return EmpMapper.toResponse(address);
        });
    }

    public void delete(UUID employeeId, UUID addressId, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();

        transactionCallback.executeInTenant(tenantId, () -> {
            loadEmployee(employeeId);
            EmployeeAddress address = loadAddress(employeeId, addressId);
            address.softDelete(actorId);
            addressRepository.saveAndFlush(address);
            return null;
        });
    }

    private Employee loadEmployee(UUID employeeId) {
        return employeeRepository.findActiveById(employeeId)
                .orElseThrow(() -> OrgValidation.notFound("Employee"));
    }

    private EmployeeAddress loadAddress(UUID employeeId, UUID addressId) {
        EmployeeAddress address = addressRepository.findActiveById(addressId)
                .orElseThrow(() -> OrgValidation.notFound("Employee address"));
        if (!address.getEmployeeId().equals(employeeId)) {
            throw OrgValidation.notFound("Employee address");
        }
        return address;
    }
}
