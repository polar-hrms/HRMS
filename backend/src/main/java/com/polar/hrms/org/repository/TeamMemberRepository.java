package com.polar.hrms.org.repository;

import com.polar.hrms.org.entity.TeamMember;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TeamMemberRepository extends JpaRepository<TeamMember, UUID> {

    @Query("""
            select m from TeamMember m
            where m.teamMemberId = :id and m.isDeleted = false
            """)
    Optional<TeamMember> findActiveById(@Param("id") UUID id);

    @Query("""
            select m from TeamMember m
            where m.teamId = :teamId and m.isDeleted = false
            order by m.role asc, m.effectiveFrom asc
            """)
    List<TeamMember> findActiveByTeam(@Param("teamId") UUID teamId);

    @Query("""
            select m from TeamMember m
            where m.teamId = :teamId and m.employeeId = :employeeId
              and m.isDeleted = false and m.effectiveTo is null
            """)
    Optional<TeamMember> findOpenMembership(@Param("teamId") UUID teamId,
                                            @Param("employeeId") UUID employeeId);

    @Query("""
            select count(m) > 0 from TeamMember m
            where m.teamId = :teamId and m.isDeleted = false
            """)
    boolean hasActiveMembers(@Param("teamId") UUID teamId);
}
