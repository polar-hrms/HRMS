package com.polar.hrms.lev.service;

import com.polar.hrms.audit.service.AuditService;
import com.polar.hrms.common.audit.AuditActor;
import com.polar.hrms.lev.dto.LeaveTypeRequest;
import com.polar.hrms.lev.dto.LeaveTypeResponse;
import com.polar.hrms.lev.entity.LeaveType;
import com.polar.hrms.lev.mapper.LeaveMapper;
import com.polar.hrms.lev.repository.LeavePolicyRepository;
import com.polar.hrms.lev.repository.LeaveTypeRepository;
import com.polar.hrms.lev.validation.LeaveValidation;
import com.polar.hrms.security.AuthenticatedUser;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import com.polar.hrms.tenant.service.TenantMasterSeedService;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class LeaveTypeService {

    private final LeaveTypeRepository typeRepository;
    private final LeavePolicyRepository policyRepository;
    private final TenantAwareTransactionCallback transactionCallback;
    private final AuditActor auditActor;
    private final AuditService auditService;
    private final TenantMasterSeedService masterSeedService;

    public LeaveTypeService(
            LeaveTypeRepository typeRepository,
            LeavePolicyRepository policyRepository,
            TenantAwareTransactionCallback transactionCallback,
            AuditActor auditActor,
            AuditService auditService,
            TenantMasterSeedService masterSeedService) {
        this.typeRepository = typeRepository;
        this.policyRepository = policyRepository;
        this.transactionCallback = transactionCallback;
        this.auditActor = auditActor;
        this.auditService = auditService;
        this.masterSeedService = masterSeedService;
    }

    /** Recovery path: copies missing platform leave types and starter policies. */
    public Map<String, Integer> importPlatformDefaults(AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();

        return transactionCallback.executeInTenant(tenantId, () -> {
            TenantMasterSeedService.SeedResult result = masterSeedService.seedMissing(
                    tenantId, actorId,
                    java.util.EnumSet.of(TenantMasterSeedService.MasterKind.LEAVE_TYPES));
            int skipped = (int) Math.max(0,
                    masterSeedService.countActivePlatformMasters(
                            TenantMasterSeedService.MasterKind.LEAVE_TYPES)
                            - result.leaveTypesInserted());
            auditService.record("LEAVE_TYPES_IMPORTED", "LEAVE_TYPE", tenantId,
                    Map.of("inserted", result.leaveTypesInserted(), "skipped", skipped,
                            "policies", result.leavePoliciesInserted()));
            return Map.of("inserted", result.leaveTypesInserted(), "skipped", skipped);
        });
    }

    public List<LeaveTypeResponse> list(boolean activeOnly, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        return transactionCallback.executeInTenant(tenantId, () ->
                typeRepository.findAllVisible(activeOnly).stream()
                        .map(LeaveMapper::toResponse)
                        .toList());
    }

    public LeaveTypeResponse create(LeaveTypeRequest request, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        String code = LeaveValidation.requireCode(request.leaveTypeCode());
        String name = LeaveValidation.requireName(
                request.leaveTypeName(), "Leave type name", 100);
        String description = LeaveValidation.normalizeOptional(request.description());

        return transactionCallback.executeInTenant(tenantId, () -> {
            if (typeRepository.existsActiveCode(code)) {
                throw LeaveValidation.leaveTypeCodeDuplicate(code);
            }
            try {
                LeaveType type = new LeaveType(
                        tenantId,
                        code,
                        name,
                        request.paid() == null || request.paid(),
                        description,
                        actorId);
                LeaveType saved = typeRepository.saveAndFlush(type);
                auditService.record("LEAVE_TYPE_CREATED", "LEAVE_TYPE",
                        saved.getLeaveTypeId(), Map.of("leaveTypeCode", saved.getLeaveTypeCode()));
                return LeaveMapper.toResponse(saved);
            } catch (DataIntegrityViolationException exception) {
                if (LeaveValidation.isUniqueViolation(exception)) {
                    throw LeaveValidation.leaveTypeCodeDuplicate(code);
                }
                throw exception;
            }
        });
    }

    public LeaveTypeResponse update(
            UUID leaveTypeId, LeaveTypeRequest request, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        String code = LeaveValidation.requireCode(request.leaveTypeCode());
        String name = LeaveValidation.requireName(
                request.leaveTypeName(), "Leave type name", 100);
        String description = LeaveValidation.normalizeOptional(request.description());

        return transactionCallback.executeInTenant(tenantId, () -> {
            LeaveType type = typeRepository.findActiveById(leaveTypeId)
                    .orElseThrow(() -> LeaveValidation.notFound("Leave type"));
            if (typeRepository.existsActiveCodeExcluding(code, leaveTypeId)) {
                throw LeaveValidation.leaveTypeCodeDuplicate(code);
            }
            boolean paid = request.paid() == null ? type.isPaid() : request.paid();
            boolean active = request.active() == null ? type.isActive() : request.active();
            type.update(code, name, paid, description, active, actorId);
            try {
                LeaveType saved = typeRepository.saveAndFlush(type);
                auditService.record("LEAVE_TYPE_UPDATED", "LEAVE_TYPE",
                        saved.getLeaveTypeId(), Map.of("leaveTypeCode", saved.getLeaveTypeCode()));
                return LeaveMapper.toResponse(saved);
            } catch (DataIntegrityViolationException exception) {
                if (LeaveValidation.isUniqueViolation(exception)) {
                    throw LeaveValidation.leaveTypeCodeDuplicate(code);
                }
                throw exception;
            }
        });
    }

    public void delete(UUID leaveTypeId, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        transactionCallback.executeInTenant(tenantId, () -> {
            LeaveType type = typeRepository.findActiveById(leaveTypeId)
                    .orElseThrow(() -> LeaveValidation.notFound("Leave type"));
            if (policyRepository.existsActiveForLeaveType(leaveTypeId)) {
                throw LeaveValidation.leaveTypeInUse();
            }
            type.softDelete(actorId);
            typeRepository.saveAndFlush(type);
            auditService.record("LEAVE_TYPE_DELETED", "LEAVE_TYPE",
                    type.getLeaveTypeId(), Map.of("leaveTypeCode", type.getLeaveTypeCode()));
            return null;
        });
    }
}
