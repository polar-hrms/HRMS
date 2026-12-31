package com.polar.hrms.platform.repository;

import com.polar.hrms.platform.entity.SysTimezone;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface SysTimezoneRepository extends JpaRepository<SysTimezone, UUID> {

    List<SysTimezone> findAllByIsDeletedFalseOrderByZoneNameAsc();
}
