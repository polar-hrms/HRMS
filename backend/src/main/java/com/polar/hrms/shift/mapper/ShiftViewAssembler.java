package com.polar.hrms.shift.mapper;

import com.polar.hrms.emp.entity.Employee;
import com.polar.hrms.emp.repository.EmployeeRepository;
import com.polar.hrms.org.entity.Department;
import com.polar.hrms.org.entity.WorkLocation;
import com.polar.hrms.org.repository.DepartmentRepository;
import com.polar.hrms.org.repository.WorkLocationRepository;
import com.polar.hrms.shift.dto.CurrentShiftResponse;
import com.polar.hrms.shift.dto.ShiftAssignmentResponse;
import com.polar.hrms.shift.dto.ShiftResponse;
import com.polar.hrms.shift.entity.Shift;
import com.polar.hrms.shift.entity.ShiftAssignment;
import com.polar.hrms.shift.entity.ShiftWorkingDay;
import com.polar.hrms.shift.repository.ShiftRepository;
import com.polar.hrms.shift.repository.ShiftWorkingDayRepository;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Loads the related rows needed by shift responses in batches so list
 * endpoints do not issue one query per row. Soft-deleted employees and shifts
 * are still resolved for assignment history; only live shifts are selectable
 * for new assignments.
 */
@Component
public class ShiftViewAssembler {

    private final ShiftWorkingDayRepository workingDayRepository;
    private final EmployeeRepository employeeRepository;
    private final ShiftRepository shiftRepository;
    private final WorkLocationRepository workLocationRepository;
    private final DepartmentRepository departmentRepository;

    public ShiftViewAssembler(
            ShiftWorkingDayRepository workingDayRepository,
            EmployeeRepository employeeRepository,
            ShiftRepository shiftRepository,
            WorkLocationRepository workLocationRepository,
            DepartmentRepository departmentRepository) {
        this.workingDayRepository = workingDayRepository;
        this.employeeRepository = employeeRepository;
        this.shiftRepository = shiftRepository;
        this.workLocationRepository = workLocationRepository;
        this.departmentRepository = departmentRepository;
    }

    public ShiftResponse toResponse(Shift shift) {
        Map<UUID, List<Integer>> days = workingDays(List.of(shift.getShiftId()));
        Map<UUID, String> locationNames = workLocationNames(List.of(shift));
        Map<UUID, String> departmentNames = departmentNames(List.of(shift));
        return ShiftMapper.toResponse(
                shift,
                days.getOrDefault(shift.getShiftId(), List.of()),
                locationName(locationNames, shift.getApplicableWorkLocationId()),
                departmentName(departmentNames, shift.getApplicableDepartmentId()));
    }

    public List<ShiftResponse> toResponses(List<Shift> shifts) {
        if (shifts.isEmpty()) {
            return List.of();
        }
        List<UUID> shiftIds = shifts.stream().map(Shift::getShiftId).toList();
        Map<UUID, List<Integer>> days = workingDays(shiftIds);
        Map<UUID, String> locationNames = workLocationNames(shifts);
        Map<UUID, String> departmentNames = departmentNames(shifts);
        return shifts.stream()
                .map(shift -> ShiftMapper.toResponse(
                        shift,
                        days.getOrDefault(shift.getShiftId(), List.of()),
                        locationName(locationNames, shift.getApplicableWorkLocationId()),
                        departmentName(departmentNames, shift.getApplicableDepartmentId())))
                .toList();
    }

    public ShiftAssignmentResponse toAssignmentResponse(ShiftAssignment assignment) {
        Employee employee = employeeRepository.findById(assignment.getEmployeeId()).orElse(null);
        Shift shift = shiftRepository.findById(assignment.getShiftId()).orElse(null);
        return ShiftMapper.toResponse(assignment, employee, shift);
    }

