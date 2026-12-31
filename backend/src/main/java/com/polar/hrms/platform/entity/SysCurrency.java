package com.polar.hrms.platform.entity;

import com.polar.hrms.common.persistence.SysReferenceEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.util.UUID;

@Entity
@Table(name = "sys_currencies", schema = "polar_sys")
public class SysCurrency extends SysReferenceEntity {

    @Id
    @Column(name = "currency_id", nullable = false, updatable = false)
    private UUID currencyId;

    @Column(name = "iso_code", nullable = false, length = 3)
    private String isoCode;

    @Column(name = "numeric_code")
    private Short numericCode;

    @Column(name = "name", nullable = false, length = 100)
    private String name;

    @Column(name = "symbol", length = 10)
    private String symbol;

    @Column(name = "decimal_digits", nullable = false)
    private short decimalDigits;

    @Column(name = "is_default", nullable = false)
    private boolean isDefault;

    protected SysCurrency() {
    }

    public UUID getCurrencyId() {
        return currencyId;
    }

    public String getIsoCode() {
        return isoCode;
    }

    public String getName() {
        return name;
    }

    public String getSymbol() {
        return symbol;
    }

    public short getDecimalDigits() {
        return decimalDigits;
    }

    public boolean isDefault() {
        return isDefault;
    }
}
