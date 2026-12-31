package com.polar.hrms.platform.repository;

import com.polar.hrms.platform.entity.SysCity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface SysCityRepository extends JpaRepository<SysCity, UUID> {

    List<SysCity> findByStateIdAndIsDeletedFalseOrderByNameAsc(UUID stateId);

    boolean existsByStateIdAndNameIgnoreCaseAndIsDeletedFalse(UUID stateId, String name);
}
