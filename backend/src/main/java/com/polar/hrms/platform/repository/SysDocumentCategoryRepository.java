package com.polar.hrms.platform.repository;

import com.polar.hrms.platform.entity.SysDocumentCategory;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface SysDocumentCategoryRepository extends JpaRepository<SysDocumentCategory, UUID> {

    List<SysDocumentCategory> findAllByIsDeletedFalseOrderBySortOrderAsc();

    boolean existsByCodeIgnoreCaseAndIsDeletedFalse(String code);
}
