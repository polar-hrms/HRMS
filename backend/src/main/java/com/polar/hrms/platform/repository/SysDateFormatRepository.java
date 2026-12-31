package com.polar.hrms.platform.repository;

import com.polar.hrms.platform.entity.SysDateFormat;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface SysDateFormatRepository extends JpaRepository<SysDateFormat, UUID> {

    List<SysDateFormat> findAllByIsDeletedFalseOrderByCodeAsc();
}
