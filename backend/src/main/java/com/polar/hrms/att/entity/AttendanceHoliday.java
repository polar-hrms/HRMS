package com.polar.hrms.att.entity;

import com.polar.hrms.common.persistence.BaseTenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDate;
import java.util.UUID;

/**
 * Tenant, location, branch, state or establishment-type holiday. A holiday
 * applies to an employee when every non-null scope criterion matches the
 * employee's work location, branch, state or establishment type; all-null
 * scope is tenant-wide.
 */
@Entity
@Table(name = "att_holidays", schema = "polar_att")
public class AttendanceHoliday extends BaseTenantEntity {

    @Id
    @Column(name = "holiday_id", nullable = false, updatable = false)
    private UUID holidayId;

    @Column(name = "holiday_date", nullable = false)
    private LocalDate holidayDate;

    @Column(name = "holiday_name", nullable = false, length = 150)
    private String holidayName;

    @Column(name = "applicable_work_location_id")
    private UUID applicableWorkLocationId;

    @Column(name = "applicable_branch_id")
    private UUID applicableBranchId;

    @Column(name = "applicable_state_id")
    private UUID applicableStateId;

    @Column(name = "applicable_state", length = 100)
    private String applicableState;

    @Column(name = "applicable_establishment_type_id")
    private UUID applicableEstablishmentTypeId;

    @Column(name = "description")
    private String description;

    @Column(name = "holiday_type", nullable = false, length = 20)
    private String holidayType;

    protected AttendanceHoliday() {
    }

    public AttendanceHoliday(
            UUID tenantId,
            LocalDate holidayDate,
            String holidayName,
            UUID applicableWorkLocationId,
            UUID applicableBranchId,
            UUID applicableStateId,
            String applicableState,
            UUID applicableEstablishmentTypeId,
            String description,
            String holidayType,
            UUID actorId) {
        this.holidayId = UUID.randomUUID();
        initializeCommon(tenantId, actorId);
        this.holidayDate = holidayDate;
        this.holidayName = holidayName;
        this.applicableWorkLocationId = applicableWorkLocationId;
        this.applicableBranchId = applicableBranchId;
        this.applicableStateId = applicableStateId;
        this.applicableState = applicableState;
        this.applicableEstablishmentTypeId = applicableEstablishmentTypeId;
        this.description = description;
        this.holidayType = holidayType;
    }

    public void update(
            LocalDate holidayDate,
            String holidayName,
            UUID applicableWorkLocationId,
            UUID applicableBranchId,
            UUID applicableStateId,
            String applicableState,
            UUID applicableEstablishmentTypeId,
            String description,
            String holidayType,
            UUID actorId) {
        this.holidayDate = holidayDate;
        this.holidayName = holidayName;
        this.applicableWorkLocationId = applicableWorkLocationId;
        this.applicableBranchId = applicableBranchId;
        this.applicableStateId = applicableStateId;
        this.applicableState = applicableState;
        this.applicableEstablishmentTypeId = applicableEstablishmentTypeId;
        this.description = description;
        this.holidayType = holidayType;
        touch(actorId);
    }

    public UUID getHolidayId() {
        return holidayId;
    }

    public LocalDate getHolidayDate() {
        return holidayDate;
    }

    public String getHolidayName() {
        return holidayName;
    }

    public UUID getApplicableWorkLocationId() {
        return applicableWorkLocationId;
    }

    public UUID getApplicableBranchId() {
        return applicableBranchId;
    }

    public UUID getApplicableStateId() {
        return applicableStateId;
    }

    public String getApplicableState() {
        return applicableState;
    }

    public UUID getApplicableEstablishmentTypeId() {
        return applicableEstablishmentTypeId;
    }

    public String getDescription() {
        return description;
    }

    public String getHolidayType() {
        return holidayType;
    }
}