    public List<ShiftAssignmentResponse> toAssignmentResponses(List<ShiftAssignment> assignments) {
        if (assignments.isEmpty()) {
            return List.of();
        }
        Map<UUID, Employee> employees = employeeRepository.findAllById(
                        assignments.stream().map(ShiftAssignment::getEmployeeId).distinct().toList())
                .stream()
                .collect(Collectors.toMap(Employee::getEmployeeId, Function.identity()));
        Map<UUID, Shift> shifts = shiftRepository.findAllById(
                        assignments.stream().map(ShiftAssignment::getShiftId).distinct().toList())
                .stream()
                .collect(Collectors.toMap(Shift::getShiftId, Function.identity()));
        return assignments.stream()
                .map(assignment -> ShiftMapper.toResponse(
                        assignment,
                        employees.get(assignment.getEmployeeId()),
                        shifts.get(assignment.getShiftId())))
                .toList();
    }

    public CurrentShiftResponse toCurrentResponse(ShiftAssignment assignment, LocalDate asOfDate) {
        Employee employee = employeeRepository.findById(assignment.getEmployeeId()).orElse(null);
        Shift shift = shiftRepository.findById(assignment.getShiftId()).orElse(null);
        return ShiftMapper.toCurrent(assignment, employee, shift, asOfDate);
    }

    /** WF-SHIFT-003: swapped view: the employee works the counterpart's shift. */
    public CurrentShiftResponse toSwappedCurrentResponse(
            Employee employee,
            ShiftAssignment counterpartAssignment,
            Shift shift,
            LocalDate asOfDate,
            Employee counterpart) {
        return ShiftMapper.toCurrent(
                counterpartAssignment, employee, shift, asOfDate, true, counterpart);
    }

    /** WF-SHIFT-003: rotation-resolved view when there is no plain assignment. */
    public CurrentShiftResponse toRotationCurrentResponse(
            Employee employee, Shift shift, LocalDate asOfDate) {
        return ShiftMapper.toCurrent(null, employee, shift, asOfDate, false, null);
    }

    private Map<UUID, List<Integer>> workingDays(List<UUID> shiftIds) {
        Map<UUID, List<Integer>> result = new HashMap<>();
        for (ShiftWorkingDay day : workingDayRepository.findByShiftIds(shiftIds)) {
            result.computeIfAbsent(day.getShiftId(), key -> new ArrayList<>())
                    .add((int) day.getDayOfWeek());
        }
        return result;
    }

    /**
     * Resolves names for the current locations of the supplied shifts. The
     * repository lookup is tenant-scoped by RLS and also resolves
     * soft-deleted locations so historical shifts keep a readable label.
     */
    private Map<UUID, String> workLocationNames(List<Shift> shifts) {
        List<UUID> locationIds = shifts.stream()
                .map(Shift::getApplicableWorkLocationId)
                .filter(java.util.Objects::nonNull)
                .distinct()
                .toList();
        if (locationIds.isEmpty()) {
            return Map.of();
        }
        return workLocationRepository.findAllById(locationIds).stream()
                .collect(Collectors.toMap(
                        WorkLocation::getWorkLocationId,
                        WorkLocation::getWorkLocationName));
    }

    private Map<UUID, String> departmentNames(List<Shift> shifts) {
        List<UUID> departmentIds = shifts.stream()
                .map(Shift::getApplicableDepartmentId)
                .filter(java.util.Objects::nonNull)
                .distinct()
                .toList();
        if (departmentIds.isEmpty()) {
            return Map.of();
        }
        return departmentRepository.findAllById(departmentIds).stream()
                .collect(Collectors.toMap(
                        Department::getDepartmentId,
                        Department::getDepartmentName));
    }

    private static String locationName(Map<UUID, String> names, UUID locationId) {
        return locationId == null ? null : names.get(locationId);
    }

    private static String departmentName(Map<UUID, String> names, UUID departmentId) {
        return departmentId == null ? null : names.get(departmentId);
    }
}
