package com.polar.hrms.auth.repository;

import com.polar.hrms.auth.entity.LoginAttempt;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface LoginAttemptRepository extends JpaRepository<LoginAttempt, UUID> {

    @Query("""
            select max(a.attemptedAt)
              from LoginAttempt a
             where a.emailHash = :emailHash
               and a.success = true
            """)
    Optional<Instant> findLastSuccessAt(@Param("emailHash") String emailHash);

    @Query("""
            select max(a.attemptedAt)
              from LoginAttempt a
             where a.emailHash = :emailHash
               and a.success = false
               and a.attemptedAt > :after
            """)
    Optional<Instant> findLastFailureAt(
            @Param("emailHash") String emailHash,
            @Param("after") Instant after);

    @Query("""
            select count(a)
              from LoginAttempt a
             where a.emailHash = :emailHash
               and a.success = false
               and a.attemptedAt >= :from
               and a.attemptedAt <= :to
            """)
    long countFailuresBetween(
            @Param("emailHash") String emailHash,
            @Param("from") Instant from,
            @Param("to") Instant to);

    /** Retention purge (SEC-001). Deletes rows written before the cutoff. */
    @Modifying
    @Transactional
    @Query("delete from LoginAttempt a where a.attemptedAt < :cutoff")
    int deleteOlderThan(@Param("cutoff") Instant cutoff);

    /** WF-AUTH-004: clears the failure history that keeps an account locked. */
    @Modifying
    @Transactional
    @Query("delete from LoginAttempt a where a.emailHash = :emailHash")
    int deleteByEmailHash(@Param("emailHash") String emailHash);
}
