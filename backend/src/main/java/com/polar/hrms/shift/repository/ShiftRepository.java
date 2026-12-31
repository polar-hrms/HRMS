package com.polar.hrms.shift.repository;

import com.polar.hrms.shift.entity.Shift;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface ShiftRepository extends JpaRepository<Shift, UUID> {

    @Query("select s from Shift s where s.shiftId = :id and s.isDeleted = false")
    Optional<Shift> findActiveById(@Param("id") UUID id);

    @Query("""
            select s from Shift s
            where s.isDeleted = false
              and (coalesce(:q, '') = ''
                   or lower(s.shiftName) like :q
                   or lower(s.shiftCode) like :q)
              and (:active is null or s.isActive = :active)
              and (:applicableWorkLocationId is null
                   or s.applicableWorkLocationId = :applicableWorkLocationId)
            """)
    Page<Shift> search(
            @Param("q") String q,
            @Param("active") Boolean active,
            @Param("applicableWorkLocationId") UUID applicableWorkLocationId,
            Pageable pageable);

    @Query("""
            select count(s) > 0 from Shift s
            where s.isDeleted = false and lower(s.shiftCode) = lower(:code)
            """)
    boolean existsActiveCode(@Param("code") String code);

    @Query("""
            select count(s) > 0 from Shift s
            where s.isDeleted = false
              and lower(s.shiftCode) = lower(:code)
              and s.shiftId <> :excludedId
            """)
    boolean existsActiveCodeExcluding(
            @Param("code") String code,
            @Param("excludedId") UUID excludedId);

    /** Dashboard setup checklist (DASH-005): one scalar count, never a list. */
    long countByIsDeletedFalse();
}
