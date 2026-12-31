package com.polar.hrms.emp.service;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;
import com.polar.hrms.emp.entity.Employee;
import com.polar.hrms.emp.entity.EmployeeHistory;
import com.polar.hrms.emp.repository.EmployeeHistoryRepository;
import com.polar.hrms.emp.repository.EmployeeRepository;
import com.polar.hrms.org.repository.DepartmentRepository;
import com.polar.hrms.org.repository.DesignationRepository;
import com.polar.hrms.org.repository.EmploymentTypeRepository;
import com.polar.hrms.org.repository.WorkLocationRepository;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * Writes one append-only history row per changed employment field.
 *
 * <p>Values are JSONB snapshots containing both the id and the display name at
 * the time of the change. The caller must invoke this inside the same tenant
 * transaction as the employee update so the employee row and its history commit
 * or roll back together.</p>
 */
@Component
public class EmployeeHistoryRecorder {

    private final EmployeeHistoryRepository historyRepository;
    private final EmployeeRepository employeeRepository;
    private final DepartmentRepository departmentRepository;
    private final DesignationRepository designationRepository;
    private final EmploymentTypeRepository employmentTypeRepository;
    private final WorkLocationRepository workLocationRepository;
    private final JsonMapper objectMapper;

    public EmployeeHistoryRecorder(
            EmployeeHistoryRepository historyRepository,
            EmployeeRepository employeeRepository,
            DepartmentRepository departmentRepository,
            DesignationRepository designationRepository,
            EmploymentTypeRepository employmentTypeRepository,
            WorkLocationRepository workLocationRepository,
            JsonMapper objectMapper) {
        this.historyRepository = historyRepository;
        this.employeeRepository = employeeRepository;
        this.departmentRepository = departmentRepository;
        this.designationRepository = designationRepository;
        this.employmentTypeRepository = employmentTypeRepository;
        this.workLocationRepository = workLocationRepository;
        this.objectMapper = objectMapper;
    }

    public Snapshot snapshot(Employee employee) {
        return new Snapshot(
                employee.getEmploymentStatus(),
                employee.getDepartmentId(),
                employee.getDesignationId(),
                employee.getReportingManagerId(),
                employee.getWorkLocationId(),
                employee.getEmploymentTypeId());
    }

    public void recordChanges(Snapshot before, Employee after, UUID actorId) {
        Instant effectiveFrom = Instant.now();
        List<EmployeeHistory> rows = new ArrayList<>();

        if (!Objects.equals(before.employmentStatus(), after.getEmploymentStatus())) {
            rows.add(historyRow(
                    after,
                    EmployeeHistory.CHANGE_EMPLOYMENT_STATUS,
                    statusValue(before.employmentStatus()),
                    statusValue(after.getEmploymentStatus()),
                    effectiveFrom,
                    actorId));
        }
        if (!Objects.equals(before.departmentId(), after.getDepartmentId())) {
            rows.add(historyRow(
                    after,
                    EmployeeHistory.CHANGE_DEPARTMENT,
                    departmentValue(before.departmentId()),
                    departmentValue(after.getDepartmentId()),
                    effectiveFrom,
                    actorId));
        }
        if (!Objects.equals(before.designationId(), after.getDesignationId())) {
            rows.add(historyRow(
                    after,
                    EmployeeHistory.CHANGE_DESIGNATION,
                    designationValue(before.designationId()),
                    designationValue(after.getDesignationId()),
                    effectiveFrom,
                    actorId));
        }
        if (!Objects.equals(before.reportingManagerId(), after.getReportingManagerId())) {
            rows.add(historyRow(
                    after,
                    EmployeeHistory.CHANGE_REPORTING_MANAGER,
                    managerValue(before.reportingManagerId()),
                    managerValue(after.getReportingManagerId()),
                    effectiveFrom,
                    actorId));
        }
        if (!Objects.equals(before.workLocationId(), after.getWorkLocationId())) {
            rows.add(historyRow(
                    after,
                    EmployeeHistory.CHANGE_WORK_LOCATION,
                    workLocationValue(before.workLocationId()),
                    workLocationValue(after.getWorkLocationId()),
                    effectiveFrom,
                    actorId));
        }
        if (!Objects.equals(before.employmentTypeId(), after.getEmploymentTypeId())) {
            rows.add(historyRow(
                    after,
                    EmployeeHistory.CHANGE_EMPLOYMENT_TYPE,
                    employmentTypeValue(before.employmentTypeId()),
                    employmentTypeValue(after.getEmploymentTypeId()),
                    effectiveFrom,
                    actorId));
        }

        if (!rows.isEmpty()) {
            historyRepository.saveAll(rows);
        }
    }

