package com.polar.hrms.platform.controller;

import com.polar.hrms.security.PlatformRoles;
import com.polar.hrms.platform.dto.PlatformWorkflowDtos.NotificationTemplateRequest;
import com.polar.hrms.platform.dto.PlatformWorkflowDtos.NotificationTemplateResponse;
import com.polar.hrms.platform.dto.PlatformWorkflowDtos.WorkflowTemplateRequest;
import com.polar.hrms.platform.dto.PlatformWorkflowDtos.WorkflowTemplateResponse;
import com.polar.hrms.platform.service.PlatformWorkflowService;
import com.polar.hrms.security.AuthenticatedUser;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * PLATFORM_ADMIN workflow and notification template administration. Both are
 * platform automation assets, so they share one controller and one role
 * guard.
 */
@RestController
@RequestMapping("/api/v1/platform")
@PreAuthorize(PlatformRoles.HAS_ANY_PLATFORM_ROLE)
public class PlatformWorkflowController {

    private final PlatformWorkflowService workflowService;

    public PlatformWorkflowController(PlatformWorkflowService workflowService) {
        this.workflowService = workflowService;
    }

    @GetMapping("/workflow-templates")
    public List<WorkflowTemplateResponse> listWorkflowTemplates() {
        return workflowService.listWorkflowTemplates();
    }

    @PostMapping("/workflow-templates")
    @ResponseStatus(HttpStatus.CREATED)
    public WorkflowTemplateResponse createWorkflowTemplate(
            @Valid @RequestBody WorkflowTemplateRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return workflowService.createWorkflowTemplate(request, principal.userId());
    }

    @PutMapping("/workflow-templates/{templateId}")
    public WorkflowTemplateResponse updateWorkflowTemplate(
            @PathVariable UUID templateId,
            @Valid @RequestBody WorkflowTemplateRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return workflowService.updateWorkflowTemplate(templateId, request, principal.userId());
    }

    @GetMapping("/notification-templates")
    public List<NotificationTemplateResponse> listNotificationTemplates() {
        return workflowService.listNotificationTemplates();
    }

    @PostMapping("/notification-templates")
    @ResponseStatus(HttpStatus.CREATED)
    public NotificationTemplateResponse createNotificationTemplate(
            @Valid @RequestBody NotificationTemplateRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return workflowService.createNotificationTemplate(request, principal.userId());
    }

    @PutMapping("/notification-templates/{templateId}")
    public NotificationTemplateResponse updateNotificationTemplate(
            @PathVariable UUID templateId,
            @Valid @RequestBody NotificationTemplateRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return workflowService.updateNotificationTemplate(templateId, request, principal.userId());
    }
}
