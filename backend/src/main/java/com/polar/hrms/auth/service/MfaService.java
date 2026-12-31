package com.polar.hrms.auth.service;

import com.polar.hrms.audit.service.AuditService;
import com.polar.hrms.auth.dto.MfaEnrollResponse;
import com.polar.hrms.auth.dto.MfaStatusResponse;
import com.polar.hrms.auth.dto.MfaVerifyResponse;
import com.polar.hrms.auth.entity.MfaCredential;
import com.polar.hrms.auth.entity.MfaRecoveryCode;
import com.polar.hrms.auth.exception.AccountLockedException;
import com.polar.hrms.auth.repository.AuthLookupRepository;
import com.polar.hrms.auth.repository.MfaCredentialRepository;
import com.polar.hrms.auth.repository.MfaRecoveryCodeRepository;
import com.polar.hrms.exception.BusinessException;
import com.polar.hrms.platform.entity.PlatformUser;
import com.polar.hrms.platform.repository.PlatformRefreshTokenRepository;
import com.polar.hrms.platform.repository.PlatformUserRepository;
import com.polar.hrms.security.AuthenticatedUser;
import com.polar.hrms.security.encryption.EncryptionService;
import com.polar.hrms.security.jwt.JwtService;
import com.polar.hrms.security.jwt.JwtValidationException;
import com.polar.hrms.tenant.PlatformAdminTransactionCallback;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.OptionalLong;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * GAP-M1-01: TOTP second-factor enrolment, login verification with single-use
 * recovery codes, disable and admin reset. Secrets are encrypted at rest and
 * recovery codes are stored as SHA-256 hashes only.
 */
@Service
public class MfaService {

    private static final Logger log = LoggerFactory.getLogger(MfaService.class);
    public static final String ISSUER = "Polar HRMS";
    private static final int RECOVERY_CODE_COUNT = 8;

    private final MfaCredentialRepository credentialRepository;
    private final MfaRecoveryCodeRepository recoveryCodeRepository;
    private final EncryptionService encryptionService;
    private final TenantAwareTransactionCallback transactionCallback;
    private final PlatformAdminTransactionCallback platformAdminCallback;
    private final AuditService auditService;
    private final AuthLoginAttemptService loginAttemptService;
    private final EmailService emailService;
    private final AuthLookupRepository authLookupRepository;
    private final JwtService jwtService;
    private final PlatformRefreshTokenRepository platformRefreshTokenRepository;
    private final PlatformUserRepository platformUserRepository;
    private final ObjectProvider<PasswordEncoder> passwordEncoderProvider;
    private final boolean platformMfaRequired;

    public MfaService(
            MfaCredentialRepository credentialRepository,
            MfaRecoveryCodeRepository recoveryCodeRepository,
            EncryptionService encryptionService,
            TenantAwareTransactionCallback transactionCallback,
            PlatformAdminTransactionCallback platformAdminCallback,
            AuditService auditService,
            AuthLoginAttemptService loginAttemptService,
            EmailService emailService,
            AuthLookupRepository authLookupRepository,
            JwtService jwtService,
            PlatformRefreshTokenRepository platformRefreshTokenRepository,
            PlatformUserRepository platformUserRepository,
            ObjectProvider<PasswordEncoder> passwordEncoderProvider,
            @Value("${app.platform.mfa-required:true}") boolean platformMfaRequired) {
        this.credentialRepository = credentialRepository;
        this.recoveryCodeRepository = recoveryCodeRepository;
        this.encryptionService = encryptionService;
        this.transactionCallback = transactionCallback;
        this.platformAdminCallback = platformAdminCallback;
        this.auditService = auditService;
        this.loginAttemptService = loginAttemptService;
        this.emailService = emailService;
        this.authLookupRepository = authLookupRepository;
        this.jwtService = jwtService;
        this.platformRefreshTokenRepository = platformRefreshTokenRepository;
        this.platformUserRepository = platformUserRepository;
        this.passwordEncoderProvider = passwordEncoderProvider;
        this.platformMfaRequired = platformMfaRequired;
    }

