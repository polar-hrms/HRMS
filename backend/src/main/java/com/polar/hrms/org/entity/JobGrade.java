package com.polar.hrms.org.entity;

import com.polar.hrms.common.persistence.BaseTenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.util.UUID;

@Entity
@Table(name = "org_job_grades", schema = "polar_org")
public class JobGrade extends BaseTenantEntity {

    @Id
    @Column(name = "job_grade_id", nullable = false, updatable = false)
    private UUID jobGradeId;

    @Column(name = "grade_code", nullable = false, length = 40)
    private String gradeCode;

    @Column(name = "grade_name", nullable = false, length = 120)
    private String gradeName;

    @Column(name = "level", nullable = false)
    private short level;

    @Column(name = "salary_band_min", precision = 14, scale = 2)
    private BigDecimal salaryBandMin;

    @Column(name = "salary_band_max", precision = 14, scale = 2)
    private BigDecimal salaryBandMax;

    @Column(name = "currency_id")
    private UUID currencyId;

    @Column(name = "description")
    private String description;

    protected JobGrade() {
    }

    public JobGrade(UUID tenantId, String gradeCode, String gradeName, short level,
                    BigDecimal salaryBandMin, BigDecimal salaryBandMax, UUID currencyId,
                    String description, UUID actorId) {
        this.jobGradeId = UUID.randomUUID();
        initializeCommon(tenantId, actorId);
        this.gradeCode = gradeCode;
        this.gradeName = gradeName;
        this.level = level;
        this.salaryBandMin = salaryBandMin;
        this.salaryBandMax = salaryBandMax;
        this.currencyId = currencyId;
        this.description = description;
    }

    public void update(String gradeCode, String gradeName, short level, BigDecimal salaryBandMin,
                       BigDecimal salaryBandMax, UUID currencyId, String description, UUID actorId) {
        this.gradeCode = gradeCode;
        this.gradeName = gradeName;
        this.level = level;
        this.salaryBandMin = salaryBandMin;
        this.salaryBandMax = salaryBandMax;
        this.currencyId = currencyId;
        this.description = description;
        touch(actorId);
    }

    public UUID getJobGradeId() {
        return jobGradeId;
    }

    public String getGradeCode() {
        return gradeCode;
    }

    public String getGradeName() {
        return gradeName;
    }

    public short getLevel() {
        return level;
    }

    public BigDecimal getSalaryBandMin() {
        return salaryBandMin;
    }

    public BigDecimal getSalaryBandMax() {
        return salaryBandMax;
    }

    public UUID getCurrencyId() {
        return currencyId;
    }

    public String getDescription() {
        return description;
    }
}
