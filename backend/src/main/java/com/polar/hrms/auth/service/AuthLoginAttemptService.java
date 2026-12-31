package com.polar.hrms.auth.service;

import com.polar.hrms.auth.entity.LoginAttempt;
import com.polar.hrms.auth.repository.LoginAttemptRepository;
import com.polar.hrms.config.JwtProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Records and evaluates login attempts for account lockout (D-61).
 *
 * <p>SEC-001: the identifier is stored as a deterministic keyed hash
 * (HMAC-SHA-256 of the normalised email, keyed from a JWT-secret-derived key),
 * never as a readable address. The hash is stable across restarts, so the
 * five-failures-in-fifteen-minutes window still works. The retention window is
 * 90 days; expired rows are deleted on write at most once per hour, which keeps
 * the table bounded even while the scheduler is disabled.</p>
 */
@Service
public class AuthLoginAttemptService {

    private static final Logger log = LoggerFactory.getLogger(AuthLoginAttemptService.class);

    private static final int MAX_FAILURES = 5;
    private static final Duration FAILURE_WINDOW = Duration.ofMinutes(15);
    private static final Duration LOCK_DURATION = Duration.ofMinutes(30);
    static final Duration RETENTION = Duration.ofDays(90);
    private static final long PURGE_INTERVAL_SECONDS = 3600;
    private static final String KEY_SALT = "polar-hrms|auth-login-attempts|v1";

    private final LoginAttemptRepository loginAttemptRepository;
    private final byte[] hashingKey;
    private final AtomicLong lastPurgeEpochSecond = new AtomicLong(0);

    public AuthLoginAttemptService(
            LoginAttemptRepository loginAttemptRepository,
            JwtProperties jwtProperties) {
        this.loginAttemptRepository = loginAttemptRepository;
        this.hashingKey = deriveKey(jwtProperties.getSecret());
    }

    /**
     * Locks a hashed identifier after five failures inside a 15-minute window.
     * The lock lasts 30 minutes from the most recent failure. A successful
     * login resets the failure history used by this check. IP addresses are
     * recorded for audit but do not weaken the account lock.
     */
    public boolean isLocked(String email) {
        String emailHash = hash(email);
        Instant now = Instant.now();
        Instant lastSuccess = loginAttemptRepository
                .findLastSuccessAt(emailHash)
                .orElse(Instant.EPOCH);
        Instant lastFailure = loginAttemptRepository
                .findLastFailureAt(emailHash, lastSuccess)
                .orElse(null);
        if (lastFailure == null) {
            return false;
        }
        long failures = loginAttemptRepository.countFailuresBetween(
                emailHash,
                lastFailure.minus(FAILURE_WINDOW),
                lastFailure);
        return failures >= MAX_FAILURES && now.isBefore(lastFailure.plus(LOCK_DURATION));
    }

    /**
     * Returns the keyed identifier hash used for audit metadata so auth events
     * never store a readable address (WF-AUTH-001).
     */
    public String identifierHash(String email) {
        return hash(email);
    }

    /**
     * WF-AUTH-004: removes the stored attempts for the identifier, which ends
     * a lockout immediately. Returns the number of removed rows.
     */
    public int unlock(String email) {
        return loginAttemptRepository.deleteByEmailHash(hash(email));
    }

    public void recordSuccess(String email, String ipAddress) {
        purgeExpiredIfDue();
        loginAttemptRepository.save(new LoginAttempt(hash(email), ipAddress, true, null));
    }

    public void recordFailure(String email, String ipAddress, String reason) {
        purgeExpiredIfDue();
        String safeReason = reason == null ? null : reason.substring(0, Math.min(reason.length(), 100));
        loginAttemptRepository.save(new LoginAttempt(hash(email), ipAddress, false, safeReason));
    }

    /**
     * Deletes rows past the retention window. Guarded so a burst of logins
     * performs at most one delete per hour. A purge failure never fails the
     * login itself.
     */
    void purgeExpiredIfDue() {
        long now = Instant.now().getEpochSecond();
        long last = lastPurgeEpochSecond.get();
        if (now - last < PURGE_INTERVAL_SECONDS) {
            return;
        }
        if (!lastPurgeEpochSecond.compareAndSet(last, now)) {
            return;
        }
        try {
            int deleted = loginAttemptRepository.deleteOlderThan(
                    Instant.now().minus(RETENTION));
            if (deleted > 0) {
                log.info("Purged {} login attempt rows older than {} days",
                        deleted, RETENTION.toDays());
            }
        } catch (RuntimeException exception) {
            log.warn("Login attempt retention purge failed: {}", exception.getMessage());
        }
    }

    private String hash(String email) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(hashingKey, "HmacSHA256"));
            return HexFormat.of().formatHex(
                    mac.doFinal(normalize(email).getBytes(StandardCharsets.UTF_8)));
        } catch (Exception exception) {
            throw new IllegalStateException(
                    "Unable to hash login attempt identifier", exception);
        }
    }

    private static byte[] deriveKey(String jwtSecret) {
        if (jwtSecret == null || jwtSecret.isBlank()) {
            throw new IllegalStateException(
                    "JWT_SECRET is required to hash login attempt identifiers");
        }
        try {
            return MessageDigest.getInstance("SHA-256")
                    .digest((jwtSecret + "|" + KEY_SALT).getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is not available", exception);
        }
    }

    private String normalize(String email) {
        return email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
    }
}
