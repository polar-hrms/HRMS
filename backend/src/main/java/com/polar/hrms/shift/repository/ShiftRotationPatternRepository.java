package com.polar.hrms.shift.repository;

import com.polar.hrms.shift.entity.ShiftRotationPattern;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ShiftRotationPatternRepository
        extends JpaRepository<ShiftRotationPattern, UUID> {

    @Query("""
            select p from ShiftRotationPattern p
            where p.isDeleted = false
            order by p.patternName asc
            """)
    List<ShiftRotationPattern> findAllVisible();

    @Query("""
            select p from ShiftRotationPattern p
            where p.rotationPatternId = :id and p.isDeleted = false
            """)
    Optional<ShiftRotationPattern> findActiveById(@Param("id") UUID id);

    @Query("""
            select count(p) > 0 from ShiftRotationPattern p
            where p.isDeleted = false and lower(p.patternCode) = lower(:code)
              and (cast(:excludedId as uuid) is null
                   or p.rotationPatternId <> :excludedId)
            """)
    boolean existsActiveCode(
            @Param("code") String code,
            @Param("excludedId") UUID excludedId);
}
