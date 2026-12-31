package com.polar.hrms.platform.repository;

import com.polar.hrms.platform.entity.SysAttendanceStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface SysAttendanceStatusRepository extends JpaRepository<SysAttendanceStatus, UUID> {

    List<SysAttendanceStatus> findAllByIsDeletedFalseOrderBySortOrderAsc();

    boolean existsByCodeIgnoreCaseAndIsDeletedFalse(String code);
}
