package com.polar.hrms.platform.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "sys_platform_users", schema = "polar_sys")
public class PlatformUser {

    @Id
    @Column(name = "platform_user_id", nullable = false, updatable = false)
    private UUID platformUserId;

    @Column(name = "email", nullable = false)
    private String email;

    @Column(name = "password_hash", nullable = false, length = 100)
    private String passwordHash;

    @Column(name = "display_name", nullable = false, length = 150)
    private String displayName;

    @Column(name = "role", nullable = false, length = 20)
    private String role = "OWNER";

    @Column(name = "status", nullable = false)
    private short status;

    @Column(name = "is_active", nullable = false)
    private boolean isActive;

    @Column(name = "is_deleted", nullable = false)
    private boolean isDeleted;

    @Column(name = "created_by", nullable = false, updatable = false)
    private UUID createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_by", nullable = false)
    private UUID updatedBy;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "deleted_by")
    private UUID deletedBy;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    @Column(name = "row_version", nullable = false)
    private long rowVersion;

    @Column(name = "remarks")
    private String remarks;

    protected PlatformUser() {
    }

    public PlatformUser(
            String email,
            String passwordHash,
            String displayName,
            String role,
            UUID actorId) {
        this.platformUserId = UUID.randomUUID();
        this.email = email;
        this.passwordHash = passwordHash;
        this.displayName = displayName;
        this.role = role;
        this.status = 1;
        this.isActive = true;
        this.isDeleted = false;
        this.createdBy = actorId;
        this.createdAt = Instant.now();
        this.updatedBy = actorId;
        this.updatedAt = this.createdAt;
        this.rowVersion = 1;
    }

    public UUID getPlatformUserId() {
        return platformUserId;
    }

    public void changePasswordHash(String passwordHash) {
        this.passwordHash = passwordHash;
        touch(this.updatedBy);
    }

    public void changePasswordHash(String passwordHash, UUID actorId) {
        this.passwordHash = passwordHash;
        touch(actorId);
    }

    public void changeEmail(String email) {
        this.email = email;
        touch(this.updatedBy);
    }

    public void changeDisplayName(String displayName, UUID actorId) {
        this.displayName = displayName;
        touch(actorId);
    }

    public void changeRole(String role, UUID actorId) {
        this.role = role;
        touch(actorId);
    }

    public void disable(UUID actorId) {
        this.status = 0;
        this.isActive = false;
        touch(actorId);
    }

    public void enable(UUID actorId) {
        this.status = 1;
        this.isActive = true;
        touch(actorId);
    }

    private void touch(UUID actorId) {
        this.updatedBy = actorId;
        this.updatedAt = Instant.now();
        this.rowVersion = this.rowVersion + 1;
    }

    public String getEmail() {
        return email;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getRole() {
        return role;
    }

    public short getStatus() {
        return status;
    }

    public boolean isActive() {
        return isActive;
    }

    public boolean isDeleted() {
        return isDeleted;
    }

    public UUID getCreatedBy() {
        return createdBy;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public UUID getUpdatedBy() {
        return updatedBy;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public UUID getDeletedBy() {
        return deletedBy;
    }

    public Instant getDeletedAt() {
        return deletedAt;
    }

    public long getRowVersion() {
        return rowVersion;
    }

    public String getRemarks() {
        return remarks;
    }
}
