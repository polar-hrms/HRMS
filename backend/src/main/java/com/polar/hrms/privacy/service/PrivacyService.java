package com.polar.hrms.privacy.service;

import com.polar.hrms.audit.service.AuditService;
import com.polar.hrms.common.audit.AuditActor;
import com.polar.hrms.emp.repository.EmployeeRepository;
import com.polar.hrms.exception.BusinessException;
import com.polar.hrms.privacy.dto.PrivacyDtos.PrivacyConsentRecordResponse;
import com.polar.hrms.privacy.dto.PrivacyDtos.PrivacyNoticeCatalogResponse;
import com.polar.hrms.privacy.dto.PrivacyDtos.PrivacyNoticeResponse;
import com.polar.hrms.privacy.dto.PrivacyDtos.PublishPrivacyNoticeRequest;
import com.polar.hrms.privacy.dto.PrivacyDtos.WithdrawConsentRequest;
import com.polar.hrms.privacy.entity.PrivacyConsentRecord;
import com.polar.hrms.privacy.entity.PrivacyNotice;
import com.polar.hrms.privacy.repository.PrivacyConsentRecordRepository;
import com.polar.hrms.privacy.repository.PrivacyNoticeRepository;
import com.polar.hrms.security.AuthenticatedUser;
import com.polar.hrms.tenant.PlatformAdminTransactionCallback;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import jakarta.persistence.EntityManager;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * GAP-M10-01: versioned privacy notice and append-only consent records.
 * The placeholder notice is non-blocking per owner decision 4.
 */
@Service
public class PrivacyService {

    public static final String PURPOSE_CORE_HR = "CORE_HR";
    public static final String PURPOSE_OPTIONAL_SENSITIVE = "OPTIONAL_SENSITIVE_DATA";
    public static final String ACTION_ACCEPTED = "ACCEPTED";
    public static final String ACTION_WITHDRAWN = "WITHDRAWN";

    private final PrivacyNoticeRepository noticeRepository;
    private final PrivacyConsentRecordRepository consentRepository;
    private final EmployeeRepository employeeRepository;
    private final TenantAwareTransactionCallback transactionCallback;
    private final PlatformAdminTransactionCallback platformAdminCallback;
    private final AuditActor auditActor;
    private final AuditService auditService;
    private final EntityManager entityManager;

    public PrivacyService(
            PrivacyNoticeRepository noticeRepository,
            PrivacyConsentRecordRepository consentRepository,
            EmployeeRepository employeeRepository,
            TenantAwareTransactionCallback transactionCallback,
            PlatformAdminTransactionCallback platformAdminCallback,
            AuditActor auditActor,
            AuditService auditService,
            EntityManager entityManager) {
        this.noticeRepository = noticeRepository;
        this.consentRepository = consentRepository;
        this.employeeRepository = employeeRepository;
        this.transactionCallback = transactionCallback;
        this.platformAdminCallback = platformAdminCallback;
        this.auditActor = auditActor;
        this.auditService = auditService;
        this.entityManager = entityManager;
    }

    public PrivacyNoticeResponse currentNotice(AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        return transactionCallback.executeInTenant(tenantId, () -> {
            PrivacyNotice notice = effectiveNotice(tenantId);
            return toResponse(tenantId, principal.userId(), notice, notice, true);
        });
    }

