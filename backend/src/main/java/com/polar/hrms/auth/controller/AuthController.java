package com.polar.hrms.auth.controller;

import com.polar.hrms.auth.dto.AdminMfaResetRequest;
import com.polar.hrms.auth.dto.AuthSessionResponse;
import com.polar.hrms.auth.dto.ChangePasswordRequest;
import com.polar.hrms.auth.dto.ForgotPasswordRequest;
import com.polar.hrms.auth.dto.LoginRequest;
import com.polar.hrms.auth.dto.LoginResponse;
import com.polar.hrms.auth.dto.MeResponse;
import com.polar.hrms.auth.dto.MfaChallengeRequest;
import com.polar.hrms.auth.dto.MfaDisableRequest;
import com.polar.hrms.auth.dto.MfaEnrollResponse;
import com.polar.hrms.auth.dto.MfaStatusResponse;
import com.polar.hrms.auth.dto.MfaVerifyRequest;
import com.polar.hrms.auth.dto.MfaVerifyResponse;
import com.polar.hrms.auth.dto.OnboardingRequest;
import com.polar.hrms.auth.dto.RefreshResponse;
import com.polar.hrms.auth.dto.ResendVerificationRequest;
import com.polar.hrms.auth.dto.ResetPasswordRequest;
import com.polar.hrms.auth.dto.StepUpRequest;
import com.polar.hrms.auth.dto.StepUpResponse;
import com.polar.hrms.auth.dto.UnlockAccountRequest;
import com.polar.hrms.auth.dto.VerifyEmailRequest;
import com.polar.hrms.auth.exception.InvalidRefreshTokenException;
import com.polar.hrms.auth.service.AuthService;
import com.polar.hrms.auth.service.MfaService;
import com.polar.hrms.config.JwtProperties;
import com.polar.hrms.security.AuthenticatedUser;
import com.polar.hrms.security.PlatformRoles;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;
import java.util.List;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    public static final String REFRESH_COOKIE = "polar_refresh_token";
    private static final String REFRESH_COOKIE_PATH = "/api/v1/auth";

    private final AuthService authService;
    private final MfaService mfaService;
    private final JwtProperties jwtProperties;
    private final boolean secureCookie;

    public AuthController(
            AuthService authService,
            MfaService mfaService,
            JwtProperties jwtProperties,
            @Value("${app.auth.refresh-cookie-secure:false}") boolean secureCookie) {
        this.authService = authService;
        this.mfaService = mfaService;
        this.jwtProperties = jwtProperties;
        this.secureCookie = secureCookie;
    }

    @PostMapping("/login")
    public ResponseEntity<LoginResponse> login(
            @Valid @RequestBody LoginRequest request,
            HttpServletRequest httpRequest) {
        AuthService.LoginResult result = authService.login(request, httpRequest);
        ResponseEntity.BodyBuilder builder = ResponseEntity.ok();
        if (result.rawRefreshToken() != null) {
            builder.header(HttpHeaders.SET_COOKIE, refreshCookie(result.rawRefreshToken()).toString());
        }
        return builder.body(result.response());
    }

    @PostMapping("/mfa/challenge")
    public ResponseEntity<LoginResponse> mfaChallenge(
            @Valid @RequestBody MfaChallengeRequest request,
            HttpServletRequest httpRequest) {
        AuthService.LoginResult result = authService.completeMfaLogin(request, httpRequest);
        ResponseEntity.BodyBuilder builder = ResponseEntity.ok();
        if (result.rawRefreshToken() != null) {
            builder.header(HttpHeaders.SET_COOKIE, refreshCookie(result.rawRefreshToken()).toString());
        }
        return builder.body(result.response());
    }

    @PostMapping("/mfa/enroll")
    @PreAuthorize("hasAuthority('MFA_MANAGE') or " + PlatformRoles.HAS_ANY_PLATFORM_ROLE_OR_PENDING)
    public MfaEnrollResponse mfaEnroll(@AuthenticationPrincipal AuthenticatedUser principal) {
        return mfaService.enroll(principal);
    }

    @PostMapping("/mfa/verify")
    @PreAuthorize("hasAuthority('MFA_MANAGE') or " + PlatformRoles.HAS_ANY_PLATFORM_ROLE_OR_PENDING)
    public ResponseEntity<MfaVerifyResponse> mfaVerify(
            @Valid @RequestBody MfaVerifyRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal,
            HttpServletRequest httpRequest) {
        MfaVerifyResponse verified = mfaService.verifyEnrollment(principal, request.code());
        if (principal.tenantId() == null) {
            AuthService.LoginResult session = authService.completePlatformEnrollment(
                    principal.userId(), httpRequest);
            MfaVerifyResponse response = new MfaVerifyResponse(
                    verified.enabled(),
                    verified.recoveryCodes(),
                    session.response().accessToken(),
                    session.response().roles());
            return ResponseEntity.ok()
                    .header(HttpHeaders.SET_COOKIE,
                            refreshCookie(session.rawRefreshToken()).toString())
                    .body(response);
        }
        return ResponseEntity.ok(verified);
    }

    @GetMapping("/mfa/status")
    @PreAuthorize("hasAuthority('MFA_MANAGE') or " + PlatformRoles.HAS_ANY_PLATFORM_ROLE_OR_PENDING)
    public MfaStatusResponse mfaStatus(@AuthenticationPrincipal AuthenticatedUser principal) {
        return mfaService.status(principal);
    }

    @PostMapping("/mfa/disable")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAuthority('MFA_MANAGE') or " + PlatformRoles.HAS_ANY_PLATFORM_ROLE)
    public void mfaDisable(
            @Valid @RequestBody MfaDisableRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal,
            @RequestHeader(value = "X-Step-Up-Token", required = false) String stepUpToken) {
        mfaService.disable(principal, request.code(), stepUpToken);
    }

    @PostMapping("/step-up")
    @PreAuthorize(PlatformRoles.HAS_ANY_PLATFORM_ROLE)
    public StepUpResponse stepUp(
            @Valid @RequestBody StepUpRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal,
            HttpServletRequest httpRequest) {
        String stepUpToken = mfaService.verifyStepUp(
                principal, request.code(), request.password(), httpRequest.getRemoteAddr());
        return new StepUpResponse(stepUpToken, 300);
    }

    @PostMapping("/mfa/admin-reset")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAuthority('TENANT_USER_MANAGE')")
    public void mfaAdminReset(
            @Valid @RequestBody AdminMfaResetRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        mfaService.resetByAdmin(request.email(), principal);
    }

    @PostMapping("/refresh")
    public ResponseEntity<RefreshResponse> refresh(
            @CookieValue(name = REFRESH_COOKIE, required = false) String refreshToken) {
        if (refreshToken == null || refreshToken.isBlank()) {
            throw new InvalidRefreshTokenException();
        }
        AuthService.RefreshResult result = authService.refresh(refreshToken);
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, refreshCookie(result.rawRefreshToken()).toString())
                .body(result.response());
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(
            @CookieValue(name = REFRESH_COOKIE, required = false) String refreshToken) {
        authService.logout(refreshToken);
        return ResponseEntity.noContent()
                .header(HttpHeaders.SET_COOKIE, clearedRefreshCookie().toString())
                .build();
    }

    @PostMapping("/change-password")
    public ResponseEntity<Void> changePassword(
            @Valid @RequestBody ChangePasswordRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal,
            HttpServletRequest httpRequest) {
        AuthService.ChangePasswordResult result =
                authService.changeOwnPassword(request, principal, httpRequest);
        return ResponseEntity.noContent()
                .header(HttpHeaders.SET_COOKIE,
                        refreshCookie(result.rawRefreshToken()).toString())
                .build();
    }

    @GetMapping("/me")
    public MeResponse me(@AuthenticationPrincipal AuthenticatedUser principal) {
        return authService.me(principal);
    }

    @GetMapping("/sessions")
    @PreAuthorize("isAuthenticated()")
    public List<AuthSessionResponse> sessions(
            @CookieValue(name = REFRESH_COOKIE, required = false) String refreshToken,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return authService.listSessions(principal, refreshToken);
    }

    @DeleteMapping("/sessions/{sessionId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("isAuthenticated()")
    public void revokeSession(
            @PathVariable java.util.UUID sessionId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        authService.revokeSession(sessionId, principal);
    }

    @PostMapping("/sessions/revoke-all")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<Void> revokeAllSessions(
            @AuthenticationPrincipal AuthenticatedUser principal,
            HttpServletRequest httpRequest) {
        String rawRefreshToken = authService.revokeAllSessions(principal, httpRequest);
        return ResponseEntity.noContent()
                .header(HttpHeaders.SET_COOKIE, refreshCookie(rawRefreshToken).toString())
                .build();
    }

    @PostMapping("/verify-email")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void verifyEmail(@Valid @RequestBody VerifyEmailRequest request) {
        authService.verifyEmail(request.token());
    }

    @PostMapping("/onboarding")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void onboarding(@Valid @RequestBody OnboardingRequest request) {
        authService.completeOnboarding(request.token(), request.newPassword());
    }

    @PostMapping("/resend-verification")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void resendVerification(@Valid @RequestBody ResendVerificationRequest request) {
        authService.resendVerification(request.email());
    }

    @PostMapping("/unlock")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAuthority('EMPLOYEE_PROVISION_USER')")
    public void unlock(
            @Valid @RequestBody UnlockAccountRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        authService.unlockUser(request.email(), principal);
    }

    @PostMapping("/forgot-password")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void forgotPassword(@Valid @RequestBody ForgotPasswordRequest request) {
        authService.forgotPassword(request.email());
    }

    @PostMapping("/reset-password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void resetPassword(@Valid @RequestBody ResetPasswordRequest request) {
        authService.resetPassword(request.token(), request.newPassword());
    }

    private ResponseCookie refreshCookie(String rawToken) {
        return ResponseCookie.from(REFRESH_COOKIE, rawToken)
                .httpOnly(true)
                .secure(secureCookie)
                .sameSite("Strict")
                .path(REFRESH_COOKIE_PATH)
                .maxAge(Duration.ofDays(jwtProperties.getRefreshTtlDays()))
                .build();
    }

    private ResponseCookie clearedRefreshCookie() {
        return ResponseCookie.from(REFRESH_COOKIE, "")
                .httpOnly(true)
                .secure(secureCookie)
                .sameSite("Strict")
                .path(REFRESH_COOKIE_PATH)
                .maxAge(Duration.ZERO)
                .build();
    }
}
