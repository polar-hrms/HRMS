package com.polar.hrms.emp.entity;

import com.polar.hrms.common.persistence.BaseTenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

@Entity
@Table(name = "emp_employee_family", schema = "polar_emp")
public class EmployeeFamily extends BaseTenantEntity {

    @Id
    @Column(name = "family_member_id", nullable = false, updatable = false)
    private UUID familyMemberId;

    @Column(name = "employee_id", nullable = false, updatable = false)
    private UUID employeeId;

    @Column(name = "relation", nullable = false, length = 30)
    private String relation;

    @Column(name = "full_name", nullable = false, length = 200)
    private String fullName;

    @Column(name = "date_of_birth")
    private LocalDate dateOfBirth;

    @Column(name = "gender_id")
    private UUID genderId;

    @Column(name = "marital_status_id")
    private UUID maritalStatusId;

    @Column(name = "is_nominee", nullable = false)
    private boolean nominee;

    @Column(name = "is_dependent", nullable = false)
    private boolean dependent;

    @Column(name = "contact_number", length = 30)
    private String contactNumber;

    @Column(name = "id_type", length = 20)
    private String idType;

    @Column(name = "id_value_encrypted")
    private byte[] idValueEncrypted;

    @Column(name = "masked_value", length = 32)
    private String maskedValue;

    @Column(name = "verification_status", nullable = false, length = 20)
    private String verificationStatus;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "nomination_details", columnDefinition = "jsonb")
    private Map<String, Object> nominationDetails;

    protected EmployeeFamily() {
    }

    public EmployeeFamily(UUID tenantId, UUID employeeId, String relation, String fullName,
                          LocalDate dateOfBirth, UUID genderId, UUID maritalStatusId,
                          boolean nominee, boolean dependent, String contactNumber,
                          String idType, byte[] idValueEncrypted, String maskedValue,
                          Map<String, Object> nominationDetails, UUID actorId) {
        this.familyMemberId = UUID.randomUUID();
        initializeCommon(tenantId, actorId);
        this.employeeId = employeeId;
        this.relation = relation;
        this.fullName = fullName;
        this.dateOfBirth = dateOfBirth;
        this.genderId = genderId;
        this.maritalStatusId = maritalStatusId;
        this.nominee = nominee;
        this.dependent = dependent;
        this.contactNumber = contactNumber;
        this.idType = idType;
        this.idValueEncrypted = idValueEncrypted;
        this.maskedValue = maskedValue;
        this.verificationStatus = "UNVERIFIED";
        this.nominationDetails = nominationDetails;
    }

    public void update(String relation, String fullName, LocalDate dateOfBirth, UUID genderId,
                       UUID maritalStatusId, boolean nominee, boolean dependent,
                       String contactNumber, String idType, byte[] idValueEncrypted,
                       String maskedValue, Map<String, Object> nominationDetails, UUID actorId) {
        this.relation = relation;
        this.fullName = fullName;
        this.dateOfBirth = dateOfBirth;
        this.genderId = genderId;
        this.maritalStatusId = maritalStatusId;
        this.nominee = nominee;
        this.dependent = dependent;
        this.contactNumber = contactNumber;
        this.idType = idType;
        this.idValueEncrypted = idValueEncrypted;
        this.maskedValue = maskedValue;
        this.nominationDetails = nominationDetails;
        touch(actorId);
    }

    public UUID getFamilyMemberId() {
        return familyMemberId;
    }

    public UUID getEmployeeId() {
        return employeeId;
    }

    public String getRelation() {
        return relation;
    }

    public String getFullName() {
        return fullName;
    }

    public LocalDate getDateOfBirth() {
        return dateOfBirth;
    }

    public UUID getGenderId() {
        return genderId;
    }

    public UUID getMaritalStatusId() {
        return maritalStatusId;
    }

    public boolean isNominee() {
        return nominee;
    }

    public boolean isDependent() {
        return dependent;
    }

    public String getContactNumber() {
        return contactNumber;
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

    public Map<String, Object> getNominationDetails() {
        return nominationDetails;
    }
}
