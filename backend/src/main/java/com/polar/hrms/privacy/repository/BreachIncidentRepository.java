package com.polar.hrms.privacy.repository;

import com.polar.hrms.privacy.entity.BreachIncident;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface BreachIncidentRepository extends JpaRepository<BreachIncident, UUID> {

    Optional<BreachIncident> findByIncidentIdAndIsDeletedFalse(UUID incidentId);

    Optional<BreachIncident> findByIncidentIdAndTenantIdAndIsDeletedFalse(
            UUID incidentId, UUID tenantId);

    List<BreachIncident> findByIsDeletedFalseOrderByDetectedAtDesc();

    List<BreachIncident> findByTenantIdAndIsDeletedFalseOrderByDetectedAtDesc(UUID tenantId);

    List<BreachIncident> findByTenantIdAndStatusNotAndIsDeletedFalseOrderByDetectedAtDesc(
            UUID tenantId, String status);
}
