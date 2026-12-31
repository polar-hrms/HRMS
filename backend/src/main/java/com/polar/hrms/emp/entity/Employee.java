package com.polar.hrms.emp.entity;

import com.polar.hrms.common.persistence.BaseTenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "emp_employees", schema = "polar_emp")
public class Employee extends BaseTenantEntity {

    public static final String STATUS_ACTIVE = "ACTIVE";
    public static final String STATUS_INACTIVE = "INACTIVE";
    public static final String STATUS_ON_NOTICE = "ON_NOTICE";
    public static final String STATUS_TERMINATED = "TERMINATED";

    @Id
    @Column(name = "employee_id", nullable = false, updatable = false)
    private UUID employeeId;

    @Column(name = "employee_code", nullable = false, length = 40)
    private String employeeCode;

    @Column(name = "first_name", nullable = false, length = 100)
    private String firstName;

    @Column(name = "middle_name", length = 100)
    private String middleName;

    @Column(name = "last_name", nullable = false, length = 100)
    private String lastName;

    @Column(name = "date_of_birth")
    private LocalDate dateOfBirth;

    @Column(name = "gender", length = 20)
    private String gender;

    @Column(name = "gender_id")
    private UUID genderId;

    @Column(name = "marital_status_id")
    private UUID maritalStatusId;

    @Column(name = "personal_email", length = 255)
    private String personalEmail;

    @Column(name = "official_email", nullable = false, length = 255)
    private String officialEmail;

    /** Provisioned tenant user. Null until HR explicitly provisions access. */
    @Column(name = "tenant_user_id")
    private UUID tenantUserId;

    @Column(name = "contact_number", length = 30)
    private String contactNumber;

    @Column(name = "date_of_joining", nullable = false)
    private LocalDate dateOfJoining;

    @Column(name = "department_id")
    private UUID departmentId;

    @Column(name = "designation_id")
    private UUID designationId;

    @Column(name = "reporting_manager_id")
    private UUID reportingManagerId;

    @Column(name = "employment_type_id")
    private UUID employmentTypeId;

    @Column(name = "work_location_id")
    private UUID workLocationId;

    @Column(name = "employee_category_id")
    private UUID employeeCategoryId;

    @Column(name = "employment_status", nullable = false, length = 20)
    private String employmentStatus;

    /** WF-EMP-004: stored probation and confirmation dates. */
    @Column(name = "probation_end_date")
    private LocalDate probationEndDate;

    @Column(name = "confirmation_date")
    private LocalDate confirmationDate;

    @Column(name = "qualification", length = 200)
    private String qualification;

    @Column(name = "work_experience_years", precision = 4, scale = 1)
    private BigDecimal workExperienceYears;

    @Column(name = "profile_photo_url", length = 500)
    private String profilePhotoUrl;

    protected Employee() {
    }

    public Employee(
            UUID tenantId,
            String employeeCode,
            String firstName,
            String middleName,
            String lastName,
            LocalDate dateOfBirth,
            String gender,
            UUID genderId,
            UUID maritalStatusId,
            String personalEmail,
            String officialEmail,
            String contactNumber,
            LocalDate dateOfJoining,
            UUID departmentId,
            UUID designationId,
            UUID reportingManagerId,
            UUID employmentTypeId,
            UUID workLocationId,
            String qualification,
            BigDecimal workExperienceYears,
            String profilePhotoUrl,
            UUID actorId) {
        this.employeeId = UUID.randomUUID();
        initializeCommon(tenantId, actorId);
        this.employeeCode = employeeCode;
        this.firstName = firstName;
        this.middleName = middleName;
        this.lastName = lastName;
        this.dateOfBirth = dateOfBirth;
        this.gender = gender;
        this.genderId = genderId;
        this.maritalStatusId = maritalStatusId;
        this.personalEmail = personalEmail;
        this.officialEmail = officialEmail;
        this.contactNumber = contactNumber;
        this.dateOfJoining = dateOfJoining;
        this.departmentId = departmentId;
        this.designationId = designationId;
        this.reportingManagerId = reportingManagerId;
        this.employmentTypeId = employmentTypeId;
        this.workLocationId = workLocationId;
        this.employmentStatus = STATUS_ACTIVE;
        this.qualification = qualification;
        this.workExperienceYears = workExperienceYears;
        this.profilePhotoUrl = profilePhotoUrl;
    }

