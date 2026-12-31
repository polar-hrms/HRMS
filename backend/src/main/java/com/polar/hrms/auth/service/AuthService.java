package com.polar.hrms.auth.service;

import com.polar.hrms.audit.service.AuditService;
import com.polar.hrms.auth.dto.AuthSessionResponse;
import com.polar.hrms.auth.dto.ChangePasswordRequest;
import com.polar.hrms.auth.dto.LoginRequest;
import com.polar.hrms.auth.dto.LoginResponse;
import com.polar.hrms.auth.dto.MfaChallengeRequest;
import com.polar.hrms.auth.dto.MeResponse;
import com.polar.hrms.auth.dto.RefreshResponse;
import com.polar.hrms.auth.entity.EmailVerification;
import com.polar.hrms.auth.entity.MfaCredential;
import com.polar.hrms.auth.entity.PasswordReset;
import com.polar.hrms.auth.entity.RefreshToken;
import com.polar.hrms.auth.exception.AccountLockedException;
import com.polar.hrms.auth.exception.InvalidCredentialsException;
import com.polar.hrms.auth.exception.InvalidRefreshTokenException;
import com.polar.hrms.auth.exception.InvalidTokenException;
import com.polar.hrms.auth.repository.AuthLookupRepository;
import com.polar.hrms.auth.repository.EmailVerificationRepository;
import com.polar.hrms.auth.repository.PasswordResetRepository;
import com.polar.hrms.auth.repository.RefreshTokenRepository;
import com.polar.hrms.config.JwtProperties;
import com.polar.hrms.exception.BusinessException;
import com.polar.hrms.platform.entity.PlatformRefreshToken;
import com.polar.hrms.platform.entity.PlatformUser;
import com.polar.hrms.platform.repository.PlatformRefreshTokenRepository;
import com.polar.hrms.platform.repository.PlatformUserRepository;
import com.polar.hrms.security.AuthenticatedUser;
import com.polar.hrms.security.PlatformRoles;
import com.polar.hrms.security.TokenHasher;
import com.polar.hrms.security.jwt.JwtService;
import com.polar.hrms.security.jwt.JwtValidationException;
import com.polar.hrms.tenant.PlatformAdminTransactionCallback;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import com.polar.hrms.tenant.entity.Tenant;
import com.polar.hrms.tenant.entity.TenantUser;
import com.polar.hrms.tenant.repository.TenantRepository;
import com.polar.hrms.tenant.repository.TenantUserRepository;
import jakarta.persistence.EntityManager;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);
    private static final long VERIFICATION_RESEND_COOLDOWN_SECONDS = 60;

    private final JwtService jwtService;
    private final JwtProperties jwtProperties;
    private final PasswordEncoder passwordEncoder;
    private final PasswordPolicy passwordPolicy;
    private final AuthLoginAttemptService loginAttemptService;
    private final AuthLookupRepository authLookupRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final EmailVerificationRepository emailVerificationRepository;
    private final PasswordResetRepository passwordResetRepository;
    private final TenantUserRepository tenantUserRepository;
    private final TenantRepository tenantRepository;
    private final PlatformUserRepository platformUserRepository;
    private final PlatformRefreshTokenRepository platformRefreshTokenRepository;
    private final PlatformAdminTransactionCallback platformAdminCallback;
    private final TenantAwareTransactionCallback transactionCallback;
    private final EntityManager entityManager;
    private final EmailService emailService;
    private final AuditService auditService;
    private final MfaService mfaService;
    private final long verificationTtlHours;
    private final long passwordResetTtlMinutes;
    private final boolean platformMfaRequired;
    private final ConcurrentHashMap<String, Instant> verificationResendSentAt =
            new ConcurrentHashMap<>();

    public AuthService(
            JwtService jwtService,
            JwtProperties jwtProperties,
            PasswordEncoder passwordEncoder,
            PasswordPolicy passwordPolicy,
            AuthLoginAttemptService loginAttemptService,
            AuthLookupRepository authLookupRepository,
            RefreshTokenRepository refreshTokenRepository,
            EmailVerificationRepository emailVerificationRepository,
            PasswordResetRepository passwordResetRepository,
            TenantUserRepository tenantUserRepository,
            TenantRepository tenantRepository,
            PlatformUserRepository platformUserRepository,
            PlatformRefreshTokenRepository platformRefreshTokenRepository,
            PlatformAdminTransactionCallback platformAdminCallback,
            TenantAwareTransactionCallback transactionCallback,
            EntityManager entityManager,
            EmailService emailService,
            AuditService auditService,
            MfaService mfaService,
            @Value("${app.auth.verification-token-ttl-hours:24}") long verificationTtlHours,
            @Value("${app.auth.password-reset-token-ttl-minutes:60}") long passwordResetTtlMinutes,
            @Value("${app.platform.mfa-required:true}") boolean platformMfaRequired) {
        this.jwtService = jwtService;
        this.jwtProperties = jwtProperties;
        this.passwordEncoder = passwordEncoder;
        this.passwordPolicy = passwordPolicy;
        this.loginAttemptService = loginAttemptService;
        this.authLookupRepository = authLookupRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.emailVerificationRepository = emailVerificationRepository;
        this.passwordResetRepository = passwordResetRepository;
        this.tenantUserRepository = tenantUserRepository;
        this.tenantRepository = tenantRepository;
        this.platformUserRepository = platformUserRepository;
        this.platformRefreshTokenRepository = platformRefreshTokenRepository;
        this.platformAdminCallback = platformAdminCallback;
        this.transactionCallback = transactionCallback;
        this.entityManager = entityManager;
        this.emailService = emailService;
        this.auditService = auditService;
        this.mfaService = mfaService;
        this.verificationTtlHours = verificationTtlHours;
        this.passwordResetTtlMinutes = passwordResetTtlMinutes;
        this.platformMfaRequired = platformMfaRequired;
    }

    public LoginResult login(LoginRequest request, HttpServletRequest httpRequest) {
        String email = request.email().trim().toLowerCase(Locale.ROOT);
        String ipAddress = clientIp(httpRequest);
        String userAgent = truncate(httpRequest.getHeader("User-Agent"), 500);

        if (loginAttemptService.isLocked(email)) {
            recordLockout(email);
            throw new AccountLockedException();
        }

        Optional<PlatformUser> platformUser = platformUserRepository.findByEmailIgnoreCase(email);
        if (platformUser.isPresent()) {
            return loginPlatformAdmin(
                    platformUser.get(), request.password(), email, ipAddress, userAgent);
        }

        AuthLookupRepository.LoginUserRow user = authLookupRepository.findLoginUser(email)
                .orElse(null);
        if (user == null) {
            loginAttemptService.recordFailure(email, ipAddress, "USER_NOT_FOUND");
            auditService.recordAuthEvent(null, null, "AUTH_LOGIN_FAILED", "AUTH", null,
                    authMetadata("USER_NOT_FOUND", email));
            throw new InvalidCredentialsException();
        }

        if (!user.userActive()
                || user.userDeleted()
                || user.userStatus() != Tenant.STATUS_ACTIVE
                || !user.tenantActive()
                || user.tenantDeleted()
                || user.tenantStatus() != Tenant.STATUS_ACTIVE) {
            loginAttemptService.recordFailure(email, ipAddress, "ACCOUNT_INACTIVE");
            recordTenantAuthFailure(user.tenantId(), user.tenantUserId(),
                    "AUTH_LOGIN_FAILED", "ACCOUNT_INACTIVE", email);
            throw new InvalidCredentialsException();
        }

        if (!passwordEncoder.matches(request.password(), user.passwordHash())) {
            loginAttemptService.recordFailure(email, ipAddress, "BAD_PASSWORD");
            recordTenantAuthFailure(user.tenantId(), user.tenantUserId(),
                    "AUTH_LOGIN_FAILED", "BAD_PASSWORD", email);
            throw new InvalidCredentialsException();
        }

        // README §4.3 item 8: an unverified address cannot receive a session.
        // The check runs after the password check so it cannot be used to
        // discover registered addresses.
        if (!user.emailVerified()) {
            loginAttemptService.recordFailure(email, ipAddress, "EMAIL_NOT_VERIFIED");
            recordTenantAuthFailure(user.tenantId(), user.tenantUserId(),
                    "AUTH_LOGIN_FAILED", "EMAIL_NOT_VERIFIED", email);
            throw new BusinessException(
                    HttpStatus.FORBIDDEN,
                    "EMAIL_NOT_VERIFIED",
                    "Verify your email address before signing in");
        }

        if (mfaService.isMfaEnabled(
                user.tenantId(), MfaCredential.OWNER_TENANT_USER, user.tenantUserId())) {
            String challengeToken = jwtService.issueMfaChallengeToken(
                    user.tenantUserId(),
                    user.tenantId(),
                    user.email(),
                    MfaCredential.OWNER_TENANT_USER);
            LoginResponse challengeResponse = new LoginResponse(
                    null,
                    "Bearer",
                    0,
                    user.email(),
                    true,
                    user.tenantId(),
                    List.of(),
                    true,
                    challengeToken,
                    false);
            return new LoginResult(challengeResponse, null);
        }

        TenantSession session = transactionCallback.executeInTenant(user.tenantId(), () -> {
            Tenant tenant = tenantRepository.findById(user.tenantId())
                    .orElseThrow(InvalidCredentialsException::new);
            List<String> roles = loadRoles(user.tenantId(), user.tenantUserId());
            List<String> permissions = loadPermissions(user.tenantId(), user.tenantUserId());
            String rawRefreshToken = jwtService.issueRefreshTokenRaw();
            Instant now = Instant.now();
            RefreshToken refreshToken = new RefreshToken(
                    user.tenantId(),
                    user.tenantUserId(),
                    TokenHasher.sha256Hex(rawRefreshToken),
                    now,
                    now.plus(jwtProperties.getRefreshTtlDays(), ChronoUnit.DAYS),
                    userAgent,
                    ipAddress);
            refreshTokenRepository.saveAndFlush(refreshToken);
            auditService.recordAuthEvent(user.tenantId(), user.tenantUserId(),
                    "AUTH_LOGIN_SUCCESS", "AUTH", user.tenantUserId(),
                    authMetadata("LOGIN", email));
            return new TenantSession(roles, permissions, rawRefreshToken, tenant.getSessionEpoch());
        });

        String accessToken = jwtService.issueAccessToken(
                user.tenantUserId(),
                user.tenantId(),
                user.email(),
                session.roles(),
                session.permissions(),
                session.sessionEpoch());

        loginAttemptService.recordSuccess(email, ipAddress);

        LoginResponse response = new LoginResponse(
                accessToken,
                "Bearer",
                jwtService.getAccessTtlSeconds(),
                user.email(),
                user.emailVerified(),
                user.tenantId(),
                session.roles(),
                false,
                null,
                false);
        return new LoginResult(response, session.rawRefreshToken());
    }

    /**
     * GAP-M1-01: completes a password login that paused for a second factor.
     * No tokens are issued until the TOTP or recovery code is valid.
     */
    public LoginResult completeMfaLogin(
            MfaChallengeRequest request,
            HttpServletRequest httpRequest) {
        JwtService.MfaChallengeClaims claims;
        try {
            claims = jwtService.parseMfaChallenge(request.challengeToken());
        } catch (JwtValidationException ex) {
            throw new BusinessException(
                    HttpStatus.UNAUTHORIZED,
                    "INVALID_MFA_CHALLENGE",
                    "MFA challenge is invalid or expired");
        }
        String email = claims.email().trim().toLowerCase(Locale.ROOT);
        String ipAddress = clientIp(httpRequest);
        String userAgent = truncate(httpRequest.getHeader("User-Agent"), 500);

        mfaService.verifyLoginCode(
                claims.tenantId(),
                claims.ownerType(),
                claims.userId(),
                email,
                request.code(),
                ipAddress);

        if (MfaCredential.OWNER_PLATFORM_USER.equals(claims.ownerType())) {
            PlatformUser user = platformUserRepository.findById(claims.userId())
                    .orElseThrow(InvalidCredentialsException::new);
            if (!user.isActive()
                    || user.isDeleted()
                    || user.getStatus() != Tenant.STATUS_ACTIVE) {
                throw new InvalidCredentialsException();
            }
            List<String> roles = PlatformRoles.grantedRoles(user.getRole());
            List<String> permissions = List.of();
            String accessToken = jwtService.issueAccessToken(
                    user.getPlatformUserId(), null, user.getEmail(), roles, permissions, 0L);
            PlatformSession platformSession = createPlatformSession(user, ipAddress, userAgent);
            loginAttemptService.recordSuccess(email, ipAddress);
            auditService.recordAuthEvent(null, user.getPlatformUserId(),
                    "AUTH_LOGIN_SUCCESS", "AUTH", user.getPlatformUserId(),
                    authMetadata("PLATFORM_LOGIN_MFA", email));
            LoginResponse response = new LoginResponse(
                    accessToken,
                    "Bearer",
                    jwtService.getAccessTtlSeconds(),
                    user.getEmail(),
                    true,
                    null,
                    roles,
                    false,
                    null,
                    false);
            return new LoginResult(response, platformSession.rawRefreshToken());
        }

        UUID tenantId = claims.tenantId();
        TenantSession session = transactionCallback.executeInTenant(tenantId, () -> {
            Tenant tenant = tenantRepository.findById(tenantId)
                    .orElseThrow(InvalidCredentialsException::new);
            if (tenant.isDeleted()
                    || !tenant.isActive()
                    || tenant.getStatus() != Tenant.STATUS_ACTIVE) {
                throw new InvalidCredentialsException();
            }
            TenantUser tenantUser = tenantUserRepository.findById(claims.userId())
                    .orElseThrow(InvalidCredentialsException::new);
            if (!tenantUser.isActive() || tenantUser.isDeleted()) {
                throw new InvalidCredentialsException();
            }
            List<String> roles = loadRoles(tenantId, tenantUser.getTenantUserId());
            List<String> permissions = loadPermissions(tenantId, tenantUser.getTenantUserId());
            String rawRefreshToken = jwtService.issueRefreshTokenRaw();
            Instant now = Instant.now();
            RefreshToken refreshToken = new RefreshToken(
                    tenantId,
                    tenantUser.getTenantUserId(),
                    TokenHasher.sha256Hex(rawRefreshToken),
                    now,
                    now.plus(jwtProperties.getRefreshTtlDays(), ChronoUnit.DAYS),
                    userAgent,
                    ipAddress);
            refreshTokenRepository.saveAndFlush(refreshToken);
            auditService.recordAuthEvent(tenantId, tenantUser.getTenantUserId(),
                    "AUTH_LOGIN_SUCCESS", "AUTH", tenantUser.getTenantUserId(),
                    authMetadata("LOGIN_MFA", email));
            return new TenantSession(roles, permissions, rawRefreshToken, tenant.getSessionEpoch());
        });

        String accessToken = jwtService.issueAccessToken(
                claims.userId(),
                tenantId,
                email,
                session.roles(),
                session.permissions(),
                session.sessionEpoch());
        loginAttemptService.recordSuccess(email, ipAddress);
        LoginResponse response = new LoginResponse(
                accessToken,
                "Bearer",
                jwtService.getAccessTtlSeconds(),
                email,
                true,
                tenantId,
                session.roles(),
                false,
                null,
                false);
        return new LoginResult(response, session.rawRefreshToken());
    }

    public RefreshResult refresh(String rawRefreshToken) {
        if (rawRefreshToken == null || rawRefreshToken.isBlank()) {
            throw new InvalidRefreshTokenException();
        }
        String tokenHash = TokenHasher.sha256Hex(rawRefreshToken);
        Optional<PlatformRefreshToken> platformToken =
                platformRefreshTokenRepository.findByTokenHash(tokenHash);
        if (platformToken.isPresent()) {
            return refreshPlatform(platformToken.get());
        }
        AuthLookupRepository.RefreshTokenLookupRow lookup = authLookupRepository
                .findRefreshToken(tokenHash)
                .orElseThrow(InvalidRefreshTokenException::new);

        if (lookup.replacedBy() != null
                && lookup.replacedBy().equals(lookup.refreshTokenId())) {
            // Explicitly revoked on its own (session list): fail with 401 but
            // do not revoke the user's other active sessions.
            throw new InvalidRefreshTokenException();
        }
        if (lookup.revokedAt() != null || lookup.replacedBy() != null) {
            // A rotated-away, logged-out or password-reset token is reuse/theft
            // evidence: revoke every session for the account.
            revokeAllInTenant(lookup.tenantId(), lookup.tenantUserId());
            throw new InvalidRefreshTokenException();
        }
        if (!lookup.expiresAt().isAfter(Instant.now())) {
            throw new InvalidRefreshTokenException();
        }

        RotationOutcome outcome = transactionCallback.executeInTenant(lookup.tenantId(), () -> {
            RefreshToken current = refreshTokenRepository
                    .findByIdForUpdate(lookup.refreshTokenId())
                    .orElse(null);
            if (current == null) {
                return RotationOutcome.invalid();
            }
            if (current.getRevokedAt() != null || current.getReplacedBy() != null) {
                refreshTokenRepository.revokeAllForUser(
                        current.getTenantId(), current.getTenantUserId(), Instant.now());
                return RotationOutcome.theftDetected();
            }
            if (!current.getExpiresAt().isAfter(Instant.now())) {
                return RotationOutcome.invalid();
            }

            TenantUser tenantUser = tenantUserRepository
                    .findById(current.getTenantUserId())
                    .orElse(null);
            Tenant tenant = tenantRepository
                    .findById(current.getTenantId())
                    .orElse(null);
            if (tenantUser == null
                    || !tenantUser.isActive()
                    || tenantUser.isDeleted()
                    || tenant == null
                    || tenant.isDeleted()
                    || !tenant.isActive()
                    || tenant.getStatus() != Tenant.STATUS_ACTIVE) {
                refreshTokenRepository.revokeAllForUser(
                        current.getTenantId(), current.getTenantUserId(), Instant.now());
                return RotationOutcome.invalid();
            }

            List<String> roles = loadRoles(current.getTenantId(), current.getTenantUserId());
            List<String> permissions = loadPermissions(current.getTenantId(), current.getTenantUserId());
            String newRawToken = jwtService.issueRefreshTokenRaw();
            Instant now = Instant.now();
            RefreshToken replacement = new RefreshToken(
                    current.getTenantId(),
                    current.getTenantUserId(),
                    TokenHasher.sha256Hex(newRawToken),
                    now,
                    now.plus(jwtProperties.getRefreshTtlDays(), ChronoUnit.DAYS),
                    current.getUserAgent(),
                    current.getIpAddress());
            refreshTokenRepository.saveAndFlush(replacement);

            current.revoke(replacement.getRefreshTokenId());
            refreshTokenRepository.saveAndFlush(current);

            String accessToken = jwtService.issueAccessToken(
                    tenantUser.getTenantUserId(),
                    tenantUser.getTenantId(),
                    tenantUser.getEmail(),
                    roles,
                    permissions,
                    tenant.getSessionEpoch());
            RefreshResponse response = new RefreshResponse(
                    accessToken, jwtService.getAccessTtlSeconds());
            return RotationOutcome.success(new RefreshResult(
                    response, newRawToken, tenantUser.getTenantId(), tenantUser.getTenantUserId()));
        });

        if (outcome.theft() || outcome.result() == null) {
            throw new InvalidRefreshTokenException();
        }
        return outcome.result();
    }

    private RefreshResult refreshPlatform(PlatformRefreshToken lookup) {
        if (lookup.getReplacedBy() != null
                && lookup.getReplacedBy().equals(lookup.getPlatformRefreshTokenId())) {
            throw new InvalidRefreshTokenException();
        }
        if (lookup.getRevokedAt() != null || lookup.getReplacedBy() != null) {
            platformAdminCallback.execute(() -> {
                platformRefreshTokenRepository.revokeAllForUser(
                        lookup.getPlatformUserId(), Instant.now());
                auditService.recordAuthEvent(null, lookup.getPlatformUserId(),
                        "AUTH_REFRESH_REUSED", "AUTH", lookup.getPlatformUserId(),
                        authMetadata("PLATFORM_REFRESH_REUSED", null));
                return null;
            });
            throw new InvalidRefreshTokenException();
        }
        if (!lookup.getExpiresAt().isAfter(Instant.now())) {
            throw new InvalidRefreshTokenException();
        }
        RefreshResult result = platformAdminCallback.execute(() -> {
            PlatformRefreshToken current = platformRefreshTokenRepository
                    .findByIdForUpdate(lookup.getPlatformRefreshTokenId())
                    .orElse(null);
            if (current == null) {
                return null;
            }
            if (current.getRevokedAt() != null || current.getReplacedBy() != null) {
                platformRefreshTokenRepository.revokeAllForUser(
                        current.getPlatformUserId(), Instant.now());
                auditService.recordAuthEvent(null, current.getPlatformUserId(),
                        "AUTH_REFRESH_REUSED", "AUTH", current.getPlatformUserId(),
                        authMetadata("PLATFORM_REFRESH_REUSED", null));
                return null;
            }
            if (!current.getExpiresAt().isAfter(Instant.now())) {
                return null;
            }
            PlatformUser user = platformUserRepository
                    .findById(current.getPlatformUserId())
                    .orElse(null);
            if (user == null
                    || !user.isActive()
                    || user.isDeleted()
                    || user.getStatus() != Tenant.STATUS_ACTIVE
                    || (platformMfaRequired && !mfaService.isMfaEnabled(
                            null, MfaCredential.OWNER_PLATFORM_USER,
                            user.getPlatformUserId()))) {
                platformRefreshTokenRepository.revokeAllForUser(
                        current.getPlatformUserId(), Instant.now());
                return null;
            }
            String newRawToken = jwtService.issueRefreshTokenRaw();
            Instant now = Instant.now();
            PlatformRefreshToken replacement = new PlatformRefreshToken(
                    current.getPlatformUserId(),
                    TokenHasher.sha256Hex(newRawToken),
                    now,
                    now.plus(jwtProperties.getRefreshTtlDays(), ChronoUnit.DAYS),
                    current.getUserAgent(),
                    current.getIpAddress());
            platformRefreshTokenRepository.saveAndFlush(replacement);
            current.revoke(replacement.getPlatformRefreshTokenId());
            platformRefreshTokenRepository.saveAndFlush(current);
            List<String> roles = PlatformRoles.grantedRoles(user.getRole());
            String accessToken = jwtService.issueAccessToken(
                    user.getPlatformUserId(),
                    null,
                    user.getEmail(),
                    roles,
                    List.of(),
                    0L);
            return new RefreshResult(
                    new RefreshResponse(accessToken, jwtService.getAccessTtlSeconds()),
                    newRawToken,
                    null,
                    user.getPlatformUserId());
        });
        if (result == null) {
            throw new InvalidRefreshTokenException();
        }
        return result;
    }

    public void logout(String rawRefreshToken) {
        if (rawRefreshToken == null || rawRefreshToken.isBlank()) {
            return;
        }
        String tokenHash = TokenHasher.sha256Hex(rawRefreshToken);
        Optional<PlatformRefreshToken> platformToken =
                platformRefreshTokenRepository.findByTokenHash(tokenHash);
        if (platformToken.isPresent()) {
            platformAdminCallback.execute(() -> {
                PlatformRefreshToken token = platformRefreshTokenRepository
                        .findByIdForUpdate(platformToken.get().getPlatformRefreshTokenId())
                        .orElse(null);
                if (token != null && token.getRevokedAt() == null) {
                    token.revoke();
                    platformRefreshTokenRepository.saveAndFlush(token);
                }
                auditService.recordAuthEvent(null, platformToken.get().getPlatformUserId(),
                        "AUTH_LOGOUT", "AUTH", platformToken.get().getPlatformUserId(),
                        authMetadata("LOGOUT", null));
                return null;
            });
            return;
        }
        AuthLookupRepository.RefreshTokenLookupRow lookup = authLookupRepository
                .findRefreshToken(tokenHash)
                .orElse(null);
        if (lookup == null) {
            return;
        }
        transactionCallback.executeInTenant(lookup.tenantId(), () -> {
            RefreshToken token = refreshTokenRepository
                    .findByIdForUpdate(lookup.refreshTokenId())
                    .orElse(null);
            if (token != null && token.getRevokedAt() == null) {
                token.revoke();
                refreshTokenRepository.saveAndFlush(token);
            }
            auditService.recordAuthEvent(lookup.tenantId(), lookup.tenantUserId(),
                    "AUTH_LOGOUT", "AUTH", lookup.tenantUserId(),
                    authMetadata("LOGOUT", null));
            return null;
        });
    }

    /**
     * GAP-M1-03: changes the signed-in tenant user's own password. The current
     * password must match, the shared password policy applies, every previous
     * refresh token is revoked, a fresh refresh family is issued for this
     * session, the change is audited and an email notice is sent.
     */
    public ChangePasswordResult changeOwnPassword(
            ChangePasswordRequest request,
            AuthenticatedUser principal,
            HttpServletRequest httpRequest) {
        if (principal == null) {
            throw new BusinessException(
                    HttpStatus.FORBIDDEN,
                    "FORBIDDEN",
                    "Authentication is required");
        }
        if (principal.tenantId() == null) {
            return changePlatformPassword(request, principal, httpRequest);
        }
        String ipAddress = clientIp(httpRequest);
        String userAgent = truncate(httpRequest.getHeader("User-Agent"), 500);
        ChangePasswordResult result = transactionCallback.executeInTenant(
                principal.tenantId(), () -> {
                    TenantUser user = tenantUserRepository.findById(principal.userId())
                            .orElseThrow(() -> new BusinessException(
                                    HttpStatus.UNAUTHORIZED,
                                    "USER_NOT_FOUND",
                                    "Authenticated user no longer exists"));
                    if (!user.isActive() || user.isDeleted()) {
                        throw new BusinessException(
                                HttpStatus.UNAUTHORIZED,
                                "USER_NOT_FOUND",
                                "Authenticated user no longer exists");
                    }
                    if (!passwordEncoder.matches(
                            request.currentPassword(), user.getPasswordHash())) {
                        throw new BusinessException(
                                HttpStatus.BAD_REQUEST,
                                "INVALID_CURRENT_PASSWORD",
                                "Current password is incorrect");
                    }
                    passwordPolicy.validate(request.newPassword());
                    user.changePassword(passwordEncoder.encode(request.newPassword()));
                    tenantUserRepository.saveAndFlush(user);
                    Instant now = Instant.now();
                    refreshTokenRepository.revokeAllForUser(
                            user.getTenantId(), user.getTenantUserId(), now);
                    String rawRefreshToken = jwtService.issueRefreshTokenRaw();
                    RefreshToken refreshToken = new RefreshToken(
                            user.getTenantId(),
                            user.getTenantUserId(),
                            TokenHasher.sha256Hex(rawRefreshToken),
                            now,
                            now.plus(jwtProperties.getRefreshTtlDays(), ChronoUnit.DAYS),
                            userAgent,
                            ipAddress);
                    refreshTokenRepository.saveAndFlush(refreshToken);
                    auditService.recordAuthEvent(
                            user.getTenantId(), user.getTenantUserId(),
                            "AUTH_PASSWORD_CHANGED", "AUTH", user.getTenantUserId(),
                            authMetadata("CHANGE_PASSWORD", null));
                    return new ChangePasswordResult(user.getEmail(), rawRefreshToken);
                });
        try {
            emailService.sendPasswordChangedEmail(result.email());
        } catch (RuntimeException ex) {
            log.warn("Failed to send password changed email for user {}",
                    principal.userId());
        }
        return result;
    }

    /** PADM-003: platform operator self-service password change. */
    private ChangePasswordResult changePlatformPassword(
            ChangePasswordRequest request,
            AuthenticatedUser principal,
            HttpServletRequest httpRequest) {
        if (!PlatformRoles.grantedRoles(PlatformRoles.OWNER).stream().anyMatch(principal.roles()::contains)
                && PlatformRoles.capabilityRole(principal.roles()) == null) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "FORBIDDEN",
                    "Password change is not available for a pending MFA login");
        }
        String ipAddress = clientIp(httpRequest);
        String userAgent = truncate(httpRequest.getHeader("User-Agent"), 500);
        UUID userId = principal.userId();
        ChangePasswordResult result = platformAdminCallback.execute(() -> {
            PlatformUser user = platformUserRepository.findById(userId)
                    .orElseThrow(() -> new BusinessException(
                            HttpStatus.UNAUTHORIZED, "USER_NOT_FOUND",
                            "Authenticated user no longer exists"));
            if (!user.isActive() || user.isDeleted()) {
                throw new BusinessException(
                        HttpStatus.UNAUTHORIZED, "USER_NOT_FOUND",
                        "Authenticated user no longer exists");
            }
            if (!passwordEncoder.matches(
                    request.currentPassword(), user.getPasswordHash())) {
                throw new BusinessException(
                        HttpStatus.BAD_REQUEST, "INVALID_CURRENT_PASSWORD",
                        "Current password is incorrect");
            }
            passwordPolicy.validate(request.newPassword());
            user.changePasswordHash(passwordEncoder.encode(request.newPassword()), userId);
            platformUserRepository.saveAndFlush(user);
            Instant now = Instant.now();
            platformRefreshTokenRepository.revokeAllForUser(userId, now);
            String rawRefreshToken = jwtService.issueRefreshTokenRaw();
            PlatformRefreshToken refreshToken = new PlatformRefreshToken(
                    userId,
                    TokenHasher.sha256Hex(rawRefreshToken),
                    now,
                    now.plus(jwtProperties.getRefreshTtlDays(), ChronoUnit.DAYS),
                    userAgent,
                    ipAddress);
            platformRefreshTokenRepository.saveAndFlush(refreshToken);
            auditService.recordAuthEvent(null, userId,
                    "AUTH_PASSWORD_CHANGED", "AUTH", userId,
                    authMetadata("PLATFORM_CHANGE_PASSWORD", null));
            return new ChangePasswordResult(user.getEmail(), rawRefreshToken);
        });
        try {
            emailService.sendPasswordChangedEmail(result.email());
        } catch (RuntimeException ex) {
            log.warn("Failed to send platform password changed email for user {}", userId);
        }
        return result;
    }

    /** GAP-M1-04: list the signed-in user's active sessions. */
    public List<AuthSessionResponse> listSessions(
            AuthenticatedUser principal, String rawRefreshCookie) {
        if (principal == null) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "FORBIDDEN",
                    "Authentication is required");
        }
        if (principal.tenantId() == null) {
            String currentHash = rawRefreshCookie == null || rawRefreshCookie.isBlank()
                    ? null : TokenHasher.sha256Hex(rawRefreshCookie);
            return platformRefreshTokenRepository
                    .findByPlatformUserIdAndRevokedAtIsNullAndReplacedByIsNullAndExpiresAtAfterOrderByIssuedAtDesc(
                            principal.userId(), Instant.now())
                    .stream()
                    .map(token -> new AuthSessionResponse(
                            token.getPlatformRefreshTokenId(),
                            token.getUserAgent(),
                            token.getIpAddress(),
                            token.getIssuedAt(),
                            token.getExpiresAt(),
                            currentHash != null && currentHash.equals(token.getTokenHash())))
                    .toList();
        }
        UUID tenantId = principal.tenantId();
        UUID userId = principal.userId();
        String currentHash = rawRefreshCookie == null || rawRefreshCookie.isBlank()
                ? null : TokenHasher.sha256Hex(rawRefreshCookie);
        return transactionCallback.executeInTenant(tenantId, () ->
                refreshTokenRepository
                        .findByTenantIdAndTenantUserIdAndRevokedAtIsNullAndReplacedByIsNullAndExpiresAtAfterOrderByIssuedAtDesc(
                                tenantId, userId, Instant.now())
                        .stream()
                        .map(token -> new AuthSessionResponse(
                                token.getRefreshTokenId(),
                                token.getUserAgent(),
                                token.getIpAddress(),
                                token.getIssuedAt(),
                                token.getExpiresAt(),
                                currentHash != null && currentHash.equals(token.getTokenHash())))
                        .toList());
    }

    /** GAP-M1-04: revoke one active session owned by the signed-in user. */
    public void revokeSession(UUID sessionId, AuthenticatedUser principal) {
        if (principal == null) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "FORBIDDEN",
                    "Authentication is required");
        }
        if (principal.tenantId() == null) {
            UUID userId = principal.userId();
            platformAdminCallback.execute(() -> {
                PlatformRefreshToken token = platformRefreshTokenRepository
                        .findByPlatformRefreshTokenIdAndPlatformUserId(sessionId, userId)
                        .orElseThrow(() -> new BusinessException(
                                HttpStatus.NOT_FOUND, "SESSION_NOT_FOUND", "Session was not found"));
                if (token.getRevokedAt() != null || token.getReplacedBy() != null
                        || !token.getExpiresAt().isAfter(Instant.now())) {
                    throw new BusinessException(
                            HttpStatus.NOT_FOUND, "SESSION_NOT_FOUND", "Session was not found");
                }
                token.revoke(sessionId);
                platformRefreshTokenRepository.saveAndFlush(token);
                auditService.recordAuthEvent(null, userId,
                        "AUTH_SESSION_REVOKED", "AUTH_SESSION", sessionId,
                        authMetadata("REVOKE_SESSION", null));
                return null;
            });
            return;
        }
        UUID tenantId = principal.tenantId();
        UUID userId = principal.userId();
        transactionCallback.executeInTenant(tenantId, () -> {
            RefreshToken token = refreshTokenRepository
                    .findByRefreshTokenIdAndTenantIdAndTenantUserId(sessionId, tenantId, userId)
                    .orElseThrow(() -> new BusinessException(
                            HttpStatus.NOT_FOUND, "SESSION_NOT_FOUND", "Session was not found"));
            if (token.getRevokedAt() != null || token.getReplacedBy() != null
                    || !token.getExpiresAt().isAfter(Instant.now())) {
                throw new BusinessException(
                        HttpStatus.NOT_FOUND, "SESSION_NOT_FOUND", "Session was not found");
            }
            token.revoke(sessionId);
            refreshTokenRepository.saveAndFlush(token);
            auditService.record("AUTH_SESSION_REVOKED", "AUTH_SESSION", sessionId,
                    authMetadata("REVOKE_SESSION", null));
            return null;
        });
    }

    /** GAP-M1-04: revoke every other session and issue a fresh token for this one. */
    public String revokeAllSessions(
            AuthenticatedUser principal, HttpServletRequest httpRequest) {
        if (principal == null) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "FORBIDDEN",
                    "Authentication is required");
        }
        UUID tenantId = principal.tenantId();
        UUID userId = principal.userId();
        String ipAddress = clientIp(httpRequest);
        String userAgent = truncate(httpRequest.getHeader("User-Agent"), 500);
        if (tenantId == null) {
            return platformAdminCallback.execute(() -> {
                Instant now = Instant.now();
                platformRefreshTokenRepository.revokeAllForUser(userId, now);
                String rawRefreshToken = jwtService.issueRefreshTokenRaw();
                platformRefreshTokenRepository.saveAndFlush(new PlatformRefreshToken(
                        userId, TokenHasher.sha256Hex(rawRefreshToken), now,
                        now.plus(jwtProperties.getRefreshTtlDays(), ChronoUnit.DAYS),
                        userAgent, ipAddress));
                auditService.recordAuthEvent(null, userId,
                        "AUTH_SESSION_REVOKED", "AUTH_SESSION", userId,
                        authMetadata("REVOKE_ALL_SESSIONS", null));
                return rawRefreshToken;
            });
        }
        return transactionCallback.executeInTenant(tenantId, () -> {
            Instant now = Instant.now();
            refreshTokenRepository.revokeAllForUser(tenantId, userId, now);
            String rawRefreshToken = jwtService.issueRefreshTokenRaw();
            RefreshToken refreshed = new RefreshToken(
                    tenantId, userId, TokenHasher.sha256Hex(rawRefreshToken), now,
                    now.plus(jwtProperties.getRefreshTtlDays(), ChronoUnit.DAYS),
                    userAgent, ipAddress);
            refreshTokenRepository.saveAndFlush(refreshed);
            auditService.record("AUTH_SESSION_REVOKED", "AUTH_SESSION", userId,
                    authMetadata("REVOKE_ALL_SESSIONS", null));
            return rawRefreshToken;
        });
    }

    public MeResponse me(AuthenticatedUser principal) {
        if (principal.tenantId() == null) {
            PlatformUser platformUser = platformUserRepository
                    .findById(principal.userId())
                    .orElseThrow(() -> new BusinessException(
                            HttpStatus.UNAUTHORIZED,
                            "USER_NOT_FOUND",
                            "Authenticated user no longer exists"));
            return new MeResponse(
                    platformUser.getPlatformUserId(),
                    null,
                    null,
                    null,
                    platformUser.getEmail(),
                    platformUser.getDisplayName(),
                    principal.roles(),
                    principal.permissions(),
                    true,
                    mfaService.isMfaEnabled(
                            null, MfaCredential.OWNER_PLATFORM_USER, platformUser.getPlatformUserId()));
        }

        return transactionCallback.executeInTenant(principal.tenantId(), () -> {
            TenantUser user = tenantUserRepository.findById(principal.userId())
                    .orElseThrow(() -> new BusinessException(
                            HttpStatus.UNAUTHORIZED,
                            "USER_NOT_FOUND",
                            "Authenticated user no longer exists"));
            Tenant tenant = tenantRepository.findById(principal.tenantId())
                    .orElseThrow(() -> new BusinessException(
                            HttpStatus.UNAUTHORIZED,
                            "TENANT_NOT_FOUND",
                            "Authenticated tenant no longer exists"));
            return new MeResponse(
                    user.getTenantUserId(),
                    user.getTenantId(),
                    tenant.getSlug(),
                    tenant.getDisplayName(),
                    user.getEmail(),
                    user.getDisplayName(),
                    principal.roles(),
                    principal.permissions(),
                    user.isEmailVerified(),
                    mfaService.isMfaEnabled(
                            principal.tenantId(), MfaCredential.OWNER_TENANT_USER, user.getTenantUserId()));
        });
    }

    public void verifyEmail(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            throw new InvalidTokenException();
        }
        AuthLookupRepository.EmailVerificationLookupRow lookup = authLookupRepository
                .findEmailVerification(TokenHasher.sha256Hex(rawToken))
                .orElseThrow(InvalidTokenException::new);

        if (lookup.verifiedAt() != null || !lookup.expiresAt().isAfter(Instant.now())) {
            throw new InvalidTokenException();
        }

        Boolean verified = transactionCallback.executeInTenant(lookup.tenantId(), () -> {
            EmailVerification verification = emailVerificationRepository
                    .findByIdForUpdate(lookup.verificationId())
                    .orElse(null);
            if (verification == null
                    || verification.getVerifiedAt() != null
                    || !verification.getExpiresAt().isAfter(Instant.now())) {
                return false;
            }
            TenantUser user = tenantUserRepository
                    .findById(verification.getTenantUserId())
                    .orElse(null);
            Tenant tenant = tenantRepository
                    .findById(verification.getTenantId())
                    .orElse(null);
            if (user == null
                    || user.isDeleted()
                    || !user.isActive()
                    || tenant == null
                    || tenant.isDeleted()
                    || !tenant.isActive()) {
                return false;
            }
            verification.markVerified();
            emailVerificationRepository.saveAndFlush(verification);
            user.markEmailVerified();
            tenantUserRepository.saveAndFlush(user);
            auditService.recordAuthEvent(verification.getTenantId(), user.getTenantUserId(),
                    "AUTH_EMAIL_VERIFIED", "AUTH", user.getTenantUserId(),
                    authMetadata("VERIFY_EMAIL", null));
            return true;
        });

        if (!Boolean.TRUE.equals(verified)) {
            throw new InvalidTokenException();
        }
    }

    /**
     * First-login employee onboarding. The verification token proves control of
     * the official email; the same request sets the password and marks the
     * email verified. Refresh tokens are revoked so a prior session cannot
     * survive a credential change.
     */
    public void completeOnboarding(String rawToken, String newPassword) {
        if (rawToken == null || rawToken.isBlank()) {
            throw new InvalidTokenException();
        }
        passwordPolicy.validate(newPassword);

        AuthLookupRepository.EmailVerificationLookupRow lookup = authLookupRepository
                .findEmailVerification(TokenHasher.sha256Hex(rawToken))
                .orElseThrow(InvalidTokenException::new);
        if (lookup.verifiedAt() != null || !lookup.expiresAt().isAfter(Instant.now())) {
            throw new InvalidTokenException();
        }

        Boolean completed = transactionCallback.executeInTenant(lookup.tenantId(), () -> {
            EmailVerification verification = emailVerificationRepository
                    .findByIdForUpdate(lookup.verificationId())
                    .orElse(null);
            if (verification == null
                    || verification.getVerifiedAt() != null
                    || !verification.getExpiresAt().isAfter(Instant.now())) {
                return false;
            }
            TenantUser user = tenantUserRepository
                    .findById(verification.getTenantUserId())
                    .orElse(null);
            Tenant tenant = tenantRepository
                    .findById(verification.getTenantId())
                    .orElse(null);
            if (user == null
                    || user.isDeleted()
                    || !user.isActive()
                    || tenant == null
                    || tenant.isDeleted()
                    || !tenant.isActive()) {
                return false;
            }
            verification.markVerified();
            emailVerificationRepository.saveAndFlush(verification);
            user.markEmailVerified();
            user.changePassword(passwordEncoder.encode(newPassword));
            tenantUserRepository.saveAndFlush(user);
            refreshTokenRepository.revokeAllForUser(
                    user.getTenantId(), user.getTenantUserId(), Instant.now());
            auditService.recordAuthEvent(verification.getTenantId(), user.getTenantUserId(),
                    "AUTH_EMAIL_VERIFIED", "AUTH", user.getTenantUserId(),
                    authMetadata("ONBOARDING", null));
            return true;
        });

        if (!Boolean.TRUE.equals(completed)) {
            throw new InvalidTokenException();
        }
    }

    public void forgotPassword(String email) {
        String normalizedEmail = email.trim().toLowerCase(Locale.ROOT);
        AuthLookupRepository.LoginUserRow user = authLookupRepository
                .findLoginUser(normalizedEmail)
                .orElse(null);
        if (user == null
                || !user.userActive()
                || user.userDeleted()
                || user.userStatus() != Tenant.STATUS_ACTIVE
                || !user.tenantActive()
                || user.tenantDeleted()
                || user.tenantStatus() != Tenant.STATUS_ACTIVE) {
            return;
        }

        PasswordResetDispatch dispatch = transactionCallback.executeInTenant(user.tenantId(), () -> {
            TenantUser tenantUser = tenantUserRepository
                    .findById(user.tenantUserId())
                    .orElse(null);
            if (tenantUser == null || !tenantUser.isActive() || tenantUser.isDeleted()) {
                return null;
            }
            String rawToken = jwtService.issueRefreshTokenRaw();
            Instant now = Instant.now();
            PasswordReset passwordReset = new PasswordReset(
                    tenantUser.getTenantId(),
                    tenantUser.getTenantUserId(),
                    TokenHasher.sha256Hex(rawToken),
                    now.plus(passwordResetTtlMinutes, ChronoUnit.MINUTES));
            passwordResetRepository.saveAndFlush(passwordReset);
            auditService.recordAuthEvent(tenantUser.getTenantId(), tenantUser.getTenantUserId(),
                    "AUTH_PASSWORD_RESET_REQUESTED", "AUTH", tenantUser.getTenantUserId(),
                    authMetadata("FORGOT_PASSWORD", null));
            return new PasswordResetDispatch(tenantUser, rawToken);
        });

        if (dispatch != null) {
            try {
                emailService.sendPasswordResetEmail(dispatch.user(), dispatch.rawToken());
            } catch (RuntimeException ex) {
                log.warn("Failed to send password reset email for user {}", dispatch.user().getTenantUserId());
            }
        }
    }

    /**
     * WF-AUTH-002: sends a fresh verification email to an unverified, active
     * tenant user. The caller always receives 202 so the endpoint cannot be
     * used to discover registered addresses. Repeated requests for the same
     * address inside the cooldown window are silently ignored.
     */
    /**
     * WF-AUTH-004: lets an HR/Tenant Admin unlock a locked login in their own
     * tenant. Unknown addresses and addresses in other tenants are a silent
     * no-op so the endpoint cannot be used to probe accounts.
     */
    public void unlockUser(String email, AuthenticatedUser principal) {
        if (principal == null || principal.tenantId() == null) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "FORBIDDEN",
                    "Only tenant users can unlock a locked login");
        }
        String normalizedEmail = email.trim().toLowerCase(Locale.ROOT);
        AuthLookupRepository.LoginUserRow user = authLookupRepository
                .findLoginUser(normalizedEmail)
                .orElse(null);
        if (user == null || !principal.tenantId().equals(user.tenantId())) {
            return;
        }
        transactionCallback.executeInTenant(principal.tenantId(), () -> {
            loginAttemptService.unlock(normalizedEmail);
            auditService.record("AUTH_UNLOCKED", "AUTH", user.tenantUserId(),
                    authMetadata("ADMIN_UNLOCK", null));
            return null;
        });
    }

    public void resendVerification(String email) {
        String normalizedEmail = email.trim().toLowerCase(Locale.ROOT);
        AuthLookupRepository.LoginUserRow user = authLookupRepository
                .findLoginUser(normalizedEmail)
                .orElse(null);
        if (user == null
                || !user.userActive()
                || user.userDeleted()
                || user.userStatus() != Tenant.STATUS_ACTIVE
                || !user.tenantActive()
                || user.tenantDeleted()
                || user.tenantStatus() != Tenant.STATUS_ACTIVE
                || user.emailVerified()) {
            return;
        }
        String throttleKey = loginAttemptService.identifierHash(normalizedEmail);
        Instant now = Instant.now();
        Instant previous = verificationResendSentAt.get(throttleKey);
        if (previous != null
                && previous.plusSeconds(VERIFICATION_RESEND_COOLDOWN_SECONDS).isAfter(now)) {
            return;
        }
        VerificationDispatch dispatch = transactionCallback.executeInTenant(user.tenantId(), () -> {
            TenantUser tenantUser = tenantUserRepository
                    .findById(user.tenantUserId())
                    .orElse(null);
            if (tenantUser == null
                    || !tenantUser.isActive()
                    || tenantUser.isDeleted()
                    || tenantUser.isEmailVerified()) {
                return null;
            }
            String rawToken = createVerificationToken(tenantUser);
            auditService.recordAuthEvent(tenantUser.getTenantId(), tenantUser.getTenantUserId(),
                    "AUTH_EMAIL_VERIFICATION_RESENT", "AUTH", tenantUser.getTenantUserId(),
                    authMetadata("RESEND_VERIFICATION", null));
            return new VerificationDispatch(tenantUser, rawToken);
        });
        if (dispatch == null) {
            return;
        }
        verificationResendSentAt.put(throttleKey, now);
        try {
            emailService.sendVerificationEmail(dispatch.user(), dispatch.rawToken());
        } catch (RuntimeException ex) {
            log.warn("Failed to send verification email for tenant {}", user.tenantId());
        }
    }

    public void resetPassword(String rawToken, String newPassword) {
        if (rawToken == null || rawToken.isBlank()) {
            throw new InvalidTokenException();
        }
        passwordPolicy.validate(newPassword);

        AuthLookupRepository.PasswordResetLookupRow lookup = authLookupRepository
                .findPasswordReset(TokenHasher.sha256Hex(rawToken))
                .orElseThrow(InvalidTokenException::new);
        if (lookup.usedAt() != null || !lookup.expiresAt().isAfter(Instant.now())) {
            throw new InvalidTokenException();
        }

        Boolean reset = transactionCallback.executeInTenant(lookup.tenantId(), () -> {
            PasswordReset passwordReset = passwordResetRepository
                    .findByIdForUpdate(lookup.passwordResetId())
                    .orElse(null);
            if (passwordReset == null
                    || passwordReset.getUsedAt() != null
                    || !passwordReset.getExpiresAt().isAfter(Instant.now())) {
                return false;
            }
            TenantUser user = tenantUserRepository
                    .findById(passwordReset.getTenantUserId())
                    .orElse(null);
            Tenant tenant = tenantRepository
                    .findById(passwordReset.getTenantId())
                    .orElse(null);
            if (user == null
                    || user.isDeleted()
                    || !user.isActive()
                    || tenant == null
                    || tenant.isDeleted()
                    || !tenant.isActive()) {
                return false;
            }
            user.changePassword(passwordEncoder.encode(newPassword));
            tenantUserRepository.saveAndFlush(user);
            passwordReset.markUsed();
            passwordResetRepository.saveAndFlush(passwordReset);
            refreshTokenRepository.revokeAllForUser(
                    user.getTenantId(), user.getTenantUserId(), Instant.now());
            auditService.recordAuthEvent(passwordReset.getTenantId(), user.getTenantUserId(),
                    "AUTH_PASSWORD_RESET", "AUTH", user.getTenantUserId(),
                    authMetadata("RESET_PASSWORD", null));
            return true;
        });

        if (!Boolean.TRUE.equals(reset)) {
            throw new InvalidTokenException();
        }
    }

    public String createVerificationToken(TenantUser user) {
        String rawToken = jwtService.issueRefreshTokenRaw();
        Instant now = Instant.now();
        EmailVerification verification = new EmailVerification(
                user.getTenantId(),
                user.getTenantUserId(),
                TokenHasher.sha256Hex(rawToken),
                now.plus(verificationTtlHours, ChronoUnit.HOURS));
        emailVerificationRepository.saveAndFlush(verification);
        return rawToken;
    }

    private LoginResult loginPlatformAdmin(
            PlatformUser user,
            String rawPassword,
            String email,
            String ipAddress,
            String userAgent) {
        if (!user.isActive()
                || user.isDeleted()
                || user.getStatus() != Tenant.STATUS_ACTIVE
                || !passwordEncoder.matches(rawPassword, user.getPasswordHash())) {
            loginAttemptService.recordFailure(email, ipAddress, "BAD_PLATFORM_CREDENTIALS");
            auditService.recordAuthEvent(null, user.getPlatformUserId(),
                    "AUTH_LOGIN_FAILED", "AUTH", user.getPlatformUserId(),
                    authMetadata("BAD_PLATFORM_CREDENTIALS", email));
            throw new InvalidCredentialsException();
        }
        if (mfaService.isMfaEnabled(
                null, MfaCredential.OWNER_PLATFORM_USER, user.getPlatformUserId())) {
            String challengeToken = jwtService.issueMfaChallengeToken(
                    user.getPlatformUserId(),
                    null,
                    user.getEmail(),
                    MfaCredential.OWNER_PLATFORM_USER);
            LoginResponse challengeResponse = new LoginResponse(
                    null,
                    "Bearer",
                    0,
                    user.getEmail(),
                    true,
                    null,
                    List.of(),
                    true,
                    challengeToken,
                    false);
            return new LoginResult(challengeResponse, null);
        }
        if (!platformMfaRequired) {
            // Task 1: APP_PLATFORM_MFA_REQUIRED=false skips forced enrolment for
            // platform operators. Enrolled accounts were challenged above.
            List<String> roles = PlatformRoles.grantedRoles(user.getRole());
            PlatformSession session = createPlatformSession(user, ipAddress, userAgent);
            String accessToken = jwtService.issueAccessToken(
                    user.getPlatformUserId(), null, user.getEmail(), roles, List.of(), 0L);
            loginAttemptService.recordSuccess(email, ipAddress);
            auditService.recordAuthEvent(null, user.getPlatformUserId(),
                    "AUTH_LOGIN_SUCCESS", "AUTH", user.getPlatformUserId(),
                    authMetadata("PLATFORM_MFA_OPTIONAL", email));
            LoginResponse response = new LoginResponse(
                    accessToken,
                    "Bearer",
                    jwtService.getAccessTtlSeconds(),
                    user.getEmail(),
                    true,
                    null,
                    roles,
                    false,
                    null,
                    false);
            return new LoginResult(response, session.rawRefreshToken());
        }
        // PADM-005: MFA is mandatory for platform roles. A correct password
        // without an enrolled second factor only receives a pending token that
        // can call the MFA enrollment endpoints; platform APIs stay closed.
        List<String> roles = List.of(PlatformRoles.ROLE_MFA_PENDING);
        List<String> permissions = List.of();
        String accessToken = jwtService.issueAccessToken(
                user.getPlatformUserId(), null, user.getEmail(), roles, permissions, 0L);
        loginAttemptService.recordSuccess(email, ipAddress);
        auditService.recordAuthEvent(null, user.getPlatformUserId(),
                "AUTH_LOGIN_SUCCESS", "AUTH", user.getPlatformUserId(),
                authMetadata("PLATFORM_MFA_ENROLLMENT_REQUIRED", email));
        LoginResponse response = new LoginResponse(
                accessToken,
                "Bearer",
                jwtService.getAccessTtlSeconds(),
                user.getEmail(),
                true,
                null,
                roles,
                false,
                null,
                true);
        return new LoginResult(response, null);
    }

    /**
     * Task 1: after a pending platform operator confirms MFA enrolment, issue
     * the full platform session (access token + refresh cookie) in one step.
     */
    public LoginResult completePlatformEnrollment(UUID platformUserId, HttpServletRequest httpRequest) {
        PlatformUser user = platformUserRepository.findById(platformUserId)
                .orElseThrow(InvalidCredentialsException::new);
        if (!user.isActive()
                || user.isDeleted()
                || user.getStatus() != Tenant.STATUS_ACTIVE) {
            throw new InvalidCredentialsException();
        }
        String email = user.getEmail().trim().toLowerCase(Locale.ROOT);
        String ipAddress = clientIp(httpRequest);
        String userAgent = truncate(httpRequest.getHeader("User-Agent"), 500);
        List<String> roles = PlatformRoles.grantedRoles(user.getRole());
        List<String> permissions = List.of();
        String accessToken = jwtService.issueAccessToken(
                user.getPlatformUserId(), null, user.getEmail(), roles, permissions, 0L);
        PlatformSession platformSession = createPlatformSession(user, ipAddress, userAgent);
        loginAttemptService.recordSuccess(email, ipAddress);
        auditService.recordAuthEvent(null, user.getPlatformUserId(),
                "AUTH_LOGIN_SUCCESS", "AUTH", user.getPlatformUserId(),
                authMetadata("PLATFORM_MFA_ENROLLED_LOGIN", email));
        LoginResponse response = new LoginResponse(
                accessToken,
                "Bearer",
                jwtService.getAccessTtlSeconds(),
                user.getEmail(),
                true,
                null,
                roles,
                false,
                null,
                false);
        return new LoginResult(response, platformSession.rawRefreshToken());
    }

    private PlatformSession createPlatformSession(
            PlatformUser user, String ipAddress, String userAgent) {
        String rawRefreshToken = jwtService.issueRefreshTokenRaw();
        Instant now = Instant.now();
        platformAdminCallback.execute(() -> {
            platformRefreshTokenRepository.saveAndFlush(new PlatformRefreshToken(
                    user.getPlatformUserId(),
                    TokenHasher.sha256Hex(rawRefreshToken),
                    now,
                    now.plus(jwtProperties.getRefreshTtlDays(), ChronoUnit.DAYS),
                    userAgent,
                    ipAddress));
            return null;
        });
        return new PlatformSession(
                PlatformRoles.grantedRoles(user.getRole()), rawRefreshToken);
    }

    private Map<String, Object> authMetadata(String reason, String email) {
        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("reason", reason);
        if (email != null) {
            metadata.put("identifierHash", loginAttemptService.identifierHash(email));
        }
        return metadata;
    }

    private void recordTenantAuthFailure(
            UUID tenantId, UUID tenantUserId, String action, String reason, String email) {
        transactionCallback.executeInTenant(tenantId, () -> {
            auditService.recordAuthEvent(tenantId, tenantUserId, action, "AUTH",
                    tenantUserId, authMetadata(reason, email));
            return null;
        });
    }

    private void recordLockout(String email) {
        Optional<PlatformUser> platformUser = platformUserRepository.findByEmailIgnoreCase(email);
        if (platformUser.isPresent()) {
            UUID platformUserId = platformUser.get().getPlatformUserId();
            auditService.recordAuthEvent(null, platformUserId, "AUTH_LOCKED", "AUTH",
                    platformUserId, authMetadata("ACCOUNT_LOCKED", email));
            return;
        }
        AuthLookupRepository.LoginUserRow user = authLookupRepository.findLoginUser(email)
                .orElse(null);
        if (user != null) {
            recordTenantAuthFailure(user.tenantId(), user.tenantUserId(),
                    "AUTH_LOCKED", "ACCOUNT_LOCKED", email);
            return;
        }
        auditService.recordAuthEvent(null, null, "AUTH_LOCKED", "AUTH", null,
                authMetadata("ACCOUNT_LOCKED", email));
    }

    private void revokeAllInTenant(UUID tenantId, UUID tenantUserId) {
        transactionCallback.executeInTenant(tenantId, () -> {
            refreshTokenRepository.revokeAllForUser(tenantId, tenantUserId, Instant.now());
            return null;
        });
    }

    private List<String> loadRoles(UUID tenantId, UUID tenantUserId) {
        List<?> rows = entityManager.createNativeQuery("""
                        SELECT r.code
                        FROM polar_iam.iam_user_role_assignments a
                        JOIN polar_iam.iam_roles r ON r.role_id = a.role_id
                        WHERE a.tenant_id = ?1
                          AND a.tenant_user_id = ?2
                          AND a.is_deleted = FALSE
                          AND a.is_active = TRUE
                          AND a.status = 1
                          AND r.is_deleted = FALSE
                          AND r.is_active = TRUE
                          AND r.status = 1
                        ORDER BY r.code
                        """)
                .setParameter(1, tenantId)
                .setParameter(2, tenantUserId)
                .getResultList();
        return rows.stream().map(Object::toString).toList();
    }

    private List<String> loadPermissions(UUID tenantId, UUID tenantUserId) {
        List<?> rows = entityManager.createNativeQuery("""
                        SELECT DISTINCT p.code
                        FROM polar_iam.iam_user_role_assignments a
                        JOIN polar_iam.iam_role_permissions rp
                          ON rp.role_id = a.role_id
                         AND rp.is_deleted = FALSE
                         AND rp.is_active = TRUE
                         AND rp.status = 1
                        JOIN polar_iam.iam_permissions p
                          ON p.permission_id = rp.permission_id
                         AND p.is_deleted = FALSE
                         AND p.is_active = TRUE
                         AND p.status = 1
                        WHERE a.tenant_id = ?1
                          AND a.tenant_user_id = ?2
                          AND a.is_deleted = FALSE
                          AND a.is_active = TRUE
                          AND a.status = 1
                        ORDER BY p.code
                        """)
                .setParameter(1, tenantId)
                .setParameter(2, tenantUserId)
                .getResultList();
        return rows.stream().map(Object::toString).toList();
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

    public record LoginResult(LoginResponse response, String rawRefreshToken) {
    }

    public record ChangePasswordResult(String email, String rawRefreshToken) {
    }

    private record PlatformSession(List<String> roles, String rawRefreshToken) {
    }

    public record RefreshResult(
            RefreshResponse response,
            String rawRefreshToken,
            UUID tenantId,
            UUID userId) {
    }

    private record TenantSession(
            List<String> roles,
            List<String> permissions,
            String rawRefreshToken,
            long sessionEpoch) {
    }

    private record PasswordResetDispatch(TenantUser user, String rawToken) {
    }

    private record VerificationDispatch(TenantUser user, String rawToken) {
    }

    private record RotationOutcome(RefreshResult result, boolean theft) {

        static RotationOutcome success(RefreshResult result) {
            return new RotationOutcome(result, false);
        }

        static RotationOutcome theftDetected() {
            return new RotationOutcome(null, true);
        }

        static RotationOutcome invalid() {
            return new RotationOutcome(null, false);
        }
    }
}