    public boolean isMfaEnabled(UUID tenantId, String ownerType, UUID ownerId) {
        return inScope(tenantId, () -> credentialRepository
                .findByOwnerTypeAndOwnerIdAndIsDeletedFalse(ownerType, ownerId)
                .filter(MfaCredential::isConfirmed)
                .isPresent());
    }

    public MfaEnrollResponse enroll(AuthenticatedUser principal) {
        UUID tenantId = principal.tenantId();
        UUID actorId = principal.userId();
        String ownerType = ownerTypeFor(tenantId);
        return inScope(tenantId, () -> {
            MfaCredential existing = credentialRepository
                    .findForUpdate(ownerType, actorId)
                    .orElse(null);
            if (existing != null && existing.isConfirmed()) {
                throw new BusinessException(
                        HttpStatus.CONFLICT,
                        "MFA_ALREADY_ENABLED",
                        "Multi-factor authentication is already enabled");
            }
            if (existing != null) {
                revokeRecoveryCodes(existing.getMfaCredentialId(), actorId);
                existing.revoke(actorId);
                credentialRepository.saveAndFlush(existing);
            }
            String secret = TotpGenerator.generateSecret();
            MfaCredential credential = new MfaCredential(
                    tenantId, ownerType, actorId, encodeSecret(tenantId, secret), actorId);
            credentialRepository.saveAndFlush(credential);
            auditService.recordAuthEvent(tenantId, actorId, "AUTH_MFA_ENROLLED", "AUTH",
                    actorId, metadata("ENROLL_STARTED", principal.email()));
            return new MfaEnrollResponse(
                    secret,
                    TotpGenerator.otpauthUri(secret, ISSUER, principal.email()),
                    ISSUER,
                    principal.email());
        });
    }

    public MfaVerifyResponse verifyEnrollment(AuthenticatedUser principal, String code) {
        UUID tenantId = principal.tenantId();
        UUID actorId = principal.userId();
        String ownerType = ownerTypeFor(tenantId);
        MfaVerifyResponse response = inScope(tenantId, () -> {
            MfaCredential credential = credentialRepository
                    .findForUpdate(ownerType, actorId)
                    .orElse(null);
            if (credential == null) {
                throw new BusinessException(
                        HttpStatus.BAD_REQUEST,
                        "MFA_ENROLLMENT_NOT_STARTED",
                        "Start multi-factor authentication enrollment first");
            }
            if (credential.isConfirmed()) {
                throw new BusinessException(
                        HttpStatus.CONFLICT,
                        "MFA_ALREADY_ENABLED",
                        "Multi-factor authentication is already enabled");
            }
            String secret = decodeSecret(tenantId, credential.getSecretEncrypted());
            OptionalLong matchedStep = TotpGenerator.verify(secret, code, Instant.now());
            if (matchedStep.isEmpty()) {
                throw new BusinessException(
                        HttpStatus.BAD_REQUEST,
                        "INVALID_MFA_CODE",
                        "Authenticator code is invalid");
            }
            credential.confirm(actorId);
            credential.markUsed(matchedStep.getAsLong(), actorId);
            credentialRepository.saveAndFlush(credential);

            List<String> recoveryCodes = TotpGenerator.generateRecoveryCodes(RECOVERY_CODE_COUNT);
            for (String recoveryCode : recoveryCodes) {
                recoveryCodeRepository.save(new MfaRecoveryCode(
                        tenantId,
                        credential.getMfaCredentialId(),
                        TotpGenerator.hashRecoveryCode(recoveryCode),
                        actorId));
            }
            recoveryCodeRepository.flush();
            auditService.recordAuthEvent(tenantId, actorId, "AUTH_MFA_VERIFIED", "AUTH",
                    actorId, metadata("ENROLLMENT", principal.email()));
            return new MfaVerifyResponse(true, recoveryCodes, null, List.of());
        });
        sendNoticeAfterCommit(principal.email(), "ENABLED");
        return response;
    }

