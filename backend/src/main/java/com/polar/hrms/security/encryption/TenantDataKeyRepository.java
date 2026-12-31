package com.polar.hrms.security.encryption;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Reads and creates the per-tenant data encryption key (DEK).
 *
 * <p>The table is tenant-owned with forced RLS, so every query runs inside the
 * caller's tenant transaction; the explicit tenant_id predicate is kept as
 * defence in depth.</p>
 */
@Repository
public class TenantDataKeyRepository {

    @PersistenceContext
    private EntityManager entityManager;

    public Optional<byte[]> findWrappedKey(UUID tenantId) {
        @SuppressWarnings("unchecked")
        List<byte[]> rows = entityManager
                .createNativeQuery("""
                        SELECT wrapped_dek
                        FROM polar_emp.emp_tenant_data_keys
                        WHERE tenant_id = ?1
                        """)
                .setParameter(1, tenantId)
                .getResultList();
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.get(0));
    }

    /**
     * Inserts a wrapped key unless one already exists. Returns the authoritative
     * row afterwards, which resolves a concurrent first-use race safely.
     */
    public byte[] insertIfAbsent(UUID tenantId, byte[] wrappedDek) {
        entityManager.createNativeQuery("""
                INSERT INTO polar_emp.emp_tenant_data_keys
                    (tenant_id, wrapped_dek, key_version)
                VALUES (?1, ?2, 1)
                ON CONFLICT (tenant_id) DO NOTHING
                """)
                .setParameter(1, tenantId)
                .setParameter(2, wrappedDek)
                .executeUpdate();
        return findWrappedKey(tenantId)
                .orElseThrow(() -> new IllegalStateException(
                        "Tenant data encryption key could not be created"));
    }
}
