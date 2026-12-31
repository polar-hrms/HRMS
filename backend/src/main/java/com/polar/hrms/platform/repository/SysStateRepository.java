package com.polar.hrms.platform.repository;

import com.polar.hrms.platform.entity.SysState;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SysStateRepository extends JpaRepository<SysState, UUID> {

    List<SysState> findByCountryIdAndIsDeletedFalseOrderByNameAsc(UUID countryId);

    List<SysState> findByIsDeletedFalseOrderByNameAsc();

    Optional<SysState> findByStateIdAndIsDeletedFalse(UUID stateId);

    boolean existsByCountryIdAndCodeIgnoreCaseAndIsDeletedFalse(UUID countryId, String code);
}
