package com.polar.hrms.platform.service;

import com.polar.hrms.audit.service.AuditService;
import com.polar.hrms.exception.BusinessException;
import com.polar.hrms.platform.dto.PlatformWorkflowDtos.NotificationTemplateRequest;
import com.polar.hrms.platform.dto.PlatformWorkflowDtos.NotificationTemplateResponse;
import com.polar.hrms.platform.dto.PlatformWorkflowDtos.WorkflowStepRequest;
import com.polar.hrms.platform.dto.PlatformWorkflowDtos.WorkflowStepResponse;
import com.polar.hrms.platform.dto.PlatformWorkflowDtos.WorkflowTemplateRequest;
import com.polar.hrms.platform.dto.PlatformWorkflowDtos.WorkflowTemplateResponse;
import com.polar.hrms.platform.entity.SysNotificationTemplate;
import com.polar.hrms.platform.entity.SysWorkflowStep;
import com.polar.hrms.platform.entity.SysWorkflowTemplate;
import com.polar.hrms.platform.repository.SysNotificationTemplateRepository;
import com.polar.hrms.platform.repository.SysWorkflowStepRepository;
import com.polar.hrms.platform.repository.SysWorkflowTemplateRepository;
import jakarta.persistence.EntityManager;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * PLATFORM_ADMIN operations for workflow templates and notification templates.
 * Both are global template assets in {@code polar_sys} and are not
 * tenant-scoped.
 */
@Service
public class PlatformWorkflowService {

    private static final Set<String> SUPPORTED_ENTITY_TYPES = Set.of("LEAVE_REQUEST");

    private final SysWorkflowTemplateRepository workflowTemplateRepository;
    private final SysWorkflowStepRepository workflowStepRepository;
    private final SysNotificationTemplateRepository notificationTemplateRepository;
    private final AuditService auditService;
    private final EntityManager entityManager;

    public PlatformWorkflowService(
            SysWorkflowTemplateRepository workflowTemplateRepository,
            SysWorkflowStepRepository workflowStepRepository,
            SysNotificationTemplateRepository notificationTemplateRepository,
            AuditService auditService,
            EntityManager entityManager) {
        this.workflowTemplateRepository = workflowTemplateRepository;
        this.workflowStepRepository = workflowStepRepository;
        this.notificationTemplateRepository = notificationTemplateRepository;
        this.auditService = auditService;
        this.entityManager = entityManager;
    }

    // ------------------------------------------------------------------
    // Workflow templates
    // ------------------------------------------------------------------

    @Transactional(readOnly = true)
    public List<WorkflowTemplateResponse> listWorkflowTemplates() {
        // PADM-016: only entity types with a runtime consumer (leave requests)
        // are offered; inert attendance-regularization rows are hidden.
        return workflowTemplateRepository.findAllByIsDeletedFalseOrderByTemplateCodeAsc().stream()
                .filter(template -> SUPPORTED_ENTITY_TYPES.contains(template.getEntityType()))
                .map(this::toWorkflowTemplate)
                .toList();
    }

