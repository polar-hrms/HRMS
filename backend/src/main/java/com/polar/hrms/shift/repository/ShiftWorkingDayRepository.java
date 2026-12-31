package com.polar.hrms.shift.repository;

import com.polar.hrms.shift.entity.ShiftWorkingDay;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface ShiftWorkingDayRepository extends JpaRepository<ShiftWorkingDay, UUID> {

    @Query("""
            select w from ShiftWorkingDay w
            where w.shiftId in :shiftIds
            order by w.shiftId asc, w.dayOfWeek asc
            """)
    List<ShiftWorkingDay> findByShiftIds(@Param("shiftIds") Collection<UUID> shiftIds);

    /**
     * Working days are configuration, not history. They are replaced as a set
     * when a shift is updated, so a physical delete avoids soft-delete rows
     * blocking the tenant-scoped unique key on re-insert.
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("delete from ShiftWorkingDay w where w.shiftId = :shiftId")
    int deleteByShiftId(@Param("shiftId") UUID shiftId);

    boolean existsByShiftIdAndDayOfWeekAndIsDeletedFalse(
            UUID shiftId, int dayOfWeek);
}
