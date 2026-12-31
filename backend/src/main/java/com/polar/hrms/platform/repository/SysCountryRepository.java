package com.polar.hrms.platform.repository;

import com.polar.hrms.platform.entity.SysCountry;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SysCountryRepository extends JpaRepository<SysCountry, UUID> {

    Page<SysCountry> findByIsDeletedFalse(Pageable pageable);

    Page<SysCountry> findByIsDeletedFalseAndNameContainingIgnoreCase(String name, Pageable pageable);

    List<SysCountry> findAllByIsDeletedFalseOrderByNameAsc();

    Optional<SysCountry> findByIsoCodeIgnoreCaseAndIsDeletedFalse(String isoCode);

    boolean existsByIsoCodeIgnoreCaseAndIsDeletedFalse(String isoCode);

    Optional<SysCountry> findFirstByIsDefaultTrueAndIsDeletedFalse();
}
