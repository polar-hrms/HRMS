package com.polar.hrms.shift.service;

import com.polar.hrms.shift.entity.Shift;
import com.polar.hrms.shift.entity.ShiftSwapRequest;
import com.polar.hrms.shift.repository.ShiftAssignmentRepository;
import com.polar.hrms.shift.repository.ShiftRepository;
import com.polar.hrms.shift.repository.ShiftSwapRequestRepository;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Single implementation of the D-33 shift lookup used by attendance writes and
 * dashboard reads.
 *
 * <p>An overnight shift belongs to the calendar date on which it starts. During
 * the early-morning tail of yesterday's overnight shift the employee is still
 * inside that shift, so the previous day's assignment is the active one; after
 * the shift end the current day's assignment applies.</p>
 */
@Service
public class EmployeeShiftLookup {

    private final ShiftAssignmentRepository assignmentRepository;
    private final ShiftRepository shiftRepository;
    private final ShiftRotationService rotationService;
    private final ShiftSwapRequestRepository swapRepository;

    public EmployeeShiftLookup(
            ShiftAssignmentRepository assignmentRepository,
            ShiftRepository shiftRepository,
            ShiftRotationService rotationService,
            ShiftSwapRequestRepository swapRepository) {
        this.assignmentRepository = assignmentRepository;
        this.shiftRepository = shiftRepository;
        this.rotationService = rotationService;
        this.swapRepository = swapRepository;
    }

    /**
     * Resolution order: an approved swap for the date (the employee works the
     * colleague's shift), then an active rotation assignment, then the plain
     * effective-dated shift assignment.
     */
    public Optional<Shift> shiftOn(UUID employeeId, LocalDate date) {
        Optional<ShiftSwapRequest> swap = swapFor(employeeId, date);
        if (swap.isPresent()) {
            return assignedShift(counterpartOf(swap.get(), employeeId), date);
        }
        return assignedShift(employeeId, date);
    }

    /** WF-SHIFT-003: the approved swap (if any) that applies to the employee on the date. */
    public Optional<ShiftSwapRequest> swapFor(UUID employeeId, LocalDate date) {
        List<ShiftSwapRequest> swaps =
                swapRepository.findApprovedForEmployeeOnDate(employeeId, date);
        return swaps.isEmpty() ? Optional.empty() : Optional.of(swaps.get(0));
    }

    /** The other employee in a swap request. */
    public UUID counterpartOf(ShiftSwapRequest swap, UUID employeeId) {
        return swap.getRequesterId().equals(employeeId)
                ? swap.getTargetEmployeeId()
                : swap.getRequesterId();
    }

    private Optional<Shift> assignedShift(UUID employeeId, LocalDate date) {
        Optional<Shift> rotation = rotationService.shiftOn(employeeId, date);
        if (rotation.isPresent()) {
            return rotation;
        }
        return assignmentRepository.findCurrent(employeeId, date)
                .flatMap(assignment -> shiftRepository.findById(assignment.getShiftId()));
    }

    /**
     * True when the current tenant-local wall-clock time is still inside an
     * overnight shift that started yesterday.
     */
    public boolean isActiveOvernightTail(Shift previousShift, LocalTime localTime) {
        return previousShift != null
                && previousShift.isOvernight()
                && localTime.isBefore(previousShift.getEndTime());
    }
}
