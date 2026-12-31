package com.polar.hrms.att.entity;

import com.polar.hrms.common.persistence.BaseTenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;

/**
 * One employee's attendance for one attendance date.
 *
 * <p>The attendance date is the date on which the shift starts (D-33). The
 * expected shift window and calculated metrics are snapshotted on the row so a
 * later shift-definition change cannot rewrite historical attendance.</p>
 */
@Entity
@Table(name = "att_records", schema = "polar_att")
public class AttendanceRecord extends BaseTenantEntity {

    public static final String STATUS_PRESENT = "PRESENT";
    public static final String STATUS_ABSENT = "ABSENT";
    public static final String STATUS_HALF_DAY = "HALF_DAY";
    public static final String STATUS_WEEKLY_OFF = "WEEKLY_OFF";
    public static final String STATUS_HOLIDAY = "HOLIDAY";
    public static final String STATUS_ON_LEAVE = "ON_LEAVE";
    public static final String STATUS_WORK_FROM_HOME = "WORK_FROM_HOME";
    public static final String STATUS_NOT_MARKED = "NOT_MARKED";

    public static final String SOURCE_SELF_WEB = "SELF_WEB";
    public static final String SOURCE_SELF_MOBILE = "SELF_MOBILE";
    public static final String SOURCE_KIOSK = "KIOSK";
    public static final String SOURCE_BIOMETRIC = "BIOMETRIC";
    public static final String SOURCE_API = "API";
    public static final String SOURCE_HR_MANUAL = "HR_MANUAL";

    /** Backward-compatible aliases for the Phase 6 call sites. */
    public static final String SOURCE_SELF = SOURCE_SELF_WEB;
    public static final String SOURCE_HR = SOURCE_HR_MANUAL;

    @Id
    @Column(name = "attendance_id", nullable = false, updatable = false)
    private UUID attendanceId;

    @Column(name = "employee_id", nullable = false, updatable = false)
    private UUID employeeId;

    @Column(name = "attendance_date", nullable = false, updatable = false)
    private LocalDate attendanceDate;

    @Column(name = "attendance_status", nullable = false, length = 20)
    private String attendanceStatus;

    @Column(name = "shift_id")
    private UUID shiftId;

    @Column(name = "shift_code", length = 40)
    private String shiftCode;

    @Column(name = "shift_name", length = 150)
    private String shiftName;

    @Column(name = "shift_start_time")
    private LocalTime shiftStartTime;

    @Column(name = "shift_end_time")
    private LocalTime shiftEndTime;

    @Column(name = "shift_is_overnight")
    private Boolean shiftIsOvernight;

    @Column(name = "expected_start_at")
    private Instant expectedStartAt;

    @Column(name = "expected_end_at")
    private Instant expectedEndAt;

    @Column(name = "check_in_at")
    private Instant checkInAt;

    @Column(name = "check_out_at")
    private Instant checkOutAt;

    @Column(name = "check_in_source", length = 40)
    private String checkInSource;

    @Column(name = "check_out_source", length = 40)
    private String checkOutSource;

    @Column(name = "check_in_punch_type_id")
    private UUID checkInPunchTypeId;

    @Column(name = "check_out_punch_type_id")
    private UUID checkOutPunchTypeId;

    @Column(name = "break_minutes", nullable = false)
    private int breakMinutes;

    @Column(name = "worked_minutes")
    private Integer workedMinutes;

    @Column(name = "late_minutes", nullable = false)
    private int lateMinutes;

    @Column(name = "early_departure_minutes", nullable = false)
    private int earlyDepartureMinutes;

    protected AttendanceRecord() {
    }

    public AttendanceRecord(UUID tenantId, UUID employeeId, LocalDate attendanceDate, UUID actorId) {
        this.attendanceId = UUID.randomUUID();
        initializeCommon(tenantId, actorId);
        this.employeeId = employeeId;
        this.attendanceDate = attendanceDate;
        this.attendanceStatus = STATUS_NOT_MARKED;
        this.breakMinutes = 0;
        this.lateMinutes = 0;
        this.earlyDepartureMinutes = 0;
    }

    public void applySnapshot(
            UUID shiftId,
            String shiftCode,
            String shiftName,
            LocalTime shiftStartTime,
            LocalTime shiftEndTime,
            Boolean shiftIsOvernight,
            Instant expectedStartAt,
            Instant expectedEndAt,
            int breakMinutes) {
        this.shiftId = shiftId;
        this.shiftCode = shiftCode;
        this.shiftName = shiftName;
        this.shiftStartTime = shiftStartTime;
        this.shiftEndTime = shiftEndTime;
        this.shiftIsOvernight = shiftIsOvernight;
        this.expectedStartAt = expectedStartAt;
        this.expectedEndAt = expectedEndAt;
        this.breakMinutes = breakMinutes;
    }

    /**
     * Applies the authoritative calculated state. Callers must enforce the
     * status/time matrix before invoking this method.
     */
    public void applyValues(
            String attendanceStatus,
            Instant checkInAt,
            Instant checkOutAt,
            String checkInSource,
            String checkOutSource,
            Integer workedMinutes,
            int lateMinutes,
            int earlyDepartureMinutes,
            String remarks,
            UUID actorId) {
        this.attendanceStatus = attendanceStatus;
        this.checkInAt = checkInAt;
        this.checkOutAt = checkOutAt;
        this.checkInSource = checkInSource;
        this.checkOutSource = checkOutSource;
        this.workedMinutes = workedMinutes;
        this.lateMinutes = lateMinutes;
        this.earlyDepartureMinutes = earlyDepartureMinutes;
        this.setRemarks(remarks);
        touch(actorId);
    }

    /** Links the governed punch-type masters while keeping the code snapshot. */
    public void linkPunchTypes(UUID checkInPunchTypeId, UUID checkOutPunchTypeId) {
        this.checkInPunchTypeId = checkInPunchTypeId;
        this.checkOutPunchTypeId = checkOutPunchTypeId;
    }

    public UUID getAttendanceId() {
        return attendanceId;
    }

    public UUID getEmployeeId() {
        return employeeId;
    }

    public LocalDate getAttendanceDate() {
        return attendanceDate;
    }

    public String getAttendanceStatus() {
        return attendanceStatus;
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

    public LocalTime getShiftStartTime() {
        return shiftStartTime;
    }

    public LocalTime getShiftEndTime() {
        return shiftEndTime;
    }

    public Boolean getShiftIsOvernight() {
        return shiftIsOvernight;
    }

    public Instant getExpectedStartAt() {
        return expectedStartAt;
    }

    public Instant getExpectedEndAt() {
        return expectedEndAt;
    }

    public Instant getCheckInAt() {
        return checkInAt;
    }

    public Instant getCheckOutAt() {
        return checkOutAt;
    }

    public String getCheckInSource() {
        return checkInSource;
    }

    public String getCheckOutSource() {
        return checkOutSource;
    }

    public UUID getCheckInPunchTypeId() {
        return checkInPunchTypeId;
    }

    public UUID getCheckOutPunchTypeId() {
        return checkOutPunchTypeId;
    }

    public int getBreakMinutes() {
        return breakMinutes;
    }

    public Integer getWorkedMinutes() {
        return workedMinutes;
    }

    public int getLateMinutes() {
        return lateMinutes;
    }

    public int getEarlyDepartureMinutes() {
        return earlyDepartureMinutes;
    }
}
