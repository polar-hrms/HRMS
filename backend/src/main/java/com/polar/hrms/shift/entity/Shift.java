package com.polar.hrms.shift.entity;

import com.polar.hrms.common.persistence.BaseTenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalTime;
import java.util.UUID;

/**
 * A shift definition.
 *
 * <p>{@code is_overnight} is a database-generated column. It is intentionally
 * not mapped as a writable field; the entity derives the same value from the
 * start and end times so responses are correct immediately after a write. A
 * shift ending at or before its start time ends on the next calendar day and
 * is never normalized (for example 22:00 -> 06:00 stays 22:00 -> 06:00).</p>
 */
@Entity
@Table(name = "shift_shifts", schema = "polar_shift")
public class Shift extends BaseTenantEntity {

    @Id
    @Column(name = "shift_id", nullable = false, updatable = false)
    private UUID shiftId;

    @Column(name = "shift_code", nullable = false, length = 40)
    private String shiftCode;

    @Column(name = "shift_name", nullable = false, length = 150)
    private String shiftName;

    @Column(name = "start_time", nullable = false)
    private LocalTime startTime;

    @Column(name = "end_time", nullable = false)
    private LocalTime endTime;

    @Column(name = "break_duration_minutes", nullable = false)
    private int breakDurationMinutes;

    @Column(name = "grace_period_minutes", nullable = false)
    private int gracePeriodMinutes;

    @Column(name = "applicable_work_location_id")
    private UUID applicableWorkLocationId;

    @Column(name = "applicable_department_id")
    private UUID applicableDepartmentId;

    @Column(name = "description")
    private String description;

    protected Shift() {
    }

    public Shift(
            UUID tenantId,
            String shiftCode,
            String shiftName,
            LocalTime startTime,
            LocalTime endTime,
            int breakDurationMinutes,
            int gracePeriodMinutes,
            UUID applicableWorkLocationId,
            UUID applicableDepartmentId,
            String description,
            UUID actorId) {
        this.shiftId = UUID.randomUUID();
        initializeCommon(tenantId, actorId);
        this.shiftCode = shiftCode;
        this.shiftName = shiftName;
        this.startTime = startTime;
        this.endTime = endTime;
        this.breakDurationMinutes = breakDurationMinutes;
        this.gracePeriodMinutes = gracePeriodMinutes;
        this.applicableWorkLocationId = applicableWorkLocationId;
        this.applicableDepartmentId = applicableDepartmentId;
        this.description = description;
    }

    public void update(
            String shiftCode,
            String shiftName,
            LocalTime startTime,
            LocalTime endTime,
            int breakDurationMinutes,
            int gracePeriodMinutes,
            UUID applicableWorkLocationId,
            UUID applicableDepartmentId,
            String description,
            UUID actorId) {
        this.shiftCode = shiftCode;
        this.shiftName = shiftName;
        this.startTime = startTime;
        this.endTime = endTime;
        this.breakDurationMinutes = breakDurationMinutes;
        this.gracePeriodMinutes = gracePeriodMinutes;
        this.applicableWorkLocationId = applicableWorkLocationId;
        this.applicableDepartmentId = applicableDepartmentId;
        this.description = description;
        touch(actorId);
    }

    /**
     * Mirrors the generated {@code is_overnight = end_time <= start_time}
     * expression.
     */
    public boolean isOvernight() {
        return !endTime.isAfter(startTime);
    }

    public UUID getShiftId() {
        return shiftId;
    }

    public String getShiftCode() {
        return shiftCode;
    }

    public String getShiftName() {
        return shiftName;
    }

    public LocalTime getStartTime() {
        return startTime;
    }

    public LocalTime getEndTime() {
        return endTime;
    }

    public int getBreakDurationMinutes() {
        return breakDurationMinutes;
    }

    public int getGracePeriodMinutes() {
        return gracePeriodMinutes;
    }

    public UUID getApplicableWorkLocationId() {
        return applicableWorkLocationId;
    }

    public UUID getApplicableDepartmentId() {
        return applicableDepartmentId;
    }

    public String getDescription() {
        return description;
    }
}
