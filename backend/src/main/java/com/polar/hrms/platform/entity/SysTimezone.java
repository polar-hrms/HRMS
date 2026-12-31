package com.polar.hrms.platform.entity;

import com.polar.hrms.common.persistence.SysReferenceEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.util.UUID;

@Entity
@Table(name = "sys_timezones", schema = "polar_sys")
public class SysTimezone extends SysReferenceEntity {

    @Id
    @Column(name = "timezone_id", nullable = false, updatable = false)
    private UUID timezoneId;

    @Column(name = "zone_name", nullable = false, length = 60)
    private String zoneName;

    @Column(name = "display_name", nullable = false, length = 120)
    private String displayName;

    @Column(name = "utc_offset", nullable = false, length = 10)
    private String utcOffset;

    @Column(name = "dst_flag", nullable = false)
    private boolean dstFlag;

    @Column(name = "is_default", nullable = false)
    private boolean isDefault;

    protected SysTimezone() {
    }

    public UUID getTimezoneId() {
        return timezoneId;
    }

    public String getZoneName() {
        return zoneName;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getUtcOffset() {
        return utcOffset;
    }

    public boolean isDstFlag() {
        return dstFlag;
    }

    public boolean isDefault() {
        return isDefault;
    }
}
