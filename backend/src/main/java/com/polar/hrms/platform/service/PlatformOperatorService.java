package com.polar.hrms.platform.service;

import com.polar.hrms.audit.service.AuditService;
import com.polar.hrms.auth.service.AuthLoginAttemptService;
import com.polar.hrms.auth.service.EmailService;
import com.polar.hrms.auth.service.MfaService;
import com.polar.hrms.auth.service.PasswordPolicy;
import com.polar.hrms.exception.BusinessException;
import com.polar.hrms.platform.dto.PlatformOperatorDtos.CreateOperatorRequest;
import com.polar.hrms.platform.dto.PlatformOperatorDtos.OperatorSummary;
import com.polar.hrms.platform.dto.PlatformOperatorDtos.ResetOperatorPasswordRequest;
import com.polar.hrms.platform.dto.PlatformOperatorDtos.UpdateOperatorRequest;
import com.polar.hrms.platform.entity.PlatformUser;
import com.polar.hrms.platform.repository.PlatformRefreshTokenRepository;
import com.polar.hrms.platform.repository.PlatformUserRepository;
import com.polar.hrms.security.AuthenticatedUser;
import com.polar.hrms.security.PlatformRoles;
import com.polar.hrms.tenant.PlatformAdminTransactionCallback;
import com.polar.hrms.tenant.entity.Tenant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * PADM-004: Owner-only management of named platform operators with roles,
 * disable/enable, password reset, MFA reset, unlock and the last-Owner guard.
 */
@Service
public class PlatformOperatorService {

    private static final Logger log = LoggerFactory.getLogger(PlatformOperatorService.class);

    private final PlatformUserRepository platformUserRepository;
    private final PlatformRefreshTokenRepository platformRefreshTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final PasswordPolicy passwordPolicy;
    private final AuthLoginAttemptService loginAttemptService;
    private final MfaService mfaService;
    private final EmailService emailService;
    private final AuditService auditService;
    private final PlatformAdminTransactionCallback platformAdminCallback;

    public PlatformOperatorService(
            PlatformUserRepository platformUserRepository,
            PlatformRefreshTokenRepository platformRefreshTokenRepository,
            PasswordEncoder passwordEncoder,
            PasswordPolicy passwordPolicy,
            AuthLoginAttemptService loginAttemptService,
            MfaService mfaService,
            EmailService emailService,
            AuditService auditService,
            PlatformAdminTransactionCallback platformAdminCallback) {
        this.platformUserRepository = platformUserRepository;
        this.platformRefreshTokenRepository = platformRefreshTokenRepository;
        this.passwordEncoder = passwordEncoder;
        this.passwordPolicy = passwordPolicy;
        this.loginAttemptService = loginAttemptService;
        this.mfaService = mfaService;
        this.emailService = emailService;
        this.auditService = auditService;
        this.platformAdminCallback = platformAdminCallback;
    }

    public List<OperatorSummary> list() {
        return platformUserRepository.findAll().stream()
                .filter(user -> !user.isDeleted())
                .sorted(Comparator.comparing(PlatformUser::getCreatedAt))
                .map(PlatformOperatorService::toSummary)
                .toList();
    }

    public OperatorSummary create(CreateOperatorRequest request, AuthenticatedUser actor) {
        String email = request.email().trim().toLowerCase(Locale.ROOT);
        String role = normalizeRole(request.role());
        passwordPolicy.validate(request.initialPassword());
        if (platformUserRepository.findByEmailIgnoreCase(email).isPresent()) {
            throw new BusinessException(
                    HttpStatus.CONFLICT, "OPERATOR_EMAIL_EXISTS",
                    "A platform operator already uses this email address");
        }
        String displayName = request.displayName().trim();
        PlatformUser created = platformAdminCallback.execute(() -> {
            PlatformUser user = platformUserRepository.saveAndFlush(new PlatformUser(
                    email,
                    passwordEncoder.encode(request.initialPassword()),
                    displayName,
                    role,
                    actor.userId()));
            Map<String, Object> metadata = new LinkedHashMap<>();
            metadata.put("role", role);
            auditService.record("PLATFORM_OPERATOR_INVITED", "PLATFORM_OPERATOR",
                    user.getPlatformUserId(), metadata);
            return user;
        });
        return toSummary(created);
    }

    public OperatorSummary update(UUID targetId, UpdateOperatorRequest request, AuthenticatedUser actor) {
        return platformAdminCallback.execute(() -> {
            PlatformUser target = require(targetId);
            boolean changed = false;
            if (request.role() != null && !request.role().isBlank()) {
                String role = normalizeRole(request.role());
                if (!role.equals(target.getRole())) {
                    if (PlatformRoles.OWNER.equals(target.getRole())
                            && !PlatformRoles.OWNER.equals(role)) {
                        requireAnotherActiveOwner(targetId);
                    }
                    target.changeRole(role, actor.userId());
                    platformRefreshTokenRepository.revokeAllForUser(targetId, Instant.now());
                    changed = true;
                }
            }
            if (request.displayName() != null && !request.displayName().isBlank()) {
                target.changeDisplayName(request.displayName().trim(), actor.userId());
                changed = true;
            }
            if (!changed) {
                return toSummary(target);
            }
            platformUserRepository.saveAndFlush(target);
            Map<String, Object> metadata = new LinkedHashMap<>();
            metadata.put("role", target.getRole());
            auditService.record("PLATFORM_OPERATOR_UPDATED", "PLATFORM_OPERATOR",
                    targetId, metadata);
            return toSummary(target);
        });
    }

