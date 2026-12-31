package com.polar.hrms.lev.service;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;
import com.polar.hrms.audit.service.AuditService;
import com.polar.hrms.common.audit.AuditActor;
import com.polar.hrms.lev.dto.LeaveWorkflowResponse;
import com.polar.hrms.lev.dto.LeaveWorkflowStageRequest;
import com.polar.hrms.lev.dto.LeaveWorkflowStageResponse;
import com.polar.hrms.lev.dto.LeaveWorkflowUpdateRequest;
import com.polar.hrms.lev.entity.LeaveApprovalStage;
import com.polar.hrms.lev.entity.LeaveApprovalWorkflow;
import com.polar.hrms.lev.entity.LeavePolicy;
import com.polar.hrms.lev.repository.LeaveApprovalStageRepository;
import com.polar.hrms.lev.repository.LeaveApprovalWorkflowRepository;
import com.polar.hrms.lev.repository.LeavePolicyRepository;
import com.polar.hrms.lev.validation.LeaveValidation;
import com.polar.hrms.platform.entity.SysWorkflowTemplate;
import com.polar.hrms.platform.repository.SysWorkflowTemplateRepository;
import com.polar.hrms.security.AuthenticatedUser;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
public class LeaveWorkflowService {

    public static final String TEMPLATE_STANDARD = "STANDARD_SINGLE_STAGE";
    public static final String TEMPLATE_MULTI = "MULTI_STAGE_MANAGER_HR";

    private static final Set<String> APPROVER_TYPES = Set.of(
            LeaveApprovalStage.APPROVER_MANAGER,
            LeaveApprovalStage.APPROVER_SKIP_LEVEL,
            LeaveApprovalStage.APPROVER_HR,
            LeaveApprovalStage.APPROVER_DESIGNATION,
            LeaveApprovalStage.APPROVER_USER_GROUP,
            LeaveApprovalStage.APPROVER_TEAM_LEAD);

    private final LeaveApprovalWorkflowRepository workflowRepository;
    private final LeaveApprovalStageRepository stageRepository;
    private final LeavePolicyRepository policyRepository;
    private final SysWorkflowTemplateRepository templateRepository;
    private final TenantAwareTransactionCallback transactionCallback;
    private final AuditActor auditActor;
    private final AuditService auditService;
    private final JsonMapper objectMapper;

    public LeaveWorkflowService(
            LeaveApprovalWorkflowRepository workflowRepository,
            LeaveApprovalStageRepository stageRepository,
            LeavePolicyRepository policyRepository,
            SysWorkflowTemplateRepository templateRepository,
            TenantAwareTransactionCallback transactionCallback,
            AuditActor auditActor,
            AuditService auditService,
            JsonMapper objectMapper) {
        this.workflowRepository = workflowRepository;
        this.stageRepository = stageRepository;
        this.policyRepository = policyRepository;
        this.templateRepository = templateRepository;
        this.transactionCallback = transactionCallback;
        this.auditActor = auditActor;
        this.auditService = auditService;
        this.objectMapper = objectMapper;
    }

    public LeaveWorkflowResponse get(UUID leavePolicyId, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        return transactionCallback.executeInTenant(tenantId, () -> {
            LeavePolicy policy = requirePolicy(leavePolicyId);
            return workflowRepository.findActiveByPolicy(leavePolicyId)
                    .map(this::toResponse)
                    .orElseGet(() -> syntheticDefault(policy));
        });
    }

