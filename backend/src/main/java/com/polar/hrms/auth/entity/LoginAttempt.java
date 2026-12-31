package com.polar.hrms.auth.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/**
 * Pre-authentication audit record. Intentionally has no tenant_id or common
 * audit columns; see V7 for the documented exception.
 */
@Entity
@Table(name = "auth_login_attempts", schema = "polar_auth")
public class LoginAttempt {

    @Id
    @Column(name = "login_attempt_id", nullable = false, updatable = false)
    private UUID loginAttemptId;

    @Column(name = "email_hash", nullable = false, length = 64)
    private String emailHash;

    @Column(name = "ip_address", nullable = false, length = 45)
    private String ipAddress;

    @Column(name = "attempted_at", nullable = false, updatable = false)
    private Instant attemptedAt;

    @Column(name = "success", nullable = false)
    private boolean success;

    @Column(name = "failure_reason", length = 100)
    private String failureReason;

    protected LoginAttempt() {
    }

    public LoginAttempt(String emailHash, String ipAddress, boolean success, String failureReason) {
        this.loginAttemptId = UUID.randomUUID();
        this.emailHash = emailHash;
        this.ipAddress = ipAddress;
        this.attemptedAt = Instant.now();
        this.success = success;
        this.failureReason = failureReason;
    }

    public UUID getLoginAttemptId() {
        return loginAttemptId;
    }

    public String getEmailHash() {
        return emailHash;
    }

    public String getIpAddress() {
        return ipAddress;
    }

    public Instant getAttemptedAt() {
        return attemptedAt;
    }

    public boolean isSuccess() {
        return success;
    }

    public String getFailureReason() {
        return failureReason;
    }
}
