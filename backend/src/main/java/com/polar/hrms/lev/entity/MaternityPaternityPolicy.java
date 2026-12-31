package com.polar.hrms.lev.entity;

import com.polar.hrms.common.persistence.BaseTenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.util.UUID;

/** Statutory maternity/paternity entitlement for one leave type. */
@Entity
@Table(name = "lev_maternity_paternity_policies", schema = "polar_lev")
public class MaternityPaternityPolicy extends BaseTenantEntity {

    @Id
    @Column(name = "statutory_policy_id", nullable = false, updatable = false)
    private UUID statutoryPolicyId;

    @Column(name = "leave_type_id", nullable = false, updatable = false)
    private UUID leaveTypeId;

    @Column(name = "max_weeks", nullable = false)
    private int maxWeeks;

    @Column(name = "eligibility_months", nullable = false)
    private int eligibilityMonths;

    @Column(name = "salary_percent", nullable = false, precision = 5, scale = 2)
    private BigDecimal salaryPercent;

    @Column(name = "requires_medical_certificate", nullable = false)
    private boolean requiresMedicalCertificate;

    @Column(name = "pre_delivery_weeks", nullable = false)
    private int preDeliveryWeeks;

    @Column(name = "post_delivery_weeks", nullable = false)
    private int postDeliveryWeeks;

    protected MaternityPaternityPolicy() {
    }

    public MaternityPaternityPolicy(
            UUID tenantId,
            UUID leaveTypeId,
            int maxWeeks,
            int eligibilityMonths,
            BigDecimal salaryPercent,
            boolean requiresMedicalCertificate,
            int preDeliveryWeeks,
            int postDeliveryWeeks,
            UUID actorId) {
        this.statutoryPolicyId = UUID.randomUUID();
        initializeCommon(tenantId, actorId);
        this.leaveTypeId = leaveTypeId;
        apply(
                maxWeeks,
                eligibilityMonths,
                salaryPercent,
                requiresMedicalCertificate,
                preDeliveryWeeks,
                postDeliveryWeeks);
    }

    public void update(
            int maxWeeks,
            int eligibilityMonths,
            BigDecimal salaryPercent,
            boolean requiresMedicalCertificate,
            int preDeliveryWeeks,
            int postDeliveryWeeks,
            boolean active,
            UUID actorId) {
        apply(
                maxWeeks,
                eligibilityMonths,
                salaryPercent,
                requiresMedicalCertificate,
                preDeliveryWeeks,
                postDeliveryWeeks);
        changeActive(active, actorId);
    }

    private void apply(
            int maxWeeks,
            int eligibilityMonths,
            BigDecimal salaryPercent,
            boolean requiresMedicalCertificate,
            int preDeliveryWeeks,
            int postDeliveryWeeks) {
        this.maxWeeks = maxWeeks;
        this.eligibilityMonths = eligibilityMonths;
        this.salaryPercent = salaryPercent;
        this.requiresMedicalCertificate = requiresMedicalCertificate;
        this.preDeliveryWeeks = preDeliveryWeeks;
        this.postDeliveryWeeks = postDeliveryWeeks;
    }

    public UUID getStatutoryPolicyId() {
        return statutoryPolicyId;
    }

    public UUID getLeaveTypeId() {
        return leaveTypeId;
    }

    public int getMaxWeeks() {
        return maxWeeks;
    }

    public int getEligibilityMonths() {
        return eligibilityMonths;
    }

    public BigDecimal getSalaryPercent() {
        return salaryPercent;
    }

    public boolean isRequiresMedicalCertificate() {
        return requiresMedicalCertificate;
    }

    public int getPreDeliveryWeeks() {
        return preDeliveryWeeks;
    }

    public int getPostDeliveryWeeks() {
        return postDeliveryWeeks;
    }
}