    private EmployeeHistory historyRow(
            Employee employee,
            String changeType,
            JsonNode oldValue,
            JsonNode newValue,
            Instant effectiveFrom,
            UUID actorId) {
        return new EmployeeHistory(
                employee.getTenantId(),
                employee.getEmployeeId(),
                changeType,
                oldValue,
                newValue,
                effectiveFrom,
                actorId,
                null);
    }

    private JsonNode statusValue(String employmentStatus) {
        ObjectNode node = objectMapper.createObjectNode();
        node.put("employmentStatus", employmentStatus);
        return node;
    }

    private JsonNode departmentValue(UUID departmentId) {
        ObjectNode node = objectMapper.createObjectNode();
        if (departmentId == null) {
            node.putNull("departmentId");
        } else {
            node.put("departmentId", departmentId.toString());
            departmentRepository.findById(departmentId)
                    .ifPresent(department -> node.put(
                            "departmentName", department.getDepartmentName()));
        }
        return node;
    }

    private JsonNode designationValue(UUID designationId) {
        ObjectNode node = objectMapper.createObjectNode();
        if (designationId == null) {
            node.putNull("designationId");
        } else {
            node.put("designationId", designationId.toString());
            designationRepository.findById(designationId)
                    .ifPresent(designation -> node.put(
                            "designationName", designation.getDesignationName()));
        }
        return node;
    }

    private JsonNode managerValue(UUID managerId) {
        ObjectNode node = objectMapper.createObjectNode();
        if (managerId == null) {
            node.putNull("reportingManagerId");
        } else {
            node.put("reportingManagerId", managerId.toString());
            employeeRepository.findById(managerId)
                    .ifPresent(manager -> node.put(
                            "reportingManagerName", fullName(manager)));
        }
        return node;
    }

    private JsonNode workLocationValue(UUID workLocationId) {
        ObjectNode node = objectMapper.createObjectNode();
        if (workLocationId == null) {
            node.putNull("workLocationId");
        } else {
            node.put("workLocationId", workLocationId.toString());
            workLocationRepository.findById(workLocationId)
                    .ifPresent(location -> node.put(
                            "workLocationName", location.getWorkLocationName()));
        }
        return node;
    }

    private JsonNode employmentTypeValue(UUID employmentTypeId) {
        ObjectNode node = objectMapper.createObjectNode();
        if (employmentTypeId == null) {
            node.putNull("employmentTypeId");
        } else {
            node.put("employmentTypeId", employmentTypeId.toString());
            employmentTypeRepository.findById(employmentTypeId)
                    .ifPresent(type -> node.put(
                            "employmentTypeName", type.getEmploymentTypeName()));
        }
        return node;
    }

    private String fullName(Employee employee) {
        return Stream.of(employee.getFirstName(), employee.getMiddleName(), employee.getLastName())
                .filter(Objects::nonNull)
                .filter(part -> !part.isBlank())
                .reduce((left, right) -> left + " " + right)
                .orElse("");
    }

    public record Snapshot(
            String employmentStatus,
            UUID departmentId,
            UUID designationId,
            UUID reportingManagerId,
            UUID workLocationId,
            UUID employmentTypeId) {
    }
}
