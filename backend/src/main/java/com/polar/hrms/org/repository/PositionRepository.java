package com.polar.hrms.org.repository;

import com.polar.hrms.org.entity.Position;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PositionRepository extends JpaRepository<Position, UUID> {

    @Query("""
            select p from Position p
            where p.positionId = :id and p.isDeleted = false
            """)
    Optional<Position> findActiveById(@Param("id") UUID id);

    @Query("""
            select p from Position p
            where p.isDeleted = false
              and (coalesce(:q, '') = ''
                   or lower(p.positionTitle) like :q
                   or lower(p.positionCode) like :q)
              and (coalesce(:status, '') = '' or p.status = :status)
              and (:departmentId is null or p.departmentId = :departmentId)
            """)
    Page<Position> search(@Param("q") String q,
                          @Param("status") String status,
                          @Param("departmentId") UUID departmentId,
                          Pageable pageable);

    @Query("""
            select p from Position p
            where p.isDeleted = false order by p.positionTitle asc
            """)
    List<Position> findAllActive();

    @Query("""
            select count(p) > 0 from Position p
            where p.isDeleted = false and lower(p.positionCode) = lower(:code)
            """)
    boolean existsActiveCode(@Param("code") String code);

    @Query("""
            select count(p) > 0 from Position p
            where p.isDeleted = false
              and lower(p.positionCode) = lower(:code)
              and p.positionId <> :excludedId
            """)
    boolean existsActiveCodeExcluding(@Param("code") String code,
                                      @Param("excludedId") UUID excludedId);

    @Query("""
            select count(p) > 0 from Position p
            where p.isDeleted = false and p.status = 'FILLED'
              and p.incumbentEmployeeId = :employeeId
              and (:excludedId is null or p.positionId <> :excludedId)
            """)
    boolean isEmployeeFilledElsewhere(@Param("employeeId") UUID employeeId,
                                      @Param("excludedId") UUID excludedId);

    @Query("""
            select count(p) > 0 from Position p
            where p.isDeleted = false and p.jobGradeId = :jobGradeId
            """)
    boolean existsForJobGrade(@Param("jobGradeId") UUID jobGradeId);

    @Query("""
            select count(p) > 0 from Position p
            where p.isDeleted = false and p.departmentId = :departmentId
            """)
    boolean existsForDepartment(@Param("departmentId") UUID departmentId);

    long countByIsDeletedFalse();
}
