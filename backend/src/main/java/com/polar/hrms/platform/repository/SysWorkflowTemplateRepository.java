package com.polar.hrms.platform.repository;

import com.polar.hrms.platform.entity.SysWorkflowTemplate;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SysWorkflowTemplateRepository extends JpaRepository<SysWorkflowTemplate, UUID> {

    List<SysWorkflowTemplate> findAllByIsDeletedFalseOrderByTemplateCodeAsc();

    Optional<SysWorkflowTemplate> findByTemplateIdAndIsDeletedFalse(UUID templateId);

    boolean existsByTemplateCodeIgnoreCaseAndIsDeletedFalse(String templateCode);

    Optional<SysWorkflowTemplate> findFirstByTemplateCodeAndIsDeletedFalseOrderByVersionDesc(
            String templateCode);
}
