package com.polar.hrms.att.entity;

import com.polar.hrms.common.persistence.BaseTenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/**
 * One attendance period lock episode (D-36). Reopening marks the episode
 * closed; a later re-lock inserts a new episode so the lock/reopen trail is
 * retained.
 */
@Entity
@Table(name = "att_period_locks", schema = "polar_att")
public class AttendancePeriodLock extends BaseTenantEntity {

    @Id
    @Column(name = "period_lock_id", nullable = false, updatable = false)
    private UUID periodLockId;

    @Column(name = "lock_year", nullable = false)
    private short lockYear;

    @Column(name = "lock_month", nullable = false)
    private short lockMonth;

    @Column(name = "locked", nullable = false)
    private boolean locked;

    @Column(name = "locked_at", nullable = false)
    private Instant lockedAt;

    @Column(name = "locked_by", nullable = false)
    private UUID lockedBy;

    @Column(name = "reopened_at")
    private Instant reopenedAt;

    @Column(name = "reopened_by")
    private UUID reopenedBy;

    protected AttendancePeriodLock() {
    }

    public AttendancePeriodLock(UUID tenantId, int year, int month, UUID actorId) {
        this.periodLockId = UUID.randomUUID();
        initializeCommon(tenantId, actorId);
        this.lockYear = (short) year;
        this.lockMonth = (short) month;
        this.locked = true;
        this.lockedAt = Instant.now();
        this.lockedBy = actorId;
    }

    public void reopen(UUID actorId) {
        this.locked = false;
        this.reopenedAt = Instant.now();
        this.reopenedBy = actorId;
        touch(actorId);
    }

    public UUID getPeriodLockId() {
        return periodLockId;
    }

    public short getLockYear() {
        return lockYear;
    }

    public short getLockMonth() {
        return lockMonth;
    }

    public boolean isLocked() {
        return locked;
    }

    public Instant getLockedAt() {
        return lockedAt;
    }

    public UUID getLockedBy() {
        return lockedBy;
    }

    public Instant getReopenedAt() {
        return reopenedAt;
    }

    public UUID getReopenedBy() {
        return reopenedBy;
    }
}