    public PrivacyNoticeResponse acceptNotice(
            AuthenticatedUser principal,
            HttpServletRequest request) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        String ipAddress = clientIp(request);
        String userAgent = truncate(request.getHeader("User-Agent"), 500);
        return transactionCallback.executeInTenant(tenantId, () -> {
            PrivacyNotice notice = effectiveNotice(tenantId);
            UUID employeeId = employeeRepository.findActiveByTenantUserId(actorId)
                    .map(employee -> employee.getEmployeeId())
                    .orElse(null);
            consentRepository.save(new PrivacyConsentRecord(
                    tenantId, actorId, employeeId, notice.getNoticeId(),
                    notice.getVersion(), PURPOSE_CORE_HR, ACTION_ACCEPTED,
                    ipAddress, userAgent, actorId));
            consentRepository.save(new PrivacyConsentRecord(
                    tenantId, actorId, employeeId, notice.getNoticeId(),
                    notice.getVersion(), PURPOSE_OPTIONAL_SENSITIVE, ACTION_ACCEPTED,
                    ipAddress, userAgent, actorId));
            consentRepository.flush();
            auditService.record("PRIVACY_NOTICE_ACCEPTED", "PRIVACY_NOTICE",
                    notice.getNoticeId(), Map.of(
                            "version", notice.getVersion(),
                            "purposes", PURPOSE_CORE_HR + "," + PURPOSE_OPTIONAL_SENSITIVE));
            return toResponse(tenantId, actorId, notice, notice, true);
        });
    }

    public PrivacyConsentRecordResponse withdrawConsent(
            AuthenticatedUser principal,
            WithdrawConsentRequest request,
            HttpServletRequest httpRequest) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        String purpose = request.purpose().trim().toUpperCase(Locale.ROOT);
        if (PURPOSE_CORE_HR.equals(purpose)) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "CORE_PURPOSE_REQUIRED",
                    "Core HR processing consent cannot be withdrawn while your account is active");
        }
        if (!PURPOSE_OPTIONAL_SENSITIVE.equals(purpose)) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_CONSENT_PURPOSE",
                    "Only optional sensitive data consent can be withdrawn");
        }
        String ipAddress = clientIp(httpRequest);
        String userAgent = truncate(httpRequest.getHeader("User-Agent"), 500);
        return transactionCallback.executeInTenant(tenantId, () -> {
            PrivacyNotice notice = effectiveNotice(tenantId);
            UUID employeeId = employeeRepository.findActiveByTenantUserId(actorId)
                    .map(employee -> employee.getEmployeeId())
                    .orElse(null);
            PrivacyConsentRecord record = new PrivacyConsentRecord(
                    tenantId, actorId, employeeId, notice.getNoticeId(),
                    notice.getVersion(), purpose, ACTION_WITHDRAWN,
                    ipAddress, userAgent, actorId);
            consentRepository.saveAndFlush(record);
            auditService.record("PRIVACY_NOTICE_WITHDRAWN", "PRIVACY_NOTICE",
                    notice.getNoticeId(), Map.of(
                            "version", notice.getVersion(), "purpose", purpose));
            return toResponse(record);
        });
    }

    public List<PrivacyConsentRecordResponse> consentHistory(AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        return transactionCallback.executeInTenant(tenantId, () ->
                consentRepository
                        .findByTenantIdAndUserIdAndIsDeletedFalseOrderByRecordedAtDescConsentIdDesc(
                                tenantId, principal.userId())
                        .stream()
                        .map(this::toResponse)
                        .toList());
    }

    /**
     * Blocks optional sensitive-data processing (bank/statutory fields) when the
     * employee has withdrawn optional consent. Absence of a record means no
     * withdrawal, because the placeholder notice is non-blocking.
     */
    public void requireOptionalProcessingAllowed(UUID tenantId, UUID userId) {
        if (tenantId == null || userId == null) {
            return;
        }
        boolean withdrawn = consentRepository
                .findFirstByTenantIdAndUserIdAndPurposeAndIsDeletedFalseOrderByRecordedAtDescConsentIdDesc(
                        tenantId, userId, PURPOSE_OPTIONAL_SENSITIVE)
                .map(record -> ACTION_WITHDRAWN.equals(record.getAction()))
                .orElse(false);
        if (withdrawn) {
            throw new BusinessException(
                    HttpStatus.FORBIDDEN,
                    "OPTIONAL_CONSENT_WITHDRAWN",
                    "The employee has withdrawn optional sensitive data processing consent");
        }
    }

    public PrivacyNoticeCatalogResponse tenantCatalog(AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        return transactionCallback.executeInTenant(tenantId, () -> {
            PrivacyNotice effective = effectiveNotice(tenantId);
            List<PrivacyNoticeResponse> notices = new ArrayList<>();
            for (PrivacyNotice platform : noticeRepository
                    .findByTenantIdIsNullAndIsDeletedFalseOrderByPublishedAtDesc()) {
                notices.add(toResponse(tenantId, principal.userId(), platform, effective, false));
            }
            for (PrivacyNotice tenantNotice : noticeRepository
                    .findByTenantIdAndIsDeletedFalseOrderByPublishedAtDesc(tenantId)) {
                notices.add(toResponse(tenantId, principal.userId(), tenantNotice, effective, false));
            }
            notices.sort(Comparator.comparing(
                    PrivacyNoticeResponse::publishedAt).reversed());
            String platformDefaultVersion = noticeRepository
                    .findFirstByTenantIdIsNullAndIsDeletedFalseOrderByPublishedAtDesc()
                    .map(PrivacyNotice::getVersion)
                    .orElse(null);
            return new PrivacyNoticeCatalogResponse(
                    platformDefaultVersion,
                    effective.getVersion(),
                    effective.getTenantId() != null,
                    notices);
        });
    }

    public PrivacyNoticeResponse publishTenantNotice(
            AuthenticatedUser principal,
            PublishPrivacyNoticeRequest request) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        String version = requireText(request.version(), "Version", 40);
        String title = requireText(request.title(), "Title", 200);
        String content = requireText(request.content(), "Content", 20000);
        String purposeSummary = requireText(request.purposeSummary(), "Purpose summary", 2000);
        return transactionCallback.executeInTenant(tenantId, () -> {
            if (noticeRepository.existsByTenantIdAndVersionAndIsDeletedFalse(tenantId, version)) {
                throw new BusinessException(
                        HttpStatus.CONFLICT,
                        "PRIVACY_NOTICE_VERSION_EXISTS",
                        "A privacy notice with this version already exists");
            }
            PrivacyNotice notice = new PrivacyNotice(
                    tenantId, version, title, content, purposeSummary,
                    request.effectiveFrom(), actorId);
            noticeRepository.saveAndFlush(notice);
            auditService.record("PRIVACY_NOTICE_PUBLISHED", "PRIVACY_NOTICE",
                    notice.getNoticeId(), Map.of(
                            "version", notice.getVersion(), "scope", "TENANT"));
            notifyTenantUsers(tenantId, notice);
            return toResponse(tenantId, actorId, notice, notice, false);
        });
    }

    public PrivacyNoticeCatalogResponse platformCatalog(AuthenticatedUser principal) {
        return platformAdminCallback.execute(() -> {
            List<PrivacyNotice> notices = noticeRepository
                    .findByTenantIdIsNullAndIsDeletedFalseOrderByPublishedAtDesc();
            PrivacyNotice effective = notices.isEmpty() ? null : notices.get(0);
            List<PrivacyNoticeResponse> responses = notices.stream()
                    .map(notice -> toResponse(null, principal.userId(), notice, effective, false))
                    .toList();
            return new PrivacyNoticeCatalogResponse(
                    effective == null ? null : effective.getVersion(),
                    effective == null ? null : effective.getVersion(),
                    false,
                    responses);
        });
    }

    public PrivacyNoticeResponse publishPlatformNotice(
            AuthenticatedUser principal,
            PublishPrivacyNoticeRequest request) {
        String version = requireText(request.version(), "Version", 40);
        String title = requireText(request.title(), "Title", 200);
        String content = requireText(request.content(), "Content", 20000);
        String purposeSummary = requireText(request.purposeSummary(), "Purpose summary", 2000);
        return platformAdminCallback.execute(() -> {
            if (noticeRepository.existsByTenantIdIsNullAndVersionAndIsDeletedFalse(version)) {
                throw new BusinessException(
                        HttpStatus.CONFLICT,
                        "PRIVACY_NOTICE_VERSION_EXISTS",
                        "A platform privacy notice with this version already exists");
            }
            PrivacyNotice notice = new PrivacyNotice(
                    null, version, title, content, purposeSummary,
                    request.effectiveFrom(), principal.userId());
            noticeRepository.saveAndFlush(notice);
            auditService.recordPlatformEvent(
                    principal.userId(), "PRIVACY_NOTICE_PUBLISHED", "PRIVACY_NOTICE",
                    notice.getNoticeId(), Map.of(
                            "version", notice.getVersion(), "scope", "PLATFORM"));
            return toResponse(null, principal.userId(), notice, notice, false);
        });
    }

    private PrivacyNotice effectiveNotice(UUID tenantId) {
        return noticeRepository
                .findFirstByTenantIdAndIsDeletedFalseOrderByPublishedAtDesc(tenantId)
                .or(() -> noticeRepository
                        .findFirstByTenantIdIsNullAndIsDeletedFalseOrderByPublishedAtDesc())
                .orElseThrow(() -> new BusinessException(
                        HttpStatus.NOT_FOUND,
                        "PRIVACY_NOTICE_NOT_FOUND",
                        "No privacy notice is published"));
    }

    private void notifyTenantUsers(UUID tenantId, PrivacyNotice notice) {
        entityManager.createNativeQuery("""
                INSERT INTO polar_notif.notif_notifications
                    (notification_id, tenant_id, user_id, template_code, title, body,
                     entity_type, entity_id, action_url, is_read, created_at)
                SELECT gen_random_uuid(), ?1, u.tenant_user_id,
                       'PRIVACY_NOTICE_PUBLISHED', ?2, ?3,
                       'PRIVACY_NOTICE', ?4, '/dashboard/privacy', FALSE, CURRENT_TIMESTAMP
                FROM polar_tenant.tenant_users u
                WHERE u.tenant_id = ?1
                  AND u.is_deleted = FALSE
                  AND u.is_active = TRUE
                ON CONFLICT DO NOTHING
                """)
                .setParameter(1, tenantId)
                .setParameter(2, "Privacy notice updated to version " + notice.getVersion())
                .setParameter(3, "Review and accept the new privacy notice version "
                        + notice.getVersion() + ".")
                .setParameter(4, notice.getNoticeId())
                .executeUpdate();
    }

    private PrivacyNoticeResponse toResponse(
            UUID tenantId,
            UUID userId,
            PrivacyNotice notice,
            PrivacyNotice effective,
            boolean computeConsent) {
        boolean accepted = false;
        boolean optionalWithdrawn = false;
        if (computeConsent && tenantId != null && userId != null) {
            accepted = consentRepository
                    .existsByTenantIdAndUserIdAndNoticeIdAndPurposeAndActionAndIsDeletedFalse(
                            tenantId, userId, notice.getNoticeId(),
                            PURPOSE_CORE_HR, ACTION_ACCEPTED);
            optionalWithdrawn = consentRepository
                    .findFirstByTenantIdAndUserIdAndPurposeAndIsDeletedFalseOrderByRecordedAtDescConsentIdDesc(
                            tenantId, userId, PURPOSE_OPTIONAL_SENSITIVE)
                    .map(record -> ACTION_WITHDRAWN.equals(record.getAction()))
                    .orElse(false);
        }
        return new PrivacyNoticeResponse(
                notice.getNoticeId(),
                notice.getVersion(),
                notice.getTitle(),
                notice.getContent(),
                notice.getPurposeSummary(),
                notice.getEffectiveFrom(),
                notice.getPublishedAt(),
                notice.getTenantId() != null,
                effective != null && effective.getNoticeId().equals(notice.getNoticeId()),
                accepted,
                optionalWithdrawn);
    }

    private PrivacyConsentRecordResponse toResponse(PrivacyConsentRecord record) {
        return new PrivacyConsentRecordResponse(
                record.getConsentId(),
                record.getNoticeId(),
                record.getNoticeVersion(),
                record.getPurpose(),
                record.getAction(),
                record.getRecordedAt(),
                record.getIpAddress(),
                record.getUserAgent());
    }

    private String requireText(String value, String label, int maxLength) {
        String normalized = value == null ? null : value.trim();
        if (normalized == null || normalized.isEmpty()) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", label + " is required");
        }
        if (normalized.length() > maxLength) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "VALIDATION_ERROR",
                    label + " must be at most " + maxLength + " characters");
        }
        return normalized;
    }

    private String clientIp(HttpServletRequest request) {
        String remote = request.getRemoteAddr();
        return remote == null || remote.isBlank() ? "unknown" : remote;
    }

    private String truncate(String value, int maxLength) {
        if (value == null) {
            return null;
        }
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }
}