    public LeaveWorkflowResponse update(
            UUID leavePolicyId,
            LeaveWorkflowUpdateRequest request,
            AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        validate(request);

        return transactionCallback.executeInTenant(tenantId, () -> {
            LeavePolicy policy = requirePolicy(leavePolicyId);
            UUID templateId = resolveTemplateId(request, policy);
            // WF-LEAVE-004: editing a workflow creates a new immutable version
            // row and retires the previous one. In-flight requests keep their
            // workflow_id (and therefore their stages and stage progress); new
            // requests pick the new active version.
            UUID previousWorkflowId = null;
            LeaveApprovalWorkflow active = workflowRepository
                    .findActiveByPolicy(leavePolicyId)
                    .orElse(null);
            int nextVersion = 1;
            if (active != null) {
                previousWorkflowId = active.getWorkflowId();
                nextVersion = workflowRepository.maxVersionForPolicy(leavePolicyId) + 1;
                active.changeActive(false, actorId);
                workflowRepository.saveAndFlush(active);
            }
            LeaveApprovalWorkflow workflow = new LeaveApprovalWorkflow(
                    tenantId, leavePolicyId, templateId, nextVersion, actorId);
            LeaveApprovalWorkflow savedWorkflow = workflowRepository.saveAndFlush(workflow);

            List<LeaveApprovalStage> created = new ArrayList<>();
            for (LeaveWorkflowStageRequest stage : request.stages()) {
                JsonNode config = stage.approverConfig() == null
                        ? objectMapper.createObjectNode()
                        : stage.approverConfig();
                created.add(new LeaveApprovalStage(
                        tenantId,
                        savedWorkflow.getWorkflowId(),
                        stage.stageOrder(),
                        stage.stageName().trim(),
                        stage.approverType().trim().toUpperCase(),
                        config,
                        stage.isMandatory() == null || stage.isMandatory(),
                        stage.escalationHours(),
                        Boolean.TRUE.equals(stage.autoApproveOnEscalation()),
                        actorId));
            }
            stageRepository.saveAllAndFlush(created);
            Map<String, Object> auditMetadata = new java.util.LinkedHashMap<>();
            auditMetadata.put("workflowId", savedWorkflow.getWorkflowId());
            auditMetadata.put("stageCount", created.size());
            auditMetadata.put("version", savedWorkflow.getVersion());
            if (previousWorkflowId != null) {
                auditMetadata.put("previousWorkflowId", previousWorkflowId);
            }
            auditService.record("LEAVE_WORKFLOW_UPDATED", "LEAVE_POLICY",
                    leavePolicyId, auditMetadata);
            return toResponse(savedWorkflow, created);
        });
    }

    /**
     * Creates the default workflow for a newly created policy. The policy
     * service calls this inside its own tenant transaction.
     */
    public LeaveApprovalWorkflow ensureDefaultWorkflow(
            UUID tenantId, LeavePolicy policy, UUID actorId) {
        return workflowRepository.findActiveByPolicy(policy.getLeavePolicyId())
                .orElseGet(() -> {
                    String code = policy.isRequiresHrFinalApproval()
                            ? TEMPLATE_MULTI : TEMPLATE_STANDARD;
                    SysWorkflowTemplate template = templateRepository
                            .findFirstByTemplateCodeAndIsDeletedFalseOrderByVersionDesc(code)
                            .orElseThrow(() -> LeaveValidation.validationError(
                                    "Workflow template " + code + " is missing"));
                    LeaveApprovalWorkflow workflow = workflowRepository.saveAndFlush(
                            new LeaveApprovalWorkflow(
                                    tenantId,
                                    policy.getLeavePolicyId(),
                                    template.getTemplateId(),
                                    actorId));
                    stageRepository.saveAndFlush(new LeaveApprovalStage(
                            tenantId,
                            workflow.getWorkflowId(),
                            1,
                            "Reporting manager approval",
                            LeaveApprovalStage.APPROVER_MANAGER,
                            objectMapper.createObjectNode(),
                            true,
                            48,
                            false,
                            actorId));
                    if (policy.isRequiresHrFinalApproval()) {
                        stageRepository.saveAndFlush(new LeaveApprovalStage(
                                tenantId,
                                workflow.getWorkflowId(),
                                2,
                                "HR approval",
                                LeaveApprovalStage.APPROVER_HR,
                                objectMapper.createObjectNode(),
                                true,
                                48,
                                false,
                                actorId));
                    }
                    return workflow;
                });
    }

    public List<LeaveApprovalStage> stagesFor(UUID workflowId) {
        return stageRepository.findForWorkflow(workflowId);
    }

    /** WF-LEAVE-004: pinned workflow version for a request detail response. */
    public Integer versionFor(UUID workflowId) {
        if (workflowId == null) {
            return null;
        }
        return workflowRepository.findActiveById(workflowId)
                .map(LeaveApprovalWorkflow::getVersion)
                .orElse(null);
    }

