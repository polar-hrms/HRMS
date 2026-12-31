package com.polar.hrms.platform.entity;

import com.polar.hrms.common.persistence.CodedMasterEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.util.UUID;

@Entity
@Table(name = "sys_attendance_statuses", schema = "polar_sys")
public class SysAttendanceStatus extends CodedMasterEntity {

    @Id
    @Column(name = "attendance_status_id", nullable = false, updatable = false)
    private UUID attendanceStatusId;

    @Column(name = "counts_as_present", nullable = false)
    private boolean countsAsPresent;

    protected SysAttendanceStatus() {
    }

    public SysAttendanceStatus(String code, String name, boolean countsAsPresent, int sortOrder, UUID actorId) {
        this.attendanceStatusId = UUID.randomUUID();
        initializeCoded(code, name, sortOrder, actorId);
        this.countsAsPresent = countsAsPresent;
    }

    public void update(String code, String name, boolean countsAsPresent, int sortOrder,
                       boolean active, UUID actorId) {
        updateCoded(code, name, sortOrder, active, actorId);
        this.countsAsPresent = countsAsPresent;
    }

    public UUID getAttendanceStatusId() {
        return attendanceStatusId;
    }

    public boolean isCountsAsPresent() {
        return countsAsPresent;
    }
}
