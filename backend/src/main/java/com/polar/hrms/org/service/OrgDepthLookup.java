package com.polar.hrms.org.service;

import com.polar.hrms.emp.entity.Employee;
import com.polar.hrms.emp.repository.EmployeeRepository;
import com.polar.hrms.org.entity.Department;
import com.polar.hrms.org.entity.Designation;
import com.polar.hrms.org.entity.WorkLocation;
import com.polar.hrms.org.repository.DepartmentRepository;
import com.polar.hrms.org.repository.DesignationRepository;
import com.polar.hrms.org.repository.WorkLocationRepository;
import com.polar.hrms.org.validation.OrgValidation;
import com.polar.hrms.platform.repository.SysCurrencyRepository;
import org.springframework.stereotype.Component;

import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

/**
 * Shared reference resolution for the Phase 12 organization resources. Every
 * lookup runs under the caller's tenant RLS context, so a cross-tenant id simply
 * does not resolve.
 */
@Component
public class OrgDepthLookup {

    private final EmployeeRepository employeeRepository;
    private final DepartmentRepository departmentRepository;
    private final DesignationRepository designationRepository;
    private final WorkLocationRepository workLocationRepository;
    private final SysCurrencyRepository currencyRepository;

    public OrgDepthLookup(EmployeeRepository employeeRepository,
                          DepartmentRepository departmentRepository,
                          DesignationRepository designationRepository,
                          WorkLocationRepository workLocationRepository,
                          SysCurrencyRepository currencyRepository) {
        this.employeeRepository = employeeRepository;
        this.departmentRepository = departmentRepository;
        this.designationRepository = designationRepository;
        this.workLocationRepository = workLocationRepository;
        this.currencyRepository = currencyRepository;
    }

    public Employee requireEmployee(UUID employeeId) {
        if (employeeId == null) {
            return null;
        }
        return employeeRepository.findActiveById(employeeId)
                .orElseThrow(() -> OrgValidation.validationError(
                        "Employee does not exist in this tenant"));
    }

    public String employeeName(UUID employeeId) {
        if (employeeId == null) {
            return null;
        }
        return employeeRepository.findActiveById(employeeId)
                .map(OrgDepthLookup::displayName)
                .orElse(null);
    }

    public Department requireDepartment(UUID departmentId) {
        if (departmentId == null) {
            return null;
        }
        return departmentRepository.findActiveById(departmentId)
                .orElseThrow(() -> OrgValidation.validationError(
                        "Department does not exist in this tenant"));
    }

    public String departmentName(UUID departmentId) {
        return departmentId == null ? null : departmentRepository.findActiveById(departmentId)
                .map(Department::getDepartmentName).orElse(null);
    }

    public Designation requireDesignation(UUID designationId) {
        if (designationId == null) {
            return null;
        }
        return designationRepository.findActiveById(designationId)
                .orElseThrow(() -> OrgValidation.validationError(
                        "Designation does not exist in this tenant"));
    }

    public String designationName(UUID designationId) {
        return designationId == null ? null : designationRepository.findActiveById(designationId)
                .map(Designation::getDesignationName).orElse(null);
    }

    public WorkLocation requireWorkLocation(UUID workLocationId) {
        if (workLocationId == null) {
            return null;
        }
        return workLocationRepository.findActiveById(workLocationId)
                .orElseThrow(() -> OrgValidation.validationError(
                        "Work location does not exist in this tenant"));
    }

    public String workLocationName(UUID workLocationId) {
        return workLocationId == null ? null
                : workLocationRepository.findActiveById(workLocationId)
                        .map(WorkLocation::getWorkLocationName).orElse(null);
    }

    public void requireCurrency(UUID currencyId) {
        if (currencyId != null && !currencyRepository.existsById(currencyId)) {
            throw OrgValidation.validationError("Currency does not exist");
        }
    }

    public String currencyCode(UUID currencyId) {
        return currencyId == null ? null : currencyRepository.findById(currencyId)
                .map(currency -> currency.getIsoCode()).orElse(null);
    }

    public static String displayName(Employee employee) {
        return String.join(" ",
                        employee.getFirstName(),
                        Optional.ofNullable(employee.getMiddleName()).orElse(""),
                        employee.getLastName())
                .replaceAll("\\s+", " ")
                .trim();
    }

    public static String searchPattern(String q) {
        String normalized = OrgValidation.normalizeOptional(q);
        return normalized == null ? null
                : "%" + normalized.toLowerCase(Locale.ROOT) + "%";
    }
}
