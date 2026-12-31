package com.polar.hrms.tenant.repository;

import com.polar.hrms.tenant.entity.TenantStatusHistory;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface TenantStatusHistoryRepository extends JpaRepository<TenantStatusHistory, UUID> {

    List<TenantStatusHistory> findByTenantIdOrderByCreatedAtAsc(UUID tenantId);
}
