package com.polar.hrms.emp.repository;

import com.polar.hrms.emp.entity.EmployeeStatutoryId;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface EmployeeStatutoryIdRepository extends JpaRepository<EmployeeStatutoryId, UUID> {

    @Query("""
            select s from EmployeeStatutoryId s
            where s.employeeId = :employeeId and s.isDeleted = false
            order by s.idType asc
            """)
    List<EmployeeStatutoryId> findActiveByEmployee(@Param("employeeId") UUID employeeId);

    @Query("""
            select s from EmployeeStatutoryId s
            where s.statutoryIdId = :id and s.employeeId = :employeeId
              and s.isDeleted = false
            """)
    Optional<EmployeeStatutoryId> findActiveById(@Param("id") UUID id,
                                                  @Param("employeeId") UUID employeeId);

    @Query("""
            select s from EmployeeStatutoryId s
            where s.employeeId = :employeeId and s.idType = :idType
              and s.isDeleted = false
            """)
    Optional<EmployeeStatutoryId> findActiveByType(@Param("employeeId") UUID employeeId,
                                                   @Param("idType") String idType);
}
