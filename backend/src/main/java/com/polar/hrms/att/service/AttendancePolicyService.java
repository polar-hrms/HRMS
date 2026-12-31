package com.polar.hrms.att.service;

import com.polar.hrms.att.dto.AttendancePolicyRequest;
import com.polar.hrms.att.dto.AttendancePolicyResponse;
import com.polar.hrms.att.entity.AttendancePolicy;
import com.polar.hrms.att.mapper.AttendanceMapper;
import com.polar.hrms.att.repository.AttendancePolicyRepository;
import com.polar.hrms.att.validation.AttendanceValidation;
import com.polar.hrms.common.audit.AuditActor;
import com.polar.hrms.security.AuthenticatedUser;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.TreeSet;
import java.util.UUID;

@Service
public class AttendancePolicyService {

    private final AttendancePolicyRepository policyRepository;
    private final TenantAwareTransactionCallback transactionCallback;
    private final AuditActor auditActor;

    public AttendancePolicyService(
            AttendancePolicyRepository policyRepository,
            TenantAwareTransactionCallback transactionCallback,
            AuditActor auditActor) {
        this.policyRepository = policyRepository;
        this.transactionCallback = transactionCallback;
        this.auditActor = auditActor;
    }

    public AttendancePolicyResponse current(AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        return transactionCallback.executeInTenant(tenantId, () -> AttendanceMapper.toResponse(
                policyRepository.findActiveByTenantId(tenantId)
                        .orElseGet(() -> createDefaultForTenant(
                                tenantId, auditActor.requireActorId()))));
    }

    public AttendancePolicyResponse update(
            AttendancePolicyRequest request, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        List<Integer> weeklyOffDays = normalizeWeeklyOffDays(request.weeklyOffDays());
        if (request.fullDayMinimumMinutes() < request.halfDayMinimumMinutes()) {
            throw AttendanceValidation.validationError(
                    "Full-day minimum minutes must be greater than or equal to half-day minimum minutes");
        }
        if (request.standardStartTime().equals(request.standardEndTime())) {
            throw AttendanceValidation.validationError(
                    "Standard start time and end time must differ");
        }

        return transactionCallback.executeInTenant(tenantId, () -> {
            AttendancePolicy policy = policyRepository.findActiveByTenantId(tenantId)
                    .orElseGet(() -> createDefaultForTenant(tenantId, actorId));
            policy.update(
                    request.policyName().trim(),
                    request.standardStartTime(),
                    request.standardEndTime(),
                    request.gracePeriodMinutes(),
                    request.earlyDepartureGraceMinutes(),
                    request.halfDayMinimumMinutes(),
                    request.fullDayMinimumMinutes(),
                    weeklyOffDays,
                    request.maxRegularizationDaysBack(),
                    Boolean.TRUE.equals(request.compOffEnabled()),
                    request.compOffExpiryDays() == null
                            ? AttendancePolicy.DEFAULT_COMP_OFF_EXPIRY_DAYS
                            : request.compOffExpiryDays(),
                    request.compOffRequiresApproval() == null
                            || request.compOffRequiresApproval(),
                    request.compOffMinWorkedMinutes() == null
                            ? AttendancePolicy.DEFAULT_COMP_OFF_MIN_WORKED_MINUTES
                            : request.compOffMinWorkedMinutes(),
                    request.swapMaxPerMonth() == null
                            ? AttendancePolicy.DEFAULT_SWAP_MAX_PER_MONTH
                            : request.swapMaxPerMonth(),
                    request.swapMinNoticeHours() == null
                            ? AttendancePolicy.DEFAULT_SWAP_MIN_NOTICE_HOURS
                            : request.swapMinNoticeHours(),
                    request.description() == null ? null : request.description().trim(),
                    actorId);
            return AttendanceMapper.toResponse(policyRepository.saveAndFlush(policy));
        });
    }

    /**
     * Creates the tenant's default policy. Called by tenant registration inside
     * the provisioning transaction, so it deliberately does not open a
     * transaction or read the tenant setting itself. The V19 migration
     * backfills every pre-existing tenant with the same defaults.
     */
    public AttendancePolicy createDefaultForTenant(UUID tenantId, UUID actorId) {
        return policyRepository.findActiveByTenantId(tenantId)
                .orElseGet(() -> policyRepository.saveAndFlush(new AttendancePolicy(
                        tenantId, AttendancePolicy.DEFAULT_NAME, actorId)));
    }

    private List<Integer> normalizeWeeklyOffDays(List<Integer> values) {
        if (values == null || values.isEmpty()) {
            throw AttendanceValidation.validationError(
                    "At least one weekly-off day is required");
        }
        TreeSet<Integer> unique = new TreeSet<>();
        for (Integer value : values) {
            if (value == null || value < 1 || value > 7) {
                throw AttendanceValidation.validationError(
                        "Weekly-off days must use 1 (Monday) through 7 (Sunday)");
            }
            unique.add(value);
        }
        if (unique.size() > 7) {
            throw AttendanceValidation.validationError("Too many weekly-off days");
        }
        return List.copyOf(unique);
    }
}
