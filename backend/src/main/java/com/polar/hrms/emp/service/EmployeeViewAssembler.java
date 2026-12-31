package com.polar.hrms.emp.service;

import com.polar.hrms.emp.dto.EmployeeDetailResponse;
import com.polar.hrms.emp.dto.EmployeeSummaryResponse;
import com.polar.hrms.emp.entity.Employee;
import com.polar.hrms.emp.mapper.EmpMapper;
import com.polar.hrms.emp.repository.EmployeeRepository;
import com.polar.hrms.org.entity.Branch;
import com.polar.hrms.org.entity.Department;
import com.polar.hrms.org.entity.Designation;
import com.polar.hrms.org.entity.EmployeeCategory;
import com.polar.hrms.org.entity.EmploymentType;
import com.polar.hrms.org.entity.WorkLocation;
import com.polar.hrms.org.repository.BranchRepository;
import com.polar.hrms.org.repository.DepartmentRepository;
import com.polar.hrms.org.repository.DesignationRepository;
import com.polar.hrms.org.repository.EmployeeCategoryRepository;
import com.polar.hrms.org.repository.EmploymentTypeRepository;
import com.polar.hrms.org.repository.WorkLocationRepository;
import com.polar.hrms.org.service.CustomFieldService;
import com.polar.hrms.platform.entity.SysGender;
import com.polar.hrms.platform.entity.SysMaritalStatus;
import com.polar.hrms.platform.repository.SysGenderRepository;
import com.polar.hrms.platform.repository.SysMaritalStatusRepository;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Resolves display names for the employee list and detail responses in a
 * bounded number of queries so a page of employees does not cause N+1 reads.
 */
@Component
public class EmployeeViewAssembler {

    private final EmployeeRepository employeeRepository;
    private final DepartmentRepository departmentRepository;
    private final DesignationRepository designationRepository;
    private final EmploymentTypeRepository employmentTypeRepository;
    private final EmployeeCategoryRepository employeeCategoryRepository;
    private final WorkLocationRepository workLocationRepository;
    private final BranchRepository branchRepository;
    private final SysGenderRepository genderRepository;
    private final SysMaritalStatusRepository maritalStatusRepository;
    private final CustomFieldService customFieldService;

    public EmployeeViewAssembler(
            EmployeeRepository employeeRepository,
            DepartmentRepository departmentRepository,
            DesignationRepository designationRepository,
            EmploymentTypeRepository employmentTypeRepository,
            EmployeeCategoryRepository employeeCategoryRepository,
            WorkLocationRepository workLocationRepository,
            BranchRepository branchRepository,
            SysGenderRepository genderRepository,
            SysMaritalStatusRepository maritalStatusRepository,
            CustomFieldService customFieldService) {
        this.employeeRepository = employeeRepository;
        this.departmentRepository = departmentRepository;
        this.designationRepository = designationRepository;
        this.employmentTypeRepository = employmentTypeRepository;
        this.employeeCategoryRepository = employeeCategoryRepository;
        this.workLocationRepository = workLocationRepository;
        this.branchRepository = branchRepository;
        this.genderRepository = genderRepository;
        this.maritalStatusRepository = maritalStatusRepository;
        this.customFieldService = customFieldService;
    }

    public EmployeeSummaryResponse toSummary(Employee employee) {
        return EmpMapper.toSummary(employee, lookup(employee, contextFor(Set.of(employee))));
    }

    public java.util.List<EmployeeSummaryResponse> toSummaries(Collection<Employee> employees) {
        LookupContext context = contextFor(employees);
        return employees.stream()
                .map(employee -> EmpMapper.toSummary(employee, lookup(employee, context)))
                .toList();
    }

    public EmployeeDetailResponse toDetail(Employee employee) {
        return EmpMapper.toDetail(
                employee,
                lookup(employee, contextFor(Set.of(employee))),
                customFieldService.valuesForEmployee(employee.getEmployeeId()));
    }

    private EmpMapper.LookupNames lookup(Employee employee, LookupContext context) {
        WorkLocation location = context.workLocations().get(employee.getWorkLocationId());
        UUID branchId = location == null ? null : location.getBranchId();
        Branch branch = branchId == null ? null : context.branches().get(branchId);
        Employee manager = context.employees().get(employee.getReportingManagerId());
        SysGender gender = context.genders().get(employee.getGenderId());
        SysMaritalStatus maritalStatus =
                context.maritalStatuses().get(employee.getMaritalStatusId());
        EmployeeCategory category =
                context.employeeCategories().get(employee.getEmployeeCategoryId());

        return new EmpMapper.LookupNames(
                employee.getDepartmentId(),
                name(context.departments().get(employee.getDepartmentId()), Department::getDepartmentName),
                employee.getDesignationId(),
                name(context.designations().get(employee.getDesignationId()), Designation::getDesignationName),
                employee.getReportingManagerId(),
                manager == null ? null : manager.getFirstName() + " " + manager.getLastName(),
                employee.getEmploymentTypeId(),
                name(context.employmentTypes().get(employee.getEmploymentTypeId()), EmploymentType::getEmploymentTypeName),
                employee.getWorkLocationId(),
                location == null ? null : location.getWorkLocationName(),
                branchId,
                branch == null ? null : branch.getBranchName(),
                gender == null ? null : gender.getCode(),
                gender == null ? null : gender.getName(),
                maritalStatus == null ? null : maritalStatus.getCode(),
                maritalStatus == null ? null : maritalStatus.getName(),
                employee.getEmployeeCategoryId(),
                category == null ? null : category.getCategoryCode(),
                category == null ? null : category.getCategoryName());
    }

