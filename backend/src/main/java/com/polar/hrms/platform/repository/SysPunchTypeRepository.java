package com.polar.hrms.platform.repository;

import com.polar.hrms.platform.entity.SysPunchType;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SysPunchTypeRepository extends JpaRepository<SysPunchType, UUID> {

    List<SysPunchType> findAllByIsDeletedFalseOrderBySortOrderAsc();

    Optional<SysPunchType> findByCodeAndIsDeletedFalse(String code);

    boolean existsByCodeIgnoreCaseAndIsDeletedFalse(String code);
}
