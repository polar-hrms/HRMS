package com.polar.hrms.att.service;

import com.polar.hrms.att.dto.AttendancePeriodLockRequest;
import com.polar.hrms.att.dto.AttendancePeriodLockResponse;
import com.polar.hrms.att.entity.AttendancePeriodLock;
import com.polar.hrms.att.mapper.AttendanceMapper;
import com.polar.hrms.att.repository.AttendancePeriodLockRepository;
import com.polar.hrms.att.validation.AttendanceValidation;
import com.polar.hrms.audit.service.AuditService;
import com.polar.hrms.common.audit.AuditActor;
import com.polar.hrms.exception.BusinessException;
import com.polar.hrms.security.AuthenticatedUser;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class AttendancePeriodLockService {

    private final AttendancePeriodLockRepository lockRepository;
    private final TenantAwareTransactionCallback transactionCallback;
    private final AuditActor auditActor;
    private final AuditService auditService;

    public AttendancePeriodLockService(
            AttendancePeriodLockRepository lockRepository,
            TenantAwareTransactionCallback transactionCallback,
            AuditActor auditActor,
            AuditService auditService) {
        this.lockRepository = lockRepository;
        this.transactionCallback = transactionCallback;
        this.auditActor = auditActor;
        this.auditService = auditService;
    }

    public List<AttendancePeriodLockResponse> list(Integer year, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        return transactionCallback.executeInTenant(tenantId, () ->
                lockRepository.findAllForYear(year).stream()
                        .map(AttendanceMapper::toResponse)
                        .toList());
    }

    public AttendancePeriodLockResponse lock(
            AttendancePeriodLockRequest request, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        AttendanceValidation.validatePeriod(request.year(), request.month());
        return transactionCallback.executeInTenant(tenantId, () -> {
            if (lockRepository.existsActiveLock(request.year(), request.month())) {
                throw AttendanceValidation.periodAlreadyLocked(request.year(), request.month());
            }
            AttendancePeriodLock lock = new AttendancePeriodLock(
                    tenantId, request.year(), request.month(), actorId);
            AttendancePeriodLock saved = lockRepository.saveAndFlush(lock);
            auditService.record("ATTENDANCE_PERIOD_LOCKED", "ATTENDANCE_PERIOD_LOCK",
                    saved.getPeriodLockId(),
                    Map.of("year", request.year(), "month", request.month()));
            return AttendanceMapper.toResponse(saved);
        });
    }

    public AttendancePeriodLockResponse reopen(UUID periodLockId, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        return transactionCallback.executeInTenant(tenantId, () -> {
            AttendancePeriodLock lock = lockRepository.findActiveById(periodLockId)
                    .orElseThrow(() -> AttendanceValidation.notFound("Attendance period lock"));
            if (!lock.isLocked()) {
                throw new BusinessException(
                        HttpStatus.CONFLICT,
                        "ATTENDANCE_PERIOD_NOT_LOCKED",
                        "This attendance period is already open");
            }
            lock.reopen(actorId);
            AttendancePeriodLock saved = lockRepository.saveAndFlush(lock);
            auditService.record("ATTENDANCE_PERIOD_REOPENED", "ATTENDANCE_PERIOD_LOCK",
                    saved.getPeriodLockId(),
                    Map.of("year", lock.getLockYear(), "month", lock.getLockMonth()));
            return AttendanceMapper.toResponse(saved);
        });
    }

    /**
     * Must be called inside the tenant transaction. An active lock blocks
     * employee-initiated attendance changes; authorized HR corrections remain
     * possible and are recorded in the attendance history.
     */
    public boolean isLocked(LocalDate attendanceDate) {
        return lockRepository.existsActiveLock(
                attendanceDate.getYear(), attendanceDate.getMonthValue());
    }
}
