package com.polar.hrms.platform.entity;

import com.polar.hrms.common.persistence.SysReferenceEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.util.UUID;

@Entity
@Table(name = "sys_date_formats", schema = "polar_sys")
public class SysDateFormat extends SysReferenceEntity {

    @Id
    @Column(name = "date_format_id", nullable = false, updatable = false)
    private UUID dateFormatId;

    @Column(name = "code", nullable = false, length = 20)
    private String code;

    @Column(name = "pattern", nullable = false, length = 30)
    private String pattern;

    @Column(name = "example", nullable = false, length = 30)
    private String example;

    @Column(name = "is_default", nullable = false)
    private boolean isDefault;

    protected SysDateFormat() {
    }

    public UUID getDateFormatId() {
        return dateFormatId;
    }

    public String getCode() {
        return code;
    }

    public String getPattern() {
        return pattern;
    }

    public String getExample() {
        return example;
    }

    public boolean isDefault() {
        return isDefault;
    }
}
