package com.polar.hrms.platform.repository;

import com.polar.hrms.platform.entity.PlatformUser;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PlatformUserRepository extends JpaRepository<PlatformUser, UUID> {

    boolean existsByPasswordHash(String passwordHash);

    Optional<PlatformUser> findFirstByOrderByCreatedAtAsc();

    Optional<PlatformUser> findByEmailIgnoreCase(String email);

    /** Serializes Owner role/disable checks so two concurrent demotions cannot remove the last Owner. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from PlatformUser u where u.isDeleted = false order by u.createdAt")
    List<PlatformUser> findAllForOwnerGuard();
}
