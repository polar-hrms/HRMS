package com.polar.hrms.emp.entity;

import com.polar.hrms.common.persistence.BaseTenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "emp_employee_education", schema = "polar_emp")
public class EmployeeEducation extends BaseTenantEntity {

    @Id
    @Column(name = "education_id", nullable = false, updatable = false)
    private UUID educationId;

    @Column(name = "employee_id", nullable = false, updatable = false)
    private UUID employeeId;

    @Column(name = "degree", nullable = false, length = 200)
    private String degree;

    @Column(name = "institution", length = 200)
    private String institution;

    @Column(name = "field_of_study", length = 150)
    private String fieldOfStudy;

    @Column(name = "start_date")
    private LocalDate startDate;

    @Column(name = "end_date")
    private LocalDate endDate;

    @Column(name = "grade_or_cgpa", length = 40)
    private String gradeOrCgpa;

    @Column(name = "is_highest", nullable = false)
    private boolean highest;

    protected EmployeeEducation() {
    }

    public EmployeeEducation(UUID tenantId, UUID employeeId, String degree, String institution,
                             String fieldOfStudy, LocalDate startDate, LocalDate endDate,
                             String gradeOrCgpa, boolean highest, UUID actorId) {
        this.educationId = UUID.randomUUID();
        initializeCommon(tenantId, actorId);
        this.employeeId = employeeId;
        this.degree = degree;
        this.institution = institution;
        this.fieldOfStudy = fieldOfStudy;
        this.startDate = startDate;
        this.endDate = endDate;
        this.gradeOrCgpa = gradeOrCgpa;
        this.highest = highest;
    }

    public void update(String degree, String institution, String fieldOfStudy,
                       LocalDate startDate, LocalDate endDate, String gradeOrCgpa,
                       boolean highest, UUID actorId) {
        this.degree = degree;
        this.institution = institution;
        this.fieldOfStudy = fieldOfStudy;
        this.startDate = startDate;
        this.endDate = endDate;
        this.gradeOrCgpa = gradeOrCgpa;
        this.highest = highest;
        touch(actorId);
    }

    public void clearHighest(UUID actorId) {
        if (highest) {
            highest = false;
            touch(actorId);
        }
    }

    public UUID getEducationId() {
        return educationId;
    }

    public UUID getEmployeeId() {
        return employeeId;
    }

    public String getDegree() {
        return degree;
    }

    public String getInstitution() {
        return institution;
    }

    public String getFieldOfStudy() {
        return fieldOfStudy;
    }

    public LocalDate getStartDate() {
        return startDate;
    }

    public LocalDate getEndDate() {
        return endDate;
    }

    public String getGradeOrCgpa() {
        return gradeOrCgpa;
    }

    public boolean isHighest() {
        return highest;
    }
}
