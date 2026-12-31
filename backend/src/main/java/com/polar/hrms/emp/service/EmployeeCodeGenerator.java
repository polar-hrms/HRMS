package com.polar.hrms.emp.service;

import com.polar.hrms.exception.BusinessException;
import com.polar.hrms.org.entity.OrganizationProfile;
import com.polar.hrms.org.repository.OrganizationProfileRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * Generates tenant-scoped employee codes in the form {@code PREFIX-0001}.
 *
 * <p>The organization profile row is locked with {@code SELECT ... FOR UPDATE}
 * for the duration of the surrounding tenant transaction. That makes the
 * counter increment safe under concurrent employee creation. The partial
 * unique index on {@code (tenant_id, employee_code)} remains the authoritative
 * database guard.</p>
 */
@Component
public class EmployeeCodeGenerator {

    private final OrganizationProfileRepository organizationProfileRepository;

    public EmployeeCodeGenerator(OrganizationProfileRepository organizationProfileRepository) {
        this.organizationProfileRepository = organizationProfileRepository;
    }

    public String nextCode(UUID tenantId, UUID actorId) {
        OrganizationProfile profile = organizationProfileRepository
                .findActiveByTenantIdForUpdate(tenantId)
                .orElseGet(() -> organizationProfileRepository.saveAndFlush(
                        new OrganizationProfile(tenantId, null, actorId)));

        long sequence = profile.takeNextEmployeeCodeNumber(actorId);
        if (sequence < 1) {
            throw new BusinessException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "EMPLOYEE_CODE_GENERATION_FAILED",
                    "Employee code sequence is invalid");
        }
        organizationProfileRepository.saveAndFlush(profile);
        return profile.getEmployeeCodePrefix() + "-" + String.format("%04d", sequence);
    }
}
