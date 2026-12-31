package com.polar.hrms.org.repository;

import com.polar.hrms.org.entity.CostCenter;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CostCenterRepository extends JpaRepository<CostCenter, UUID> {

    @Query("""
            select c from CostCenter c
            where c.costCenterId = :id and c.isDeleted = false
            """)
    Optional<CostCenter> findActiveById(@Param("id") UUID id);

    @Query("""
            select c from CostCenter c
            where c.isDeleted = false
              and (coalesce(:q, '') = ''
                   or lower(c.costCenterName) like :q
                   or lower(c.costCenterCode) like :q)
            """)
    Page<CostCenter> search(@Param("q") String q, Pageable pageable);

    @Query("""
            select c from CostCenter c
            where c.isDeleted = false order by c.costCenterName asc
            """)
    List<CostCenter> findAllActive();

    @Query("""
            select count(c) > 0 from CostCenter c
            where c.isDeleted = false and lower(c.costCenterCode) = lower(:code)
            """)
    boolean existsActiveCode(@Param("code") String code);

    @Query("""
            select count(c) > 0 from CostCenter c
            where c.isDeleted = false
              and lower(c.costCenterCode) = lower(:code)
              and c.costCenterId <> :excludedId
            """)
    boolean existsActiveCodeExcluding(@Param("code") String code,
                                      @Param("excludedId") UUID excludedId);

    @Query("""
            select count(c) > 0 from CostCenter c
            where c.isDeleted = false and c.parentCostCenterId = :parentId
            """)
    boolean hasActiveChildren(@Param("parentId") UUID parentId);

    long countByIsDeletedFalse();
}