    private void validate(LeaveWorkflowUpdateRequest request) {
        if (request.stages() == null || request.stages().isEmpty()) {
            throw LeaveValidation.validationError(
                    "At least one approval stage is required");
        }
        Set<String> names = new HashSet<>();
        boolean hasMandatory = false;
        for (LeaveWorkflowStageRequest stage : request.stages()) {
            String type = stage.approverType() == null
                    ? null : stage.approverType().trim().toUpperCase();
            if (type == null || !APPROVER_TYPES.contains(type)) {
                throw LeaveValidation.validationError(
                        "Unsupported approver type: " + stage.approverType());
            }
            String nameKey = stage.stageOrder() + ":" + stage.stageName().trim().toLowerCase();
            if (!names.add(nameKey)) {
                throw LeaveValidation.validationError(
                        "Stage names must be unique within the same order");
            }
            if (stage.isMandatory() == null || stage.isMandatory()) {
                hasMandatory = true;
            }
        }
        if (!hasMandatory) {
            throw LeaveValidation.validationError(
                    "At least one approval stage must be mandatory");
        }
    }

    private UUID resolveTemplateId(
            LeaveWorkflowUpdateRequest request, LeavePolicy policy) {
        if (request.workflowTemplateId() != null) {
            SysWorkflowTemplate template = templateRepository
                    .findByTemplateIdAndIsDeletedFalse(request.workflowTemplateId())
                    .orElseThrow(() -> LeaveValidation.notFound("Workflow template"));
            return template.getTemplateId();
        }
        boolean hasHrStage = request.stages().stream()
                .anyMatch(stage -> LeaveApprovalStage.APPROVER_HR.equalsIgnoreCase(
                        stage.approverType()));
        String code = hasHrStage || policy.isRequiresHrFinalApproval()
                ? TEMPLATE_MULTI : TEMPLATE_STANDARD;
        return templateRepository
                .findFirstByTemplateCodeAndIsDeletedFalseOrderByVersionDesc(code)
                .orElseThrow(() -> LeaveValidation.validationError(
                        "Workflow template " + code + " is missing"))
                .getTemplateId();
    }

    private LeavePolicy requirePolicy(UUID leavePolicyId) {
        return policyRepository.findActiveById(leavePolicyId)
                .orElseThrow(() -> LeaveValidation.notFound("Leave policy"));
    }

    private LeaveWorkflowResponse syntheticDefault(LeavePolicy policy) {
        UUID templateId = templateRepository
                .findFirstByTemplateCodeAndIsDeletedFalseOrderByVersionDesc(
                        policy.isRequiresHrFinalApproval() ? TEMPLATE_MULTI : TEMPLATE_STANDARD)
                .map(SysWorkflowTemplate::getTemplateId)
                .orElse(null);
        ObjectNode empty = objectMapper.createObjectNode();
        List<LeaveWorkflowStageResponse> stages = new ArrayList<>();
        stages.add(new LeaveWorkflowStageResponse(
                null, 1, "Reporting manager approval",
                LeaveApprovalStage.APPROVER_MANAGER, empty, true, 48, false));
        if (policy.isRequiresHrFinalApproval()) {
            stages.add(new LeaveWorkflowStageResponse(
                    null, 2, "HR approval",
                    LeaveApprovalStage.APPROVER_HR, empty, true, 48, false));
        }
        return new LeaveWorkflowResponse(
                null, policy.getLeavePolicyId(), templateId,
                policy.isRequiresHrFinalApproval() ? TEMPLATE_MULTI : TEMPLATE_STANDARD,
                0, stages);
    }

    private LeaveWorkflowResponse toResponse(LeaveApprovalWorkflow workflow) {
        return toResponse(workflow, stageRepository.findForWorkflow(workflow.getWorkflowId()));
    }

    private LeaveWorkflowResponse toResponse(
            LeaveApprovalWorkflow workflow, List<LeaveApprovalStage> stages) {
        String code = templateRepository
                .findByTemplateIdAndIsDeletedFalse(workflow.getWorkflowTemplateId())
                .map(SysWorkflowTemplate::getTemplateCode)
                .orElse(null);
        return new LeaveWorkflowResponse(
                workflow.getWorkflowId(),
                workflow.getLeavePolicyId(),
                workflow.getWorkflowTemplateId(),
                code,
                workflow.getVersion(),
                stages.stream()
                        .map(stage -> new LeaveWorkflowStageResponse(
                                stage.getStageId(),
                                stage.getStageOrder(),
                                stage.getStageName(),
                                stage.getApproverType(),
                                stage.getApproverConfig(),
                                stage.isMandatory(),
                                stage.getEscalationHours(),
                                stage.isAutoApproveOnEscalation()))
                        .toList());
    }
}
