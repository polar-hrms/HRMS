package com.polar.hrms.org.entity;

import com.polar.hrms.common.persistence.BaseTenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.util.UUID;

@Entity
@Table(name = "org_employment_types", schema = "polar_org")
public class EmploymentType extends BaseTenantEntity {

    @Id
    @Column(name = "employment_type_id", nullable = false, updatable = false)
    private UUID employmentTypeId;

    @Column(name = "employment_type_code", nullable = false, length = 40)
    private String employmentTypeCode;

    @Column(name = "employment_type_name", nullable = false, length = 100)
    private String employmentTypeName;

    @Column(name = "description")
    private String description;

    /* Phase 12 probation configuration (V49); managed through the employment
       type settings screen in a later phase. */
    @Column(name = "probation_period_months", nullable = false)
    private short probationPeriodMonths;

    @Column(name = "confirmation_review_before_days", nullable = false)
    private short confirmationReviewBeforeDays;

    @Column(name = "auto_confirm_enabled", nullable = false)
    private boolean autoConfirmEnabled;

    protected EmploymentType() {
    }

    public EmploymentType(
            UUID tenantId,
            String employmentTypeCode,
            String employmentTypeName,
            String description,
            UUID actorId) {
        this.employmentTypeId = UUID.randomUUID();
        initializeCommon(tenantId, actorId);
        this.employmentTypeCode = employmentTypeCode;
        this.employmentTypeName = employmentTypeName;
        this.description = description;
    }

    public void update(
            String employmentTypeCode,
            String employmentTypeName,
            String description,
            UUID actorId) {
        this.employmentTypeCode = employmentTypeCode;
        this.employmentTypeName = employmentTypeName;
        this.description = description;
        touch(actorId);
    }

    public void configureProbation(short probationPeriodMonths, boolean autoConfirmEnabled,
                                   UUID actorId) {
        this.probationPeriodMonths = probationPeriodMonths;
        this.autoConfirmEnabled = autoConfirmEnabled;
        touch(actorId);
    }

    public UUID getEmploymentTypeId() {
        return employmentTypeId;
    }

    public String getEmploymentTypeCode() {
        return employmentTypeCode;
    }

    public String getEmploymentTypeName() {
        return employmentTypeName;
    }

    public String getDescription() {
        return description;
    }

    public short getProbationPeriodMonths() {
        return probationPeriodMonths;
    }

    public short getConfirmationReviewBeforeDays() {
        return confirmationReviewBeforeDays;
    }

    public boolean isAutoConfirmEnabled() {
        return autoConfirmEnabled;
    }
}
