package com.polar.hrms.org.repository;

import com.polar.hrms.org.entity.JobGrade;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface JobGradeRepository extends JpaRepository<JobGrade, UUID> {

    @Query("select g from JobGrade g where g.jobGradeId = :id and g.isDeleted = false")
    Optional<JobGrade> findActiveById(@Param("id") UUID id);

    @Query("""
            select g from JobGrade g
            where g.isDeleted = false
              and (coalesce(:q, '') = ''
                   or lower(g.gradeName) like :q
                   or lower(g.gradeCode) like :q)
            """)
    Page<JobGrade> search(@Param("q") String q, Pageable pageable);

    @Query("select g from JobGrade g where g.isDeleted = false order by g.level asc")
    List<JobGrade> findAllActive();

    @Query("""
            select count(g) > 0 from JobGrade g
            where g.isDeleted = false and lower(g.gradeCode) = lower(:code)
            """)
    boolean existsActiveCode(@Param("code") String code);

    @Query("""
            select count(g) > 0 from JobGrade g
            where g.isDeleted = false
              and lower(g.gradeCode) = lower(:code)
              and g.jobGradeId <> :excludedId
            """)
    boolean existsActiveCodeExcluding(@Param("code") String code,
                                      @Param("excludedId") UUID excludedId);

    @Query("""
            select count(g) > 0 from JobGrade g
            where g.isDeleted = false and g.level = :level
              and (:excludedId is null or g.jobGradeId <> :excludedId)
            """)
    boolean existsActiveLevel(@Param("level") short level,
                              @Param("excludedId") UUID excludedId);

    long countByIsDeletedFalse();
}