    public void disable(UUID targetId, AuthenticatedUser actor) {
        if (targetId.equals(actor.userId())) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST, "SELF_DISABLE_NOT_ALLOWED",
                    "You cannot disable your own operator account");
        }
        platformAdminCallback.execute(() -> {
            PlatformUser target = require(targetId);
            if (!target.isActive()) {
                return null;
            }
            requireAnotherActiveOwner(targetId);
            target.disable(actor.userId());
            platformUserRepository.saveAndFlush(target);
            platformRefreshTokenRepository.revokeAllForUser(targetId, Instant.now());
            loginAttemptService.unlock(target.getEmail());
            auditService.record("PLATFORM_OPERATOR_DISABLED", "PLATFORM_OPERATOR",
                    targetId, new LinkedHashMap<>());
            return null;
        });
    }

    public OperatorSummary enable(UUID targetId, AuthenticatedUser actor) {
        return platformAdminCallback.execute(() -> {
            PlatformUser target = require(targetId);
            if (!target.isActive()) {
                target.enable(actor.userId());
                platformUserRepository.saveAndFlush(target);
                auditService.record("PLATFORM_OPERATOR_ENABLED", "PLATFORM_OPERATOR",
                        targetId, new LinkedHashMap<>());
            }
            return toSummary(target);
        });
    }

    public void resetPassword(
            UUID targetId, ResetOperatorPasswordRequest request, AuthenticatedUser actor) {
        if (targetId.equals(actor.userId())) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST, "SELF_RESET_NOT_ALLOWED",
                    "Use change password for your own account");
        }
        passwordPolicy.validate(request.newPassword());
        String email = platformAdminCallback.execute(() -> {
            PlatformUser target = require(targetId);
            target.changePasswordHash(
                    passwordEncoder.encode(request.newPassword()), actor.userId());
            platformUserRepository.saveAndFlush(target);
            platformRefreshTokenRepository.revokeAllForUser(targetId, Instant.now());
            loginAttemptService.unlock(target.getEmail());
            auditService.record("PLATFORM_OPERATOR_PASSWORD_RESET", "PLATFORM_OPERATOR",
                    targetId, new LinkedHashMap<>());
            return target.getEmail();
        });
        try {
            emailService.sendPasswordChangedEmail(email);
        } catch (RuntimeException ex) {
            log.warn("Failed to send operator password reset email for user {}", targetId);
        }
    }

    public void resetMfa(UUID targetId, AuthenticatedUser actor) {
        if (targetId.equals(actor.userId())) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST, "SELF_RESET_NOT_ALLOWED",
                    "Use security settings for your own account");
        }
        require(targetId);
        mfaService.resetPlatformUser(targetId, actor.userId());
        platformAdminCallback.execute(() -> {
            platformRefreshTokenRepository.revokeAllForUser(targetId, Instant.now());
            return null;
        });
    }

    public void unlock(UUID targetId, AuthenticatedUser actor) {
        platformAdminCallback.execute(() -> {
            PlatformUser target = require(targetId);
            loginAttemptService.unlock(target.getEmail());
            auditService.record("PLATFORM_OPERATOR_UNLOCKED", "PLATFORM_OPERATOR",
                    targetId, new LinkedHashMap<>());
            return null;
        });
    }

    private PlatformUser require(UUID targetId) {
        PlatformUser target = platformUserRepository.findById(targetId)
                .filter(user -> !user.isDeleted())
                .orElseThrow(() -> new BusinessException(
                        HttpStatus.NOT_FOUND, "OPERATOR_NOT_FOUND",
                        "Platform operator was not found"));
        return target;
    }

    private void requireAnotherActiveOwner(UUID targetId) {
        long owners = platformUserRepository.findAllForOwnerGuard().stream()
                .filter(user -> !user.isDeleted())
                .filter(PlatformUser::isActive)
                .filter(user -> user.getStatus() == Tenant.STATUS_ACTIVE)
                .filter(user -> PlatformRoles.OWNER.equals(user.getRole()))
                .filter(user -> !user.getPlatformUserId().equals(targetId))
                .count();
        if (owners == 0) {
            throw new BusinessException(
                    HttpStatus.CONFLICT, "LAST_OWNER",
                    "At least one active platform Owner must remain");
        }
    }

    private String normalizeRole(String role) {
        String normalized = role == null ? "" : role.trim().toUpperCase(Locale.ROOT);
        if (!PlatformRoles.isValid(normalized)) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
                    "Role must be OWNER, BILLING, COMPLIANCE, SUPPORT or AUDITOR");
        }
        return normalized;
    }

    private static OperatorSummary toSummary(PlatformUser user) {
        return new OperatorSummary(
                user.getPlatformUserId(),
                user.getEmail(),
                user.getDisplayName(),
                user.getRole(),
                user.isActive(),
                user.getCreatedAt(),
                user.getUpdatedAt());
    }
}
