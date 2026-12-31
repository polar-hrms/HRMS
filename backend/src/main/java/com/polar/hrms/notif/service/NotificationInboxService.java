package com.polar.hrms.notif.service;

import com.polar.hrms.common.audit.AuditActor;
import com.polar.hrms.common.dto.PageResponse;
import com.polar.hrms.exception.BusinessException;
import com.polar.hrms.notif.dto.NotificationResponse;
import com.polar.hrms.notif.dto.UnreadCountResponse;
import com.polar.hrms.notif.entity.Notification;
import com.polar.hrms.notif.repository.NotificationRepository;
import com.polar.hrms.security.AuthenticatedUser;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.UUID;

/**
 * Self-scoped inbox: every query is restricted to the authenticated user inside
 * the caller's tenant transaction. Tenant rows are also protected by RLS.
 */
@Service
public class NotificationInboxService {

    private static final int MAX_PAGE_SIZE = 100;

    private final NotificationRepository repository;
    private final TenantAwareTransactionCallback transactionCallback;
    private final AuditActor auditActor;

    public NotificationInboxService(
            NotificationRepository repository,
            TenantAwareTransactionCallback transactionCallback,
            AuditActor auditActor) {
        this.repository = repository;
        this.transactionCallback = transactionCallback;
        this.auditActor = auditActor;
    }

    public PageResponse<NotificationResponse> list(
            Boolean unreadOnly, int page, int size, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID userId = principal.userId();
        Pageable pageable = PageRequest.of(Math.max(page, 0),
                Math.min(Math.max(size, 1), MAX_PAGE_SIZE));
        return transactionCallback.executeInTenant(tenantId, () -> {
            Page<Notification> result = Boolean.TRUE.equals(unreadOnly)
                    ? repository.findByTenantIdAndUserIdAndIsReadFalseOrderByCreatedAtDesc(
                            tenantId, userId, pageable)
                    : repository.findByTenantIdAndUserIdOrderByCreatedAtDesc(
                            tenantId, userId, pageable);
            return PageResponse.of(result, result.getContent().stream()
                    .map(this::toResponse).toList());
        });
    }

    public UnreadCountResponse unreadCount(AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID userId = principal.userId();
        return transactionCallback.executeInTenant(tenantId, () -> new UnreadCountResponse(
                repository.countByTenantIdAndUserIdAndIsReadFalse(tenantId, userId)));
    }

    public NotificationResponse markRead(UUID notificationId, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID userId = principal.userId();
        return transactionCallback.executeInTenant(tenantId, () -> {
            Notification notification = repository
                    .findByNotificationIdAndTenantIdAndUserId(notificationId, tenantId, userId)
                    .orElseThrow(() -> new BusinessException(
                            HttpStatus.NOT_FOUND, "NOT_FOUND", "Notification was not found"));
            notification.markRead(Instant.now());
            return toResponse(repository.saveAndFlush(notification));
        });
    }

    public UnreadCountResponse markAllRead(AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID userId = principal.userId();
        return transactionCallback.executeInTenant(tenantId, () -> {
            repository.markAllRead(tenantId, userId, Instant.now());
            return new UnreadCountResponse(0L);
        });
    }

    private NotificationResponse toResponse(Notification notification) {
        return new NotificationResponse(
                notification.getNotificationId(),
                notification.getTemplateCode(),
                notification.getTitle(),
                notification.getBody(),
                notification.getEntityType(),
                notification.getEntityId(),
                notification.getActionUrl(),
                notification.isRead(),
                notification.getReadAt(),
                notification.getCreatedAt());
    }
}
