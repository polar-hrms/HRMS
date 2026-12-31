package com.polar.hrms.org.repository;

import com.polar.hrms.org.entity.Team;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TeamRepository extends JpaRepository<Team, UUID> {

    @Query("select t from Team t where t.teamId = :id and t.isDeleted = false")
    Optional<Team> findActiveById(@Param("id") UUID id);

    @Query("""
            select t from Team t
            where t.isDeleted = false
              and (coalesce(:q, '') = ''
                   or lower(t.teamName) like :q
                   or lower(t.teamCode) like :q)
              and (:departmentId is null or t.departmentId = :departmentId)
            """)
    Page<Team> search(@Param("q") String q,
                      @Param("departmentId") UUID departmentId,
                      Pageable pageable);

    @Query("select t from Team t where t.isDeleted = false order by t.teamName asc")
    List<Team> findAllActive();

    @Query("""
            select count(t) > 0 from Team t
            where t.isDeleted = false and lower(t.teamCode) = lower(:code)
            """)
    boolean existsActiveCode(@Param("code") String code);

    @Query("""
            select count(t) > 0 from Team t
            where t.isDeleted = false
              and lower(t.teamCode) = lower(:code)
              and t.teamId <> :excludedId
            """)
    boolean existsActiveCodeExcluding(@Param("code") String code,
                                      @Param("excludedId") UUID excludedId);

    @Query("""
            select count(t) > 0 from Team t
            where t.isDeleted = false and t.parentTeamId = :parentId
            """)
    boolean hasActiveChildren(@Param("parentId") UUID parentId);

    long countByDivisionIdAndIsDeletedFalse(UUID divisionId);
}
