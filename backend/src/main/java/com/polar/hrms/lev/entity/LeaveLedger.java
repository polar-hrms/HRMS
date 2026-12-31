package com.polar.hrms.lev.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Append-only leave ledger entry. Reduced common columns are intentional; the
 * database trigger rejects UPDATE and DELETE.
 */
@Entity
@Table(name = "lev_leave_ledger", schema = "polar_lev")
public class LeaveLedger {

    public static final String ENTRY_OPENING = "OPENING";
    public static final String ENTRY_ACCRUAL = "ACCRUAL";
    public static final String ENTRY_DEDUCTION = "DEDUCTION";
    public static final String ENTRY_REFUND = "REFUND";
    public static final String ENTRY_ADJUSTMENT = "ADJUSTMENT";
    public static final String ENTRY_CARRY_FORWARD_IN = "CARRY_FORWARD_IN";
    public static final String ENTRY_CARRY_FORWARD_OUT = "CARRY_FORWARD_OUT";
    public static final String ENTRY_EXPIRY = "EXPIRY";
    public static final String ENTRY_ENCASHMENT = "ENCASHMENT";

    public static final String REFERENCE_LEAVE_REQUEST = "LEAVE_REQUEST";
    public static final String REFERENCE_MANUAL = "MANUAL";
    public static final String REFERENCE_SYSTEM = "SYSTEM";
    public static final String REFERENCE_ENCASHMENT_REQUEST = "ENCASHMENT_REQUEST";

    @Id
    @Column(name = "leave_ledger_id", nullable = false, updatable = false)
    private UUID leaveLedgerId;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "employee_id", nullable = false, updatable = false)
    private UUID employeeId;

    @Column(name = "leave_type_id", nullable = false, updatable = false)
    private UUID leaveTypeId;

    @Column(name = "balance_year", nullable = false, updatable = false)
    private int balanceYear;

    @Column(name = "entry_type", nullable = false, length = 30, updatable = false)
    private String entryType;

    @Column(name = "amount_days", nullable = false, precision = 6, scale = 2, updatable = false)
    private BigDecimal amountDays;

    @Column(name = "reference_type", length = 30, updatable = false)
    private String referenceType;

    @Column(name = "reference_id", updatable = false)
    private UUID referenceId;

    @Column(name = "effective_date", nullable = false, updatable = false)
    private LocalDate effectiveDate;

    @Column(name = "notes", updatable = false)
    private String notes;

    @Column(name = "created_by", nullable = false, updatable = false)
    private UUID createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "row_version", nullable = false, updatable = false)
    private long rowVersion;

    @Column(name = "remarks", updatable = false)
    private String remarks;

    protected LeaveLedger() {
    }

    public LeaveLedger(
            UUID tenantId,
            UUID employeeId,
            UUID leaveTypeId,
            int balanceYear,
            String entryType,
            BigDecimal amountDays,
            String referenceType,
            UUID referenceId,
            LocalDate effectiveDate,
            String notes,
            UUID actorId) {
        this.leaveLedgerId = UUID.randomUUID();
        this.tenantId = tenantId;
        this.employeeId = employeeId;
        this.leaveTypeId = leaveTypeId;
        this.balanceYear = balanceYear;
        this.entryType = entryType;
        this.amountDays = amountDays;
        this.referenceType = referenceType;
        this.referenceId = referenceId;
        this.effectiveDate = effectiveDate;
        this.notes = notes;
        this.createdBy = actorId;
        this.createdAt = Instant.now();
        this.rowVersion = 1;
    }

    public UUID getLeaveLedgerId() {
        return leaveLedgerId;
    }

    public UUID getTenantId() {
        return tenantId;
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

    public String getEntryType() {
        return entryType;
    }

    public BigDecimal getAmountDays() {
        return amountDays;
    }

    public String getReferenceType() {
        return referenceType;
    }

    public UUID getReferenceId() {
        return referenceId;
    }

    public LocalDate getEffectiveDate() {
        return effectiveDate;
    }

    public String getNotes() {
        return notes;
    }

    public UUID getCreatedBy() {
        return createdBy;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public long getRowVersion() {
        return rowVersion;
    }

    public String getRemarks() {
        return remarks;
    }
}
