package com.polar.hrms.shift.entity;

import com.polar.hrms.common.persistence.BaseTenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.util.UUID;

/**
 * One working day for a shift. Day 1 is Monday and day 7 is Sunday, matching
 * the organization profile's {@code week_start}. A shift always has at least
 * one row; the service enforces that rule.
 */
@Entity
@Table(name = "shift_working_days", schema = "polar_shift")
public class ShiftWorkingDay extends BaseTenantEntity {

    @Id
    @Column(name = "shift_working_day_id", nullable = false, updatable = false)
    private UUID shiftWorkingDayId;

    @Column(name = "shift_id", nullable = false, updatable = false)
    private UUID shiftId;

    @Column(name = "day_of_week", nullable = false)
    private short dayOfWeek;

    protected ShiftWorkingDay() {
    }

    public ShiftWorkingDay(UUID tenantId, UUID shiftId, int dayOfWeek, UUID actorId) {
        this.shiftWorkingDayId = UUID.randomUUID();
        initializeCommon(tenantId, actorId);
        this.shiftId = shiftId;
        this.dayOfWeek = (short) dayOfWeek;
    }

    public UUID getShiftWorkingDayId() {
        return shiftWorkingDayId;
    }

    public UUID getShiftId() {
        return shiftId;
    }

    public short getDayOfWeek() {
        return dayOfWeek;
    }
}
