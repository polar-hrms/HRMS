package com.polar.hrms.org.repository;

import com.polar.hrms.org.entity.Department;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface DepartmentRepository extends JpaRepository<Department, UUID> {

    @Query("select d from Department d where d.departmentId = :id and d.isDeleted = false")
    Optional<Department> findActiveById(@Param("id") UUID id);

    @Query("""
            select d from Department d
            where d.isDeleted = false
              and (coalesce(:q, '') = ''
                   or lower(d.departmentName) like :q
                   or lower(d.departmentCode) like :q)
            """)
    Page<Department> search(@Param("q") String q, Pageable pageable);

    @Query("""
            select d from Department d
            where d.isDeleted = false
            order by d.departmentName asc
            """)
    List<Department> findAllActive();

    @Query("""
            select count(d) > 0 from Department d
            where d.isDeleted = false and lower(d.departmentCode) = lower(:code)
            """)
    boolean existsActiveCode(@Param("code") String code);

    @Query("""
            select count(d) > 0 from Department d
            where d.isDeleted = false
              and lower(d.departmentCode) = lower(:code)
              and d.departmentId <> :excludedId
            """)
    boolean existsActiveCodeExcluding(
            @Param("code") String code,
            @Param("excludedId") UUID excludedId);

    @Query("""
            select count(d) > 0 from Department d
            where d.isDeleted = false and d.parentDepartmentId = :parentId
            """)
    boolean hasActiveChildren(@Param("parentId") UUID parentId);

    /** Dashboard setup checklist (DASH-005): one scalar count, never a list. */
    long countByIsDeletedFalse();
}