    public void update(
            String employeeCode,
            String firstName,
            String middleName,
            String lastName,
            LocalDate dateOfBirth,
            String gender,
            UUID genderId,
            UUID maritalStatusId,
            String personalEmail,
            String officialEmail,
            String contactNumber,
            LocalDate dateOfJoining,
            UUID departmentId,
            UUID designationId,
            UUID reportingManagerId,
            UUID employmentTypeId,
            UUID workLocationId,
            String qualification,
            BigDecimal workExperienceYears,
            String profilePhotoUrl,
            UUID actorId) {
        this.employeeCode = employeeCode;
        this.firstName = firstName;
        this.middleName = middleName;
        this.lastName = lastName;
        this.dateOfBirth = dateOfBirth;
        this.gender = gender;
        this.genderId = genderId;
        this.maritalStatusId = maritalStatusId;
        this.personalEmail = personalEmail;
        this.officialEmail = officialEmail;
        this.contactNumber = contactNumber;
        this.dateOfJoining = dateOfJoining;
        this.departmentId = departmentId;
        this.designationId = designationId;
        this.reportingManagerId = reportingManagerId;
        this.employmentTypeId = employmentTypeId;
        this.workLocationId = workLocationId;
        this.qualification = qualification;
        this.workExperienceYears = workExperienceYears;
        this.profilePhotoUrl = profilePhotoUrl;
        touch(actorId);
    }

    public void assignEmployeeCategory(UUID employeeCategoryId, UUID actorId) {
        this.employeeCategoryId = employeeCategoryId;
        touch(actorId);
    }

    public UUID getEmployeeCategoryId() {
        return employeeCategoryId;
    }

    public void changeEmploymentStatus(String employmentStatus, UUID actorId) {
        this.employmentStatus = employmentStatus;
        touch(actorId);
    }

    public void scheduleProbationEnd(LocalDate probationEndDate, UUID actorId) {
        this.probationEndDate = probationEndDate;
        touch(actorId);
    }

    public void confirmProbation(LocalDate confirmationDate, UUID actorId) {
        this.confirmationDate = confirmationDate;
        touch(actorId);
    }

    public LocalDate getProbationEndDate() {
        return probationEndDate;
    }

    public LocalDate getConfirmationDate() {
        return confirmationDate;
    }

    public void updateProfilePhotoUrl(String profilePhotoUrl, UUID actorId) {
        this.profilePhotoUrl = profilePhotoUrl;
        touch(actorId);
    }

    public void linkTenantUser(UUID tenantUserId, UUID actorId) {
        this.tenantUserId = tenantUserId;
        touch(actorId);
    }

    public void clearTenantUser(UUID actorId) {
        this.tenantUserId = null;
        touch(actorId);
    }

    public UUID getEmployeeId() {
        return employeeId;
    }

    public String getEmployeeCode() {
        return employeeCode;
    }

    public String getFirstName() {
        return firstName;
    }

    public String getMiddleName() {
        return middleName;
    }

    public String getLastName() {
        return lastName;
    }

    public LocalDate getDateOfBirth() {
        return dateOfBirth;
    }

    public String getGender() {
        return gender;
    }

    public UUID getGenderId() {
        return genderId;
    }

    public UUID getMaritalStatusId() {
        return maritalStatusId;
    }

    public String getPersonalEmail() {
        return personalEmail;
    }

    public String getOfficialEmail() {
        return officialEmail;
    }

    public UUID getTenantUserId() {
        return tenantUserId;
    }

    public String getContactNumber() {
        return contactNumber;
    }

    public LocalDate getDateOfJoining() {
        return dateOfJoining;
    }

    public UUID getDepartmentId() {
        return departmentId;
    }

    public UUID getDesignationId() {
        return designationId;
    }

    public UUID getReportingManagerId() {
        return reportingManagerId;
    }

    public UUID getEmploymentTypeId() {
        return employmentTypeId;
    }

    public UUID getWorkLocationId() {
        return workLocationId;
    }

    public String getEmploymentStatus() {
        return employmentStatus;
    }

    public String getQualification() {
        return qualification;
    }

    public BigDecimal getWorkExperienceYears() {
        return workExperienceYears;
    }

    public String getProfilePhotoUrl() {
        return profilePhotoUrl;
    }
}
