package com.polar.hrms.tenant.repository;

import com.polar.hrms.tenant.entity.Tenant;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TenantRepository extends JpaRepository<Tenant, UUID> {

    boolean existsBySlugIgnoreCase(String slug);

    Optional<Tenant> findBySlugIgnoreCase(String slug);

    @Query("""
            select t.status, count(t) from Tenant t
            where t.isDeleted = false
            group by t.status
            """)
    List<Object[]> countByStatus();

    @Query("""
            select t from Tenant t
            where t.isDeleted = false
            order by t.createdAt desc
            """)
    List<Tenant> findRecent(Pageable pageable);

    @Query("""
            select t from Tenant t
            where t.isDeleted = false
              and t.isActive = true
              and t.status = :status
            order by t.tenantId asc
            """)
    List<Tenant> findActiveByStatus(@org.springframework.data.repository.query.Param("status") short status);

    /**
     * Dashboard suspended-tenant list (DASH-009). A suspended tenant has
     * {@code is_active = false} by design, so the active-only lookup above
     * cannot find it.
     */
    @Query("""
            select t from Tenant t
            where t.isDeleted = false
              and t.status = :status
            order by t.createdAt desc
            """)
    List<Tenant> findByStatusNewestFirst(
            @org.springframework.data.repository.query.Param("status") short status,
            Pageable pageable);
}
