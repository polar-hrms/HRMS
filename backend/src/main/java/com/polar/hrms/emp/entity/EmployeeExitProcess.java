package com.polar.hrms.emp.entity;

import com.polar.hrms.common.persistence.BaseTenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "emp_exit_process", schema = "polar_emp")
public class EmployeeExitProcess extends BaseTenantEntity {

    public static final String CLEARANCE_PENDING = "PENDING";
    public static final String CLEARANCE_IN_PROGRESS = "IN_PROGRESS";
    public static final String CLEARANCE_COMPLETE = "COMPLETE";

    @Id
    @Column(name = "exit_process_id", nullable = false, updatable = false)
    private UUID exitProcessId;

    @Column(name = "employee_id", nullable = false, updatable = false)
    private UUID employeeId;

    @Column(name = "resignation_date", nullable = false)
    private LocalDate resignationDate;

    @Column(name = "last_working_day", nullable = false)
    private LocalDate lastWorkingDay;

    @Column(name = "exit_type", nullable = false, length = 30)
    private String exitType;

    @Column(name = "notice_period_days")
    private Short noticePeriodDays;

    @Column(name = "clearance_status", nullable = false, length = 20)
    private String clearanceStatus;

    @Column(name = "final_settlement_status", nullable = false, length = 20)
    private String finalSettlementStatus;

    @Column(name = "exit_interview_notes")
    private String exitInterviewNotes;

    @Column(name = "initiated_by", nullable = false, updatable = false)
    private UUID initiatedBy;

    protected EmployeeExitProcess() {
    }

    public EmployeeExitProcess(UUID tenantId, UUID employeeId, LocalDate resignationDate,
                               LocalDate lastWorkingDay, String exitType, Short noticePeriodDays,
                               String exitInterviewNotes, UUID initiatedBy) {
        this.exitProcessId = UUID.randomUUID();
        initializeCommon(tenantId, initiatedBy);
        this.employeeId = employeeId;
        this.resignationDate = resignationDate;
        this.lastWorkingDay = lastWorkingDay;
        this.exitType = exitType;
        this.noticePeriodDays = noticePeriodDays;
        this.clearanceStatus = CLEARANCE_PENDING;
        this.finalSettlementStatus = "PENDING";
        this.exitInterviewNotes = exitInterviewNotes;
        this.initiatedBy = initiatedBy;
    }

    public void updateDetails(LocalDate resignationDate, LocalDate lastWorkingDay,
                              String exitType, Short noticePeriodDays,
                              String exitInterviewNotes, UUID actorId) {
        this.resignationDate = resignationDate;
        this.lastWorkingDay = lastWorkingDay;
        this.exitType = exitType;
        this.noticePeriodDays = noticePeriodDays;
        this.exitInterviewNotes = exitInterviewNotes;
        touch(actorId);
    }

    public void changeClearanceStatus(String status, UUID actorId) {
        this.clearanceStatus = status;
        touch(actorId);
    }

    public void changeSettlementStatus(String status, UUID actorId) {
        this.finalSettlementStatus = status;
        touch(actorId);
    }

    public UUID getExitProcessId() {
        return exitProcessId;
    }

    public UUID getEmployeeId() {
        return employeeId;
    }

    public LocalDate getResignationDate() {
        return resignationDate;
    }

    public LocalDate getLastWorkingDay() {
        return lastWorkingDay;
    }

    public String getExitType() {
        return exitType;
    }

    public Short getNoticePeriodDays() {
        return noticePeriodDays;
    }

    public String getClearanceStatus() {
        return clearanceStatus;
    }

    public String getFinalSettlementStatus() {
        return finalSettlementStatus;
    }

    public String getExitInterviewNotes() {
        return exitInterviewNotes;
    }

    public UUID getInitiatedBy() {
        return initiatedBy;
    }
}
