package com.polar.hrms.org.repository;

import com.polar.hrms.org.entity.Designation;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface DesignationRepository extends JpaRepository<Designation, UUID> {

    long countByIsDeletedFalse();

    @Query("select d from Designation d where d.designationId = :id and d.isDeleted = false")
    Optional<Designation> findActiveById(@Param("id") UUID id);

    @Query("""
            select d from Designation d
            where d.isDeleted = false
              and (coalesce(:q, '') = ''
                   or lower(d.designationName) like :q
                   or lower(d.designationCode) like :q)
            """)
    Page<Designation> search(@Param("q") String q, Pageable pageable);

    @Query("""
            select d from Designation d
            where d.isDeleted = false
            order by d.designationName asc
            """)
    List<Designation> findAllActive();

    @Query("""
            select count(d) > 0 from Designation d
            where d.isDeleted = false and lower(d.designationCode) = lower(:code)
            """)
    boolean existsActiveCode(@Param("code") String code);

    @Query("""
            select count(d) > 0 from Designation d
            where d.isDeleted = false
              and lower(d.designationCode) = lower(:code)
              and d.designationId <> :excludedId
            """)
    boolean existsActiveCodeExcluding(
            @Param("code") String code,
            @Param("excludedId") UUID excludedId);
}
