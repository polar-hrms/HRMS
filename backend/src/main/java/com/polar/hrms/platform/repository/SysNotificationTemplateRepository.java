package com.polar.hrms.platform.repository;

import com.polar.hrms.platform.entity.SysNotificationTemplate;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SysNotificationTemplateRepository extends JpaRepository<SysNotificationTemplate, UUID> {

    List<SysNotificationTemplate> findAllByIsDeletedFalseOrderByTemplateCodeAsc();

    Optional<SysNotificationTemplate> findFirstByTemplateCodeAndChannelAndLocaleAndIsDeletedFalseAndIsActiveTrue(
            String templateCode, String channel, String locale);
}
