package com.polar.hrms.org.service;

import com.polar.hrms.audit.service.AuditService;
import com.polar.hrms.common.audit.AuditActor;
import com.polar.hrms.common.dto.PageResponse;
import com.polar.hrms.org.dto.OrgDepthDtos.JobGradeRequest;
import com.polar.hrms.org.dto.OrgDepthDtos.JobGradeResponse;
import com.polar.hrms.org.dto.OrgStatusUpdateRequest;
import com.polar.hrms.org.entity.JobGrade;
import com.polar.hrms.org.repository.JobGradeRepository;
import com.polar.hrms.org.repository.PositionRepository;
import com.polar.hrms.org.validation.OrgValidation;
import com.polar.hrms.security.AuthenticatedUser;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;

@Service
public class JobGradeService {

    private final JobGradeRepository jobGradeRepository;
    private final PositionRepository positionRepository;
    private final OrgDepthLookup lookup;
    private final TenantAwareTransactionCallback transactionCallback;
    private final AuditActor auditActor;
    private final AuditService auditService;

    public JobGradeService(JobGradeRepository jobGradeRepository,
                           PositionRepository positionRepository,
                           OrgDepthLookup lookup,
                           TenantAwareTransactionCallback transactionCallback,
                           AuditActor auditActor,
                           AuditService auditService) {
        this.jobGradeRepository = jobGradeRepository;
        this.positionRepository = positionRepository;
        this.lookup = lookup;
        this.transactionCallback = transactionCallback;
        this.auditActor = auditActor;
        this.auditService = auditService;
    }

    public PageResponse<JobGradeResponse> list(AuthenticatedUser principal, String q,
                                               Pageable pageable) {
        UUID tenantId = auditActor.requireTenantId(principal);
        String pattern = OrgDepthLookup.searchPattern(q);
        return transactionCallback.executeInTenant(tenantId, () -> {
            Page<JobGrade> page = jobGradeRepository.search(pattern, pageable);
            return PageResponse.of(page, page.getContent().stream()
                    .map(this::toResponse).toList());
        });
    }

    public JobGradeResponse get(UUID jobGradeId, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        return transactionCallback.executeInTenant(tenantId,
                () -> toResponse(loadActive(jobGradeId)));
    }

    public JobGradeResponse create(JobGradeRequest request, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        String code = OrgValidation.normalizeCode(request.gradeCode());
        short level = request.level().shortValue();
        return transactionCallback.executeInTenant(tenantId, () -> {
            OrgValidation.requireAvailableCode(
                    jobGradeRepository.existsActiveCode(code), "Job grade");
            requireUniqueLevel(level, null);
            validateBand(request.salaryBandMin(), request.salaryBandMax());
            lookup.requireCurrency(request.currencyId());
            JobGrade grade = new JobGrade(tenantId, code,
                    OrgValidation.normalizeName(request.gradeName()), level,
                    request.salaryBandMin(), request.salaryBandMax(),
                    request.currencyId(),
                    OrgValidation.normalizeOptional(request.description()), actorId);
            jobGradeRepository.saveAndFlush(grade);
            auditService.record("ORG_JOB_GRADE_CREATED", "JOB_GRADE", grade.getJobGradeId(),
                    Map.of("gradeCode", grade.getGradeCode()));
            return toResponse(grade);
        });
    }

    public JobGradeResponse update(UUID jobGradeId, JobGradeRequest request,
                                   AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        String code = OrgValidation.normalizeCode(request.gradeCode());
        short level = request.level().shortValue();
        return transactionCallback.executeInTenant(tenantId, () -> {
            JobGrade grade = loadActive(jobGradeId);
            OrgValidation.requireAvailableCode(
                    jobGradeRepository.existsActiveCodeExcluding(code, jobGradeId),
                    "Job grade");
            requireUniqueLevel(level, jobGradeId);
            validateBand(request.salaryBandMin(), request.salaryBandMax());
            lookup.requireCurrency(request.currencyId());
            grade.update(code, OrgValidation.normalizeName(request.gradeName()), level,
                    request.salaryBandMin(), request.salaryBandMax(), request.currencyId(),
                    OrgValidation.normalizeOptional(request.description()), actorId);
            jobGradeRepository.saveAndFlush(grade);
            auditService.record("ORG_JOB_GRADE_UPDATED", "JOB_GRADE", grade.getJobGradeId(),
                    Map.of("gradeCode", grade.getGradeCode()));
            return toResponse(grade);
        });
    }

    public JobGradeResponse updateStatus(UUID jobGradeId, OrgStatusUpdateRequest request,
                                         AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        boolean active = "ACTIVE".equals(request.status());
        return transactionCallback.executeInTenant(tenantId, () -> {
            JobGrade grade = loadActive(jobGradeId);
            grade.changeActive(active, actorId);
            jobGradeRepository.saveAndFlush(grade);
            auditService.record("ORG_JOB_GRADE_UPDATED", "JOB_GRADE", grade.getJobGradeId(),
                    Map.of("active", active));
            return toResponse(grade);
        });
    }

    public void delete(UUID jobGradeId, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        transactionCallback.executeInTenant(tenantId, () -> {
            JobGrade grade = loadActive(jobGradeId);
            if (positionRepository.existsForJobGrade(jobGradeId)) {
                throw OrgValidation.validationError(
                        "Job grade is used by positions and cannot be deleted");
            }
            grade.softDelete(actorId);
            jobGradeRepository.saveAndFlush(grade);
            auditService.record("ORG_JOB_GRADE_DELETED", "JOB_GRADE", grade.getJobGradeId(),
                    Map.of("gradeCode", grade.getGradeCode()));
            return null;
        });
    }

    private void requireUniqueLevel(short level, UUID excludedId) {
        if (jobGradeRepository.existsActiveLevel(level, excludedId)) {
            throw OrgValidation.validationError(
                    "Another job grade already uses level " + level);
        }
    }

    private void validateBand(BigDecimal min, BigDecimal max) {
        if (min != null && max != null && min.compareTo(max) > 0) {
            throw OrgValidation.validationError(
                    "Salary band minimum cannot exceed the maximum");
        }
    }

    private JobGrade loadActive(UUID jobGradeId) {
        return jobGradeRepository.findActiveById(jobGradeId)
                .orElseThrow(() -> OrgValidation.notFound("Job grade"));
    }

    private JobGradeResponse toResponse(JobGrade grade) {
        return new JobGradeResponse(
                grade.getJobGradeId(),
                grade.getGradeCode(),
                grade.getGradeName(),
                grade.getLevel(),
                grade.getSalaryBandMin(),
                grade.getSalaryBandMax(),
                grade.getCurrencyId(),
                lookup.currencyCode(grade.getCurrencyId()),
                grade.getDescription(),
                grade.isActive(),
                grade.getCreatedAt(),
                grade.getUpdatedAt());
    }
}
