package com.polar.hrms.lev.service;

import com.polar.hrms.audit.service.AuditService;
import com.polar.hrms.common.audit.AuditActor;
import com.polar.hrms.lev.dto.MaternityPaternityPolicyRequest;
import com.polar.hrms.lev.dto.MaternityPaternityPolicyResponse;
import com.polar.hrms.lev.entity.LeaveType;
import com.polar.hrms.lev.entity.MaternityPaternityPolicy;
import com.polar.hrms.lev.repository.LeaveTypeRepository;
import com.polar.hrms.lev.repository.MaternityPaternityPolicyRepository;
import com.polar.hrms.lev.validation.LeaveValidation;
import com.polar.hrms.security.AuthenticatedUser;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
public class MaternityPaternityPolicyService {

    private final MaternityPaternityPolicyRepository repository;
    private final LeaveTypeRepository typeRepository;
    private final TenantAwareTransactionCallback transactionCallback;
    private final AuditActor auditActor;
    private final AuditService auditService;

    public MaternityPaternityPolicyService(
            MaternityPaternityPolicyRepository repository,
            LeaveTypeRepository typeRepository,
            TenantAwareTransactionCallback transactionCallback,
            AuditActor auditActor,
            AuditService auditService) {
        this.repository = repository;
        this.typeRepository = typeRepository;
        this.transactionCallback = transactionCallback;
        this.auditActor = auditActor;
        this.auditService = auditService;
    }

    public List<MaternityPaternityPolicyResponse> list(AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        return transactionCallback.executeInTenant(tenantId, () -> {
            List<MaternityPaternityPolicy> policies = repository.findAllVisible();
            Map<UUID, LeaveType> types = types(
                    policies.stream().map(MaternityPaternityPolicy::getLeaveTypeId).toList());
            return policies.stream()
                    .map(policy -> toResponse(policy, types.get(policy.getLeaveTypeId())))
                    .toList();
        });
    }

    public MaternityPaternityPolicyResponse upsert(
            MaternityPaternityPolicyRequest request, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        validate(request);
        return transactionCallback.executeInTenant(tenantId, () -> {
            LeaveType type = typeRepository.findActiveById(request.leaveTypeId())
                    .orElseThrow(() -> LeaveValidation.notFound("Leave type"));
            MaternityPaternityPolicy policy = repository
                    .findActiveByLeaveType(type.getLeaveTypeId())
                    .orElseGet(() -> new MaternityPaternityPolicy(
                            tenantId,
                            type.getLeaveTypeId(),
                            request.maxWeeks(),
                            request.eligibilityMonths(),
                            request.salaryPercent(),
                            request.requiresMedicalCertificate() == null
                                    || request.requiresMedicalCertificate(),
                            request.preDeliveryWeeks(),
                            request.postDeliveryWeeks(),
                            actorId));
            policy.update(
                    request.maxWeeks(),
                    request.eligibilityMonths(),
                    request.salaryPercent(),
                    request.requiresMedicalCertificate() == null
                            || request.requiresMedicalCertificate(),
                    request.preDeliveryWeeks(),
                    request.postDeliveryWeeks(),
                    request.active() == null ? policy.isActive() : request.active(),
                    actorId);
            MaternityPaternityPolicy saved = repository.saveAndFlush(policy);
            auditService.record(
                    "MATERNITY_PATERNITY_POLICY_UPDATED",
                    "MATERNITY_PATERNITY_POLICY",
                    saved.getStatutoryPolicyId(),
                    Map.of("leaveTypeId", saved.getLeaveTypeId(),
                            "maxWeeks", saved.getMaxWeeks()));
            return toResponse(saved, type);
        });
    }

    private void validate(MaternityPaternityPolicyRequest request) {
        if (request.preDeliveryWeeks() + request.postDeliveryWeeks()
                > request.maxWeeks()) {
            throw LeaveValidation.validationError(
                    "Pre-delivery and post-delivery weeks cannot exceed the maximum weeks");
        }
    }

    private Map<UUID, LeaveType> types(List<UUID> ids) {
        Set<UUID> distinct = new HashSet<>(ids);
        Map<UUID, LeaveType> types = new HashMap<>();
        if (!distinct.isEmpty()) {
            for (LeaveType type : typeRepository.findAllById(distinct)) {
                types.put(type.getLeaveTypeId(), type);
            }
        }
        return types;
    }

    private MaternityPaternityPolicyResponse toResponse(
            MaternityPaternityPolicy policy, LeaveType type) {
        return new MaternityPaternityPolicyResponse(
                policy.getStatutoryPolicyId(),
                policy.getLeaveTypeId(),
                type == null ? null : type.getLeaveTypeCode(),
                type == null ? null : type.getLeaveTypeName(),
                policy.getMaxWeeks(),
                policy.getEligibilityMonths(),
                policy.getSalaryPercent(),
                policy.isRequiresMedicalCertificate(),
                policy.getPreDeliveryWeeks(),
                policy.getPostDeliveryWeeks(),
                policy.isActive(),
                policy.getCreatedAt(),
                policy.getUpdatedAt());
    }
}
