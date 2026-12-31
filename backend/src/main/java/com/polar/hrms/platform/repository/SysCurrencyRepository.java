package com.polar.hrms.platform.repository;

import com.polar.hrms.platform.entity.SysCurrency;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface SysCurrencyRepository extends JpaRepository<SysCurrency, UUID> {

    List<SysCurrency> findAllByIsDeletedFalseOrderByIsoCodeAsc();
}