    public void resetByPlatformOwner(UUID targetUserId, UUID actorId) {
        resetPlatformUser(targetUserId, actorId);
    }

    public MfaStatusResponse status(AuthenticatedUser principal) {
        UUID tenantId = principal.tenantId();
        String ownerType = ownerTypeFor(tenantId);
        return inScope(tenantId, () -> {
            MfaCredential credential = credentialRepository
                    .findByOwnerTypeAndOwnerIdAndIsDeletedFalse(ownerType, principal.userId())
                    .orElse(null);
            return new MfaStatusResponse(
                    credential != null && credential.isConfirmed(),
                    credential != null && !credential.isConfirmed());
        });
    }

    public void disable(AuthenticatedUser principal, String code) {
        disable(principal, code, null);
    }

    public void disable(AuthenticatedUser principal, String code, String stepUpToken) {
        UUID tenantId = principal.tenantId();
        UUID actorId = principal.userId();
        if (tenantId == null) {
            requireStepUp(actorId, stepUpToken);
        }
        String ownerType = ownerTypeFor(tenantId);
        inScope(tenantId, () -> {
            MfaCredential credential = credentialRepository
                    .findForUpdate(ownerType, actorId)
                    .orElse(null);
            if (credential == null || !credential.isConfirmed()) {
                throw new BusinessException(
                        HttpStatus.BAD_REQUEST,
                        "MFA_NOT_ENABLED",
                        "Multi-factor authentication is not enabled");
            }
            String secret = decodeSecret(tenantId, credential.getSecretEncrypted());
            if (!consumeSecondFactor(credential, secret, code, actorId, Instant.now())) {
                throw new BusinessException(
                        HttpStatus.BAD_REQUEST,
                        "INVALID_MFA_CODE",
                        "Invalid authenticator or recovery code");
            }
            revokeRecoveryCodes(credential.getMfaCredentialId(), actorId);
            credential.revoke(actorId);
            credentialRepository.saveAndFlush(credential);
            if (tenantId == null) {
                platformRefreshTokenRepository.revokeAllForUser(actorId, Instant.now());
            }
            auditService.recordAuthEvent(tenantId, actorId, "AUTH_MFA_DISABLED", "AUTH",
                    actorId, metadata("SELF_DISABLE", principal.email()));
            return null;
        });
        sendNoticeAfterCommit(principal.email(), "DISABLED");
    }