    @Transactional
    public WorkflowTemplateResponse createWorkflowTemplate(
            WorkflowTemplateRequest request, UUID actorId) {
        String entityType = request.entityType().trim().toUpperCase(Locale.ROOT);
        if (!SUPPORTED_ENTITY_TYPES.contains(entityType)) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "UNSUPPORTED_WORKFLOW_ENTITY_TYPE",
                    "Attendance regularization workflow templates are not supported");
        }
        String code = normalizeCode(request.templateCode());
        if (workflowTemplateRepository.existsByTemplateCodeIgnoreCaseAndIsDeletedFalse(code)) {
            throw conflict("WORKFLOW_TEMPLATE_ALREADY_EXISTS",
                    "A workflow template with this code already exists");
        }
        SysWorkflowTemplate template = new SysWorkflowTemplate(
                code,
                request.name().trim(),
                entityType,
                request.version() == null ? 1 : request.version(),
                request.description(),
                Boolean.TRUE.equals(request.defaultTemplate()),
                actorId);
        workflowTemplateRepository.saveAndFlush(template);
        replaceSteps(template.getTemplateId(), request.steps(), actorId);
        auditService.record("PLATFORM_WORKFLOW_TEMPLATE_CREATED", "WORKFLOW_TEMPLATE",
                template.getTemplateId(), Map.of("templateCode", code));
        return toWorkflowTemplate(template);
    }

    @Transactional
    public WorkflowTemplateResponse updateWorkflowTemplate(
            UUID templateId, WorkflowTemplateRequest request, UUID actorId) {
        SysWorkflowTemplate template = workflowTemplateRepository
                .findByTemplateIdAndIsDeletedFalse(templateId)
                .orElseThrow(() -> notFound("Workflow template"));
        template.update(
                request.name().trim(),
                request.description(),
                Boolean.TRUE.equals(request.defaultTemplate()),
                request.active() == null || request.active(),
                actorId);
        workflowTemplateRepository.saveAndFlush(template);
        if (request.steps() != null) {
            replaceSteps(templateId, request.steps(), actorId);
        }
        auditService.record("PLATFORM_WORKFLOW_TEMPLATE_UPDATED", "WORKFLOW_TEMPLATE",
                templateId, Map.of("templateCode", template.getTemplateCode()));
        return toWorkflowTemplate(template);
    }

    private void replaceSteps(UUID templateId, List<WorkflowStepRequest> steps, UUID actorId) {
        if (steps == null) {
            return;
        }
        entityManager
                .createNativeQuery("DELETE FROM polar_sys.sys_workflow_steps WHERE template_id = ?1")
                .setParameter(1, templateId)
                .executeUpdate();
        for (WorkflowStepRequest step : steps) {
            workflowStepRepository.save(new SysWorkflowStep(
                    templateId,
                    step.stepOrder(),
                    step.stepName().trim(),
                    step.approverType().trim().toUpperCase(Locale.ROOT),
                    step.approverResolverConfig() == null
                            ? Map.of()
                            : new LinkedHashMap<>(step.approverResolverConfig()),
                    step.mandatory() == null || step.mandatory(),
                    step.escalationHours(),
                    actorId));
        }
        workflowStepRepository.flush();
    }

    // ------------------------------------------------------------------
    // Notification templates
    // ------------------------------------------------------------------

    @Transactional(readOnly = true)
    public List<NotificationTemplateResponse> listNotificationTemplates() {
        return notificationTemplateRepository.findAllByIsDeletedFalseOrderByTemplateCodeAsc().stream()
                .map(this::toNotificationTemplate)
                .toList();
    }

    @Transactional
    public NotificationTemplateResponse createNotificationTemplate(
            NotificationTemplateRequest request, UUID actorId) {
        SysNotificationTemplate template = new SysNotificationTemplate(
                normalizeCode(request.templateCode()),
                request.channel().trim().toUpperCase(Locale.ROOT),
                request.locale() == null || request.locale().isBlank()
                        ? "en"
                        : request.locale().trim().toLowerCase(Locale.ROOT),
                request.subjectTemplate(),
                request.bodyTemplate(),
                request.description(),
                actorId);
        notificationTemplateRepository.saveAndFlush(template);
        auditService.record("PLATFORM_NOTIFICATION_TEMPLATE_CREATED", "NOTIFICATION_TEMPLATE",
                template.getTemplateId(),
                Map.of("templateCode", template.getTemplateCode(),
                        "channel", template.getChannel()));
        return toNotificationTemplate(template);
    }

    @Transactional
    public NotificationTemplateResponse updateNotificationTemplate(
            UUID templateId, NotificationTemplateRequest request, UUID actorId) {
        SysNotificationTemplate template = notificationTemplateRepository.findById(templateId)
                .orElseThrow(() -> notFound("Notification template"));
        template.update(
                request.subjectTemplate(),
                request.bodyTemplate(),
                request.description(),
                request.active() == null || request.active(),
                actorId);
        notificationTemplateRepository.saveAndFlush(template);
        auditService.record("PLATFORM_NOTIFICATION_TEMPLATE_UPDATED", "NOTIFICATION_TEMPLATE",
                templateId, Map.of("templateCode", template.getTemplateCode()));
        return toNotificationTemplate(template);
    }

    // ------------------------------------------------------------------
    // Mapping
    // ------------------------------------------------------------------

    private WorkflowTemplateResponse toWorkflowTemplate(SysWorkflowTemplate template) {
        List<WorkflowStepResponse> steps = workflowStepRepository
                .findByTemplateIdAndIsDeletedFalseOrderByStepOrderAsc(template.getTemplateId())
                .stream()
                .map(step -> new WorkflowStepResponse(
                        step.getStepId(),
                        step.getStepOrder(),
                        step.getStepName(),
                        step.getApproverType(),
                        step.getApproverResolverConfig(),
                        step.isMandatory(),
                        step.getEscalationHours(),
                        step.isActive()))
                .toList();
        return new WorkflowTemplateResponse(
                template.getTemplateId(),
                template.getTemplateCode(),
                template.getName(),
                template.getEntityType(),
                template.getVersion(),
                template.getDescription(),
                template.isDefaultTemplate(),
                template.isActive(),
                steps);
    }

    private NotificationTemplateResponse toNotificationTemplate(SysNotificationTemplate template) {
        return new NotificationTemplateResponse(
                template.getTemplateId(),
                template.getTemplateCode(),
                template.getChannel(),
                template.getLocale(),
                template.getSubjectTemplate(),
                template.getBodyTemplate(),
                template.getDescription(),
                template.isActive());
    }

    private String normalizeCode(String code) {
        return code.trim().toUpperCase(Locale.ROOT);
    }

    private BusinessException conflict(String code, String message) {
        return new BusinessException(HttpStatus.CONFLICT, code, message);
    }

    private BusinessException notFound(String label) {
        return new BusinessException(HttpStatus.NOT_FOUND, "NOT_FOUND", label + " was not found");
    }
}
