package com.polar.hrms.notif.repository;

import com.polar.hrms.notif.entity.Notification;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface NotificationRepository extends JpaRepository<Notification, UUID> {

    Page<Notification> findByTenantIdAndUserIdOrderByCreatedAtDesc(
            UUID tenantId, UUID userId, Pageable pageable);

    Page<Notification> findByTenantIdAndUserIdAndIsReadFalseOrderByCreatedAtDesc(
            UUID tenantId, UUID userId, Pageable pageable);

    long countByTenantIdAndUserIdAndIsReadFalse(UUID tenantId, UUID userId);

    Optional<Notification> findByNotificationIdAndTenantIdAndUserId(
            UUID notificationId, UUID tenantId, UUID userId);

    @Modifying
    @Query("""
            update Notification n
               set n.isRead = true,
                   n.readAt = :now
             where n.tenantId = :tenantId
               and n.userId = :userId
               and n.isRead = false
            """)
    int markAllRead(
            @Param("tenantId") UUID tenantId,
            @Param("userId") UUID userId,
            @Param("now") Instant now);
}