    /**
     * PADM-005: verifies a fresh second factor and issues a short step-up JWT.
     * Task 1: when platform MFA is optional and the operator has no enrolled
     * MFA, the account password is accepted for step-up instead.
     */
    public String verifyStepUp(
            AuthenticatedUser principal,
            String code,
            String password,
            String ipAddress) {
        UUID tenantId = principal.tenantId();
        UUID actorId = principal.userId();
        String ownerType = ownerTypeFor(tenantId);
        if (!isMfaEnabled(tenantId, ownerType, actorId)) {
            if (tenantId == null && !platformMfaRequired) {
                if (password == null || password.isBlank()) {
                    recordStepUpFailure(tenantId, actorId, principal.email(), ipAddress,
                            "STEP_UP_PASSWORD_MISSING");
                    throw new BusinessException(
                            HttpStatus.BAD_REQUEST,
                            "PASSWORD_REQUIRED",
                            "Password is required for step-up");
                }
                boolean passwordValid = platformAdminCallback.execute(() -> {
                    PlatformUser user = platformUserRepository.findById(actorId).orElse(null);
                    return user != null
                            && user.isActive()
                            && !user.isDeleted()
                            && portalUserActive(user)
                            && passwordEncoderProvider.getObject()
                                    .matches(password, user.getPasswordHash());
                });
                if (passwordValid) {
                    auditService.recordAuthEvent(null, actorId, "AUTH_STEP_UP_SUCCESS", "AUTH",
                            actorId, metadata("STEP_UP_PASSWORD", principal.email()));
                    return jwtService.issueStepUpToken(actorId);
                }
                recordStepUpFailure(tenantId, actorId, principal.email(), ipAddress,
                        "STEP_UP_PASSWORD_INVALID");
                throw new BusinessException(
                        HttpStatus.BAD_REQUEST,
                        "INVALID_STEP_UP_PASSWORD",
                        "Invalid password");
            }
            recordStepUpFailure(tenantId, actorId, principal.email(), ipAddress, "STEP_UP_INVALID");
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_MFA_CODE",
                    "Invalid authenticator or recovery code");
        }
        boolean success = inScope(tenantId, () -> {
            MfaCredential credential = credentialRepository
                    .findForUpdate(ownerType, actorId)
                    .orElse(null);
            if (credential == null || !credential.isConfirmed()) {
                return false;
            }
            String secret = decodeSecret(tenantId, credential.getSecretEncrypted());
            if (!consumeSecondFactor(credential, secret, code, actorId, Instant.now())) {
                return false;
            }
            auditService.recordAuthEvent(tenantId, actorId, "AUTH_STEP_UP_SUCCESS", "AUTH",
                    actorId, metadata("STEP_UP", principal.email()));
            return true;
        });
        if (!success) {
            recordStepUpFailure(tenantId, actorId, principal.email(), ipAddress, "STEP_UP_INVALID");
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_MFA_CODE",
                    "Invalid authenticator or recovery code");
        }
        return jwtService.issueStepUpToken(actorId);
    }

    private boolean portalUserActive(PlatformUser user) {
        return user.getStatus() == 1;
    }

    private void recordStepUpFailure(
            UUID tenantId, UUID actorId, String email, String ipAddress, String reason) {
        auditService.recordAuthEvent(tenantId, actorId, "AUTH_STEP_UP_FAILED", "AUTH",
                actorId, metadata(reason, email));
        if (tenantId == null) {
            loginAttemptService.recordFailure(email, ipAddress, reason);
        }
    }

    /** PADM-004: Owner resets a named platform operator's second factor. */
    public void resetPlatformUser(UUID targetUserId, UUID actorId) {
        platformAdminCallback.execute(() -> {
            MfaCredential credential = credentialRepository
                    .findForUpdate(MfaCredential.OWNER_PLATFORM_USER, targetUserId)
                    .orElse(null);
            if (credential == null) {
                return null;
            }
            revokeRecoveryCodes(credential.getMfaCredentialId(), actorId);
            credential.revoke(actorId);
            credentialRepository.saveAndFlush(credential);
            Map<String, Object> metadata = metadata("PLATFORM_OPERATOR_RESET", null);
            metadata.put("targetUserId", targetUserId.toString());
            auditService.recordPlatformEvent(actorId, "AUTH_MFA_RESET", "AUTH", targetUserId, metadata);
            return null;
        });
    }

    private void requireStepUp(UUID actorId, String stepUpToken) {
        if (stepUpToken == null || stepUpToken.isBlank()) {
            throw new BusinessException(
                    HttpStatus.FORBIDDEN,
                    "STEP_UP_REQUIRED",
                    "Confirm your identity with a fresh authenticator code");
        }
        try {
            UUID tokenUser = jwtService.parseStepUpToken(stepUpToken);
            if (!actorId.equals(tokenUser)) {
                throw new JwtValidationException("Step-up token belongs to another user", null);
            }
        } catch (JwtValidationException ex) {
            throw new BusinessException(
                    HttpStatus.FORBIDDEN,
                    "INVALID_STEP_UP_TOKEN",
                    "Step-up confirmation is invalid or expired");
        }
    }

    public void resetByAdmin(String email, AuthenticatedUser principal) {
        if (principal == null || principal.tenantId() == null) {
            throw new BusinessException(
                    HttpStatus.FORBIDDEN,
                    "FORBIDDEN",
                    "Only tenant administrators can reset multi-factor authentication");
        }
        String normalizedEmail = email.trim().toLowerCase(Locale.ROOT);
        AuthLookupRepository.LoginUserRow target = authLookupRepository
                .findLoginUser(normalizedEmail)
                .orElse(null);
        if (target == null || !principal.tenantId().equals(target.tenantId())) {
            throw new BusinessException(
                    HttpStatus.NOT_FOUND,
                    "USER_NOT_FOUND",
                    "User not found");
        }
        UUID tenantId = principal.tenantId();
        transactionCallback.executeInTenant(tenantId, () -> {
            MfaCredential credential = credentialRepository
                    .findForUpdate(MfaCredential.OWNER_TENANT_USER, target.tenantUserId())
                    .orElse(null);
            if (credential == null) {
                throw new BusinessException(
                        HttpStatus.NOT_FOUND,
                        "MFA_NOT_ENROLLED",
                        "Multi-factor authentication is not configured for this user");
            }
            revokeRecoveryCodes(credential.getMfaCredentialId(), principal.userId());
            credential.revoke(principal.userId());
            credentialRepository.saveAndFlush(credential);
            Map<String, Object> metadata = metadata("ADMIN_RESET", normalizedEmail);
            metadata.put("targetUserId", target.tenantUserId().toString());
            auditService.recordAuthEvent(tenantId, principal.userId(),
                    "AUTH_MFA_RESET", "AUTH", target.tenantUserId(), metadata);
            return null;
        });
        sendNoticeAfterCommit(normalizedEmail, "RESET");
    }

    /**
     * Verifies the second factor for a pending login challenge. Wrong codes
     * count toward the shared login-attempt lockout and are audited.
     */
    public void verifyLoginCode(
            UUID tenantId,
            String ownerType,
            UUID ownerId,
            String email,
            String code,
            String ipAddress) {
        if (loginAttemptService.isLocked(email)) {
            recordLockout(tenantId, ownerId, email);
            throw new AccountLockedException();
        }
        VerificationOutcome outcome = inScope(tenantId, () -> {
            MfaCredential credential = credentialRepository
                    .findForUpdate(ownerType, ownerId)
                    .orElse(null);
            if (credential == null || !credential.isConfirmed()) {
                return VerificationOutcome.NOT_ENROLLED;
            }
            String secret = decodeSecret(tenantId, credential.getSecretEncrypted());
            if (!consumeSecondFactor(credential, secret, code, ownerId, Instant.now())) {
                return VerificationOutcome.INVALID;
            }
            auditService.recordAuthEvent(tenantId, ownerId, "AUTH_MFA_VERIFIED", "AUTH",
                    ownerId, metadata("LOGIN", email));
            return VerificationOutcome.SUCCESS;
        });

        if (outcome == VerificationOutcome.NOT_ENROLLED) {
            throw new BusinessException(
                    HttpStatus.UNAUTHORIZED,
                    "MFA_NOT_ENROLLED",
                    "Multi-factor authentication is not enabled for this account");
        }
        if (outcome == VerificationOutcome.INVALID) {
            loginAttemptService.recordFailure(email, ipAddress, "MFA_INVALID_CODE");
            recordLoginFailure(tenantId, ownerId, email);
            if (loginAttemptService.isLocked(email)) {
                recordLockout(tenantId, ownerId, email);
                throw new AccountLockedException();
            }
            throw new BusinessException(
                    HttpStatus.UNAUTHORIZED,
                    "MFA_INVALID_CODE",
                    "Invalid authenticator or recovery code");
        }
    }

    private boolean consumeSecondFactor(
            MfaCredential credential,
            String secret,
            String code,
            UUID actorId,
            Instant now) {
        String trimmed = code == null ? "" : code.trim();
        if (trimmed.matches("\\d{6}")) {
            OptionalLong matchedStep = TotpGenerator.verify(secret, trimmed, now);
            if (matchedStep.isEmpty()) {
                return false;
            }
            long step = matchedStep.getAsLong();
            Long lastUsed = credential.getLastUsedStep();
            if (lastUsed != null && step <= lastUsed) {
                return false;
            }
            credential.markUsed(step, actorId);
            credentialRepository.saveAndFlush(credential);
            return true;
        }
        String hash = TotpGenerator.hashRecoveryCode(trimmed);
        if (TotpGenerator.normalizeRecoveryCode(trimmed).isEmpty()) {
            return false;
        }
        MfaRecoveryCode recovery = recoveryCodeRepository
                .findUsableForUpdate(credential.getMfaCredentialId(), hash)
                .orElse(null);
        if (recovery == null) {
            return false;
        }
        recovery.markUsed(actorId);
        recoveryCodeRepository.saveAndFlush(recovery);
        return true;
    }

    private void revokeRecoveryCodes(UUID credentialId, UUID actorId) {
        List<MfaRecoveryCode> codes = recoveryCodeRepository
                .findByMfaCredentialIdAndIsDeletedFalse(credentialId);
        for (MfaRecoveryCode recoveryCode : codes) {
            recoveryCode.revoke(actorId);
        }
        recoveryCodeRepository.saveAllAndFlush(codes);
    }

    private void recordLoginFailure(UUID tenantId, UUID ownerId, String email) {
        Map<String, Object> metadata = metadata("MFA_INVALID_CODE", email);
        if (tenantId == null) {
            auditService.recordAuthEvent(null, ownerId, "AUTH_LOGIN_FAILED", "AUTH",
                    ownerId, metadata);
            return;
        }
        transactionCallback.executeInTenant(tenantId, () -> {
            auditService.recordAuthEvent(tenantId, ownerId, "AUTH_LOGIN_FAILED", "AUTH",
                    ownerId, metadata);
            return null;
        });
    }

    private void recordLockout(UUID tenantId, UUID ownerId, String email) {
        Map<String, Object> metadata = metadata("ACCOUNT_LOCKED", email);
        if (tenantId == null) {
            auditService.recordAuthEvent(null, ownerId, "AUTH_LOCKED", "AUTH",
                    ownerId, metadata);
            return;
        }
        transactionCallback.executeInTenant(tenantId, () -> {
            auditService.recordAuthEvent(tenantId, ownerId, "AUTH_LOCKED", "AUTH",
                    ownerId, metadata);
            return null;
        });
    }

    private void sendNoticeAfterCommit(String email, String event) {
        try {
            emailService.sendMfaChangedEmail(email, event);
        } catch (RuntimeException exception) {
            log.warn("Failed to send MFA notice for event {}", event);
        }
    }

    private Map<String, Object> metadata(String reason, String email) {
        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("reason", reason);
        if (email != null) {
            metadata.put("identifierHash", loginAttemptService.identifierHash(email));
        }
        return metadata;
    }

    private String encodeSecret(UUID tenantId, String secret) {
        byte[] encrypted = tenantId == null
                ? encryptionService.encryptPlatform(secret)
                : encryptionService.encrypt(tenantId, secret);
        return Base64.getEncoder().encodeToString(encrypted);
    }

    private String decodeSecret(UUID tenantId, String encoded) {
        byte[] encrypted = Base64.getDecoder().decode(encoded);
        return tenantId == null
                ? encryptionService.decryptPlatform(encrypted)
                : encryptionService.decrypt(tenantId, encrypted);
    }

    private String ownerTypeFor(UUID tenantId) {
        return tenantId == null
                ? MfaCredential.OWNER_PLATFORM_USER
                : MfaCredential.OWNER_TENANT_USER;
    }

    private <T> T inScope(UUID tenantId, Supplier<T> action) {
        if (tenantId != null) {
            return transactionCallback.executeInTenant(tenantId, action::get);
        }
        return platformAdminCallback.execute(action);
    }

    private enum VerificationOutcome {
        SUCCESS,
        INVALID,
        NOT_ENROLLED
    }
}
