package com.polar.hrms.org.repository;

import com.polar.hrms.org.entity.EmploymentType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface EmploymentTypeRepository extends JpaRepository<EmploymentType, UUID> {

    @Query("select e from EmploymentType e where e.employmentTypeId = :id and e.isDeleted = false")
    Optional<EmploymentType> findActiveById(@Param("id") UUID id);

    @Query("""
            select e from EmploymentType e
            where e.isDeleted = false
              and (coalesce(:q, '') = ''
                   or lower(e.employmentTypeName) like :q
                   or lower(e.employmentTypeCode) like :q)
            """)
    Page<EmploymentType> search(@Param("q") String q, Pageable pageable);

    @Query("""
            select e from EmploymentType e
            where e.isDeleted = false
            order by e.employmentTypeName asc
            """)
    List<EmploymentType> findAllActive();

    @Query("""
            select count(e) > 0 from EmploymentType e
            where e.isDeleted = false and lower(e.employmentTypeCode) = lower(:code)
            """)
    boolean existsActiveCode(@Param("code") String code);

    @Query("""
            select count(e) > 0 from EmploymentType e
            where e.isDeleted = false
              and lower(e.employmentTypeCode) = lower(:code)
              and e.employmentTypeId <> :excludedId
            """)
    boolean existsActiveCodeExcluding(
            @Param("code") String code,
            @Param("excludedId") UUID excludedId);
}
