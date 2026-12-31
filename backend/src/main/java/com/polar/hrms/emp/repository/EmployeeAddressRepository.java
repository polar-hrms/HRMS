package com.polar.hrms.emp.repository;

import com.polar.hrms.emp.entity.EmployeeAddress;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface EmployeeAddressRepository extends JpaRepository<EmployeeAddress, UUID> {

    @Query("select a from EmployeeAddress a where a.employeeAddressId = :id and a.isDeleted = false")
    Optional<EmployeeAddress> findActiveById(@Param("id") UUID id);

    @Query("""
            select a from EmployeeAddress a
            where a.employeeId = :employeeId and a.isDeleted = false
            order by a.addressType asc
            """)
    List<EmployeeAddress> findActiveByEmployeeId(@Param("employeeId") UUID employeeId);

    @Query("""
            select count(a) > 0 from EmployeeAddress a
            where a.employeeId = :employeeId
              and a.addressType = :addressType
              and a.isDeleted = false
            """)
    boolean existsActiveByEmployeeAndType(
            @Param("employeeId") UUID employeeId,
            @Param("addressType") String addressType);

    @Query("""
            select count(a) > 0 from EmployeeAddress a
            where a.employeeId = :employeeId
              and a.addressType = :addressType
              and a.isDeleted = false
              and a.employeeAddressId <> :excludedId
            """)
    boolean existsActiveByEmployeeAndTypeExcluding(
            @Param("employeeId") UUID employeeId,
            @Param("addressType") String addressType,
            @Param("excludedId") UUID excludedId);
}