    private LookupContext contextFor(Collection<Employee> employees) {
        Set<UUID> employeeIds = employees.stream()
                .map(Employee::getEmployeeId)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        Set<UUID> departmentIds = ids(employees, Employee::getDepartmentId);
        Set<UUID> designationIds = ids(employees, Employee::getDesignationId);
        Set<UUID> employmentTypeIds = ids(employees, Employee::getEmploymentTypeId);
        Set<UUID> locationIds = ids(employees, Employee::getWorkLocationId);
        Set<UUID> managerIds = ids(employees, Employee::getReportingManagerId);
        Set<UUID> genderIds = ids(employees, Employee::getGenderId);
        Set<UUID> maritalStatusIds = ids(employees, Employee::getMaritalStatusId);
        Set<UUID> categoryIds = ids(employees, Employee::getEmployeeCategoryId);

        Map<UUID, Department> departments = departmentRepository.findAllById(departmentIds).stream()
                .filter(department -> !department.isDeleted())
                .collect(Collectors.toMap(Department::getDepartmentId, Function.identity()));
        Map<UUID, Designation> designations = designationRepository.findAllById(designationIds).stream()
                .filter(designation -> !designation.isDeleted())
                .collect(Collectors.toMap(Designation::getDesignationId, Function.identity()));
        Map<UUID, EmploymentType> employmentTypes = employmentTypeRepository.findAllById(employmentTypeIds).stream()
                .filter(employmentType -> !employmentType.isDeleted())
                .collect(Collectors.toMap(EmploymentType::getEmploymentTypeId, Function.identity()));
        Map<UUID, WorkLocation> locations = workLocationRepository.findAllById(locationIds).stream()
                .filter(location -> !location.isDeleted())
                .collect(Collectors.toMap(WorkLocation::getWorkLocationId, Function.identity()));
        Set<UUID> branchIds = locations.values().stream()
                .map(WorkLocation::getBranchId)
                .filter(Objects::nonNull)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        Map<UUID, Branch> branches = branchRepository.findAllById(branchIds).stream()
                .filter(branch -> !branch.isDeleted())
                .collect(Collectors.toMap(Branch::getBranchId, Function.identity()));
        Map<UUID, SysGender> genders = genderRepository.findAllById(genderIds).stream()
                .filter(gender -> !gender.isDeleted())
                .collect(Collectors.toMap(SysGender::getGenderId, Function.identity()));
        Map<UUID, SysMaritalStatus> maritalStatuses =
                maritalStatusRepository.findAllById(maritalStatusIds).stream()
                        .filter(status -> !status.isDeleted())
                        .collect(Collectors.toMap(
                                SysMaritalStatus::getMaritalStatusId, Function.identity()));
        Map<UUID, EmployeeCategory> employeeCategories =
                employeeCategoryRepository.findAllById(categoryIds).stream()
                        .filter(category -> !category.isDeleted())
                        .collect(Collectors.toMap(
                                EmployeeCategory::getEmployeeCategoryId, Function.identity()));

        Set<UUID> missingManagerIds = new LinkedHashSet<>(managerIds);
        missingManagerIds.removeAll(employeeIds);
        Map<UUID, Employee> employeeMap = new HashMap<>();
        for (Employee employee : employees) {
            employeeMap.put(employee.getEmployeeId(), employee);
        }
        if (!missingManagerIds.isEmpty()) {
            for (Employee manager : employeeRepository.findActiveByIds(missingManagerIds)) {
                employeeMap.put(manager.getEmployeeId(), manager);
            }
        }

        return new LookupContext(
                departments, designations, employmentTypes, locations, branches,
                genders, maritalStatuses, employeeCategories, employeeMap);
    }

    private static Set<UUID> ids(Collection<Employee> employees, Function<Employee, UUID> extractor) {
        return employees.stream()
                .map(extractor)
                .filter(Objects::nonNull)
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    private static <T> String name(T value, Function<T, String> extractor) {
        return value == null ? null : extractor.apply(value);
    }

    private record LookupContext(
            Map<UUID, Department> departments,
            Map<UUID, Designation> designations,
            Map<UUID, EmploymentType> employmentTypes,
            Map<UUID, WorkLocation> workLocations,
            Map<UUID, Branch> branches,
            Map<UUID, SysGender> genders,
            Map<UUID, SysMaritalStatus> maritalStatuses,
            Map<UUID, EmployeeCategory> employeeCategories,
            Map<UUID, Employee> employees) {
    }
}
