package com.polar.hrms.org.repository;

import com.polar.hrms.org.entity.EmployeeCategory;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface EmployeeCategoryRepository extends JpaRepository<EmployeeCategory, UUID> {

    @Query("""
            select c from EmployeeCategory c
            where c.isDeleted = false
            order by c.isDefault desc, c.categoryName asc
            """)
    List<EmployeeCategory> findActive();

    @Query("""
            select c from EmployeeCategory c
            where c.employeeCategoryId = :id and c.isDeleted = false
            """)
    Optional<EmployeeCategory> findActiveById(@Param("id") UUID id);

    @Query("""
            select count(c) > 0 from EmployeeCategory c
            where c.isDeleted = false and c.categoryCode = :code
            """)
    boolean existsActiveCode(@Param("code") String code);

    @Query("""
            select count(c) > 0 from EmployeeCategory c
            where c.isDeleted = false and c.categoryCode = :code
              and c.employeeCategoryId <> :excludedId
            """)
    boolean existsActiveCodeExcluding(@Param("code") String code,
            @Param("excludedId") UUID excludedId);
}
