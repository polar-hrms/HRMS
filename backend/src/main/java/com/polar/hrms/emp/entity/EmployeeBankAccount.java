package com.polar.hrms.emp.entity;

import com.polar.hrms.common.persistence.BaseTenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "emp_employee_bank_accounts", schema = "polar_emp")
public class EmployeeBankAccount extends BaseTenantEntity {

    @Id
    @Column(name = "bank_account_id", nullable = false, updatable = false)
    private UUID bankAccountId;

    @Column(name = "employee_id", nullable = false, updatable = false)
    private UUID employeeId;

    @Column(name = "account_holder_name", nullable = false, length = 200)
    private String accountHolderName;

    @Column(name = "account_number_encrypted", nullable = false)
    private byte[] accountNumberEncrypted;

    @Column(name = "account_number_masked", nullable = false, length = 32)
    private String accountNumberMasked;

    @Column(name = "ifsc", nullable = false, length = 11)
    private String ifsc;

    @Column(name = "bank_name", nullable = false, length = 150)
    private String bankName;

    @Column(name = "branch", length = 150)
    private String branch;

    @Column(name = "account_type", nullable = false, length = 20)
    private String accountType;

    @Column(name = "is_primary", nullable = false)
    private boolean primary;

    @Column(name = "is_verified", nullable = false)
    private boolean verified;

    @Column(name = "verified_at")
    private Instant verifiedAt;

    @Column(name = "verified_by")
    private UUID verifiedBy;

    protected EmployeeBankAccount() {
    }

    public EmployeeBankAccount(UUID tenantId, UUID employeeId, String accountHolderName,
                               byte[] accountNumberEncrypted, String accountNumberMasked,
                               String ifsc, String bankName, String branch, String accountType,
                               boolean primary, UUID actorId) {
        this.bankAccountId = UUID.randomUUID();
        initializeCommon(tenantId, actorId);
        this.employeeId = employeeId;
        this.accountHolderName = accountHolderName;
        this.accountNumberEncrypted = accountNumberEncrypted;
        this.accountNumberMasked = accountNumberMasked;
        this.ifsc = ifsc;
        this.bankName = bankName;
        this.branch = branch;
        this.accountType = accountType;
        this.primary = primary;
        this.verified = false;
    }

    public void update(String accountHolderName, byte[] accountNumberEncrypted,
                       String accountNumberMasked, String ifsc, String bankName, String branch,
                       String accountType, boolean primary, UUID actorId) {
        this.accountHolderName = accountHolderName;
        this.accountNumberEncrypted = accountNumberEncrypted;
        this.accountNumberMasked = accountNumberMasked;
        this.ifsc = ifsc;
        this.bankName = bankName;
        this.branch = branch;
        this.accountType = accountType;
        this.primary = primary;
        // A changed account number must be re-verified.
        this.verified = false;
        this.verifiedAt = null;
        this.verifiedBy = null;
        touch(actorId);
    }

    public void clearPrimary(UUID actorId) {
        if (primary) {
            primary = false;
            touch(actorId);
        }
    }

    public void verify(UUID actorId) {
        this.verified = true;
        this.verifiedAt = Instant.now();
        this.verifiedBy = actorId;
        touch(actorId);
    }

    public UUID getBankAccountId() {
        return bankAccountId;
    }

    public UUID getEmployeeId() {
        return employeeId;
    }

    public String getAccountHolderName() {
        return accountHolderName;
    }

    public byte[] getAccountNumberEncrypted() {
        return accountNumberEncrypted;
    }

    public String getAccountNumberMasked() {
        return accountNumberMasked;
    }

    public String getIfsc() {
        return ifsc;
    }

    public String getBankName() {
        return bankName;
    }

    public String getBranch() {
        return branch;
    }

    public String getAccountType() {
        return accountType;
    }

    public boolean isPrimary() {
        return primary;
    }

    public boolean isVerified() {
        return verified;
    }

    public Instant getVerifiedAt() {
        return verifiedAt;
    }

    public UUID getVerifiedBy() {
        return verifiedBy;
    }
}
