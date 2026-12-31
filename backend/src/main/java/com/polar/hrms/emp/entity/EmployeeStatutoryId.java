package com.polar.hrms.emp.entity;

import com.polar.hrms.common.persistence.BaseTenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "emp_employee_statutory_ids", schema = "polar_emp")
public class EmployeeStatutoryId extends BaseTenantEntity {

    @Id
    @Column(name = "statutory_id_id", nullable = false, updatable = false)
    private UUID statutoryIdId;

    @Column(name = "employee_id", nullable = false, updatable = false)
    private UUID employeeId;

    @Column(name = "id_type", nullable = false, length = 30)
    private String idType;

    @Column(name = "id_value_encrypted", nullable = false)
    private byte[] idValueEncrypted;

    @Column(name = "masked_value", nullable = false, length = 32)
    private String maskedValue;

    @Column(name = "verification_status", nullable = false, length = 20)
    private String verificationStatus;

    @Column(name = "verified_at")
    private Instant verifiedAt;

    @Column(name = "verified_by")
    private UUID verifiedBy;

    @Column(name = "source", nullable = false, length = 20)
    private String source;

    protected EmployeeStatutoryId() {
    }

    public EmployeeStatutoryId(UUID tenantId, UUID employeeId, String idType,
                               byte[] idValueEncrypted, String maskedValue, String source,
                               UUID actorId) {
        this.statutoryIdId = UUID.randomUUID();
        initializeCommon(tenantId, actorId);
        this.employeeId = employeeId;
        this.idType = idType;
        this.idValueEncrypted = idValueEncrypted;
        this.maskedValue = maskedValue;
        this.verificationStatus = "UNVERIFIED";
        this.source = source;
    }

    public void updateValue(byte[] idValueEncrypted, String maskedValue, String source,
                            UUID actorId) {
        this.idValueEncrypted = idValueEncrypted;
        this.maskedValue = maskedValue;
        this.source = source;
        this.verificationStatus = "UNVERIFIED";
        this.verifiedAt = null;
        this.verifiedBy = null;
        touch(actorId);
    }

    public void verify(UUID actorId) {
        this.verificationStatus = "VERIFIED";
        this.verifiedAt = Instant.now();
        this.verifiedBy = actorId;
        touch(actorId);
    }

    public UUID getStatutoryIdId() {
        return statutoryIdId;
    }

    public UUID getEmployeeId() {
        return employeeId;
    }

    public String getIdType() {
        return idType;
    }

    public byte[] getIdValueEncrypted() {
        return idValueEncrypted;
    }

    public String getMaskedValue() {
        return maskedValue;
    }

    public String getVerificationStatus() {
        return verificationStatus;
    }

    public Instant getVerifiedAt() {
        return verifiedAt;
    }

    public UUID getVerifiedBy() {
        return verifiedBy;
    }

    public String getSource() {
        return source;
    }
}
