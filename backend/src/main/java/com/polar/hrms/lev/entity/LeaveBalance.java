package com.polar.hrms.lev.entity;

import com.polar.hrms.common.persistence.BaseTenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Cached yearly leave balance. The authoritative value is the sum of the
 * ledger; the service recomputes {@code balance_days} from the ledger after
 * every entry (D-42).
 */
@Entity
@Table(name = "lev_leave_balances", schema = "polar_lev")
public class LeaveBalance extends BaseTenantEntity {

    @Id
    @Column(name = "leave_balance_id", nullable = false, updatable = false)
    private UUID leaveBalanceId;

    @Column(name = "employee_id", nullable = false, updatable = false)
    private UUID employeeId;

    @Column(name = "leave_type_id", nullable = false, updatable = false)
    private UUID leaveTypeId;

    @Column(name = "balance_year", nullable = false, updatable = false)
    private int balanceYear;

    @Column(name = "opening_days", nullable = false, precision = 6, scale = 2)
    private BigDecimal openingDays;

    @Column(name = "accrued_days", nullable = false, precision = 6, scale = 2)
    private BigDecimal accruedDays;

    @Column(name = "used_days", nullable = false, precision = 6, scale = 2)
    private BigDecimal usedDays;

    @Column(name = "adjusted_days", nullable = false, precision = 6, scale = 2)
    private BigDecimal adjustedDays;

    @Column(name = "carried_forward_days", nullable = false, precision = 6, scale = 2)
    private BigDecimal carriedForwardDays;

    @Column(name = "balance_days", nullable = false, precision = 6, scale = 2)
    private BigDecimal balanceDays;

    protected LeaveBalance() {
    }

    public LeaveBalance(
            UUID tenantId,
            UUID employeeId,
            UUID leaveTypeId,
            int balanceYear,
            BigDecimal openingDays,
            UUID actorId) {
        this.leaveBalanceId = UUID.randomUUID();
        initializeCommon(tenantId, actorId);
        this.employeeId = employeeId;
        this.leaveTypeId = leaveTypeId;
        this.balanceYear = balanceYear;
        this.openingDays = openingDays;
        this.accruedDays = BigDecimal.ZERO;
        this.usedDays = BigDecimal.ZERO;
        this.adjustedDays = BigDecimal.ZERO;
        this.carriedForwardDays = BigDecimal.ZERO;
        this.balanceDays = openingDays;
    }

    public void addUsedDays(BigDecimal days, UUID actorId) {
        this.usedDays = this.usedDays.add(days);
        touch(actorId);
    }

    public void removeUsedDays(BigDecimal days, UUID actorId) {
        this.usedDays = this.usedDays.subtract(days);
        touch(actorId);
    }

    public void addAdjustedDays(BigDecimal days, UUID actorId) {
        this.adjustedDays = this.adjustedDays.add(days);
        touch(actorId);
    }

    public void addAccruedDays(BigDecimal days, UUID actorId) {
        this.accruedDays = this.accruedDays.add(days);
        touch(actorId);
    }

    public void addCarriedForwardDays(BigDecimal days, UUID actorId) {
        this.carriedForwardDays = this.carriedForwardDays.add(days);
        touch(actorId);
    }

    public void setBalanceFromLedger(BigDecimal ledgerTotal, UUID actorId) {
        this.balanceDays = ledgerTotal;
        touch(actorId);
    }

    public UUID getLeaveBalanceId() {
        return leaveBalanceId;
    }

    public UUID getEmployeeId() {
        return employeeId;
    }

    public UUID getLeaveTypeId() {
        return leaveTypeId;
    }

    public int getBalanceYear() {
        return balanceYear;
    }

    public BigDecimal getOpeningDays() {
        return openingDays;
    }

    public BigDecimal getAccruedDays() {
        return accruedDays;
    }

    public BigDecimal getUsedDays() {
        return usedDays;
    }

    public BigDecimal getAdjustedDays() {
        return adjustedDays;
    }

    public BigDecimal getCarriedForwardDays() {
        return carriedForwardDays;
    }

    public BigDecimal getBalanceDays() {
        return balanceDays;
    }
}
