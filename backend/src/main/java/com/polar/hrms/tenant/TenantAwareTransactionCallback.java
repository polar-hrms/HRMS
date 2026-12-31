package com.polar.hrms.tenant;

import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Objects;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Runs tenant-owned work inside one JPA/JDBC transaction and sets the
 * PostgreSQL tenant context transaction-locally with
 * {@code set_config('app.tenant_id', ?, true)}.
 *
 * <p>The setting is never session-global: PostgreSQL clears it when the
 * transaction commits or rolls back. The RLS policies on tenant-owned tables
 * read the same setting. The native query runs through the transaction-bound
 * EntityManager, so it uses the same connection as the JPA writes.</p>
 */
@Component
public class TenantAwareTransactionCallback {

    private final TransactionTemplate transactionTemplate;
    private final EntityManager entityManager;

    public TenantAwareTransactionCallback(
            TransactionTemplate transactionTemplate,
            EntityManager entityManager) {
        this.transactionTemplate = transactionTemplate;
        this.entityManager = entityManager;
    }

    public <T> T execute(Supplier<T> action) {
        return executeInTenant(TenantContext.requireTenantId(), action);
    }

    public <T> T executeInTenant(UUID tenantId, Supplier<T> action) {
        Objects.requireNonNull(tenantId, "tenantId must not be null");
        return transactionTemplate.execute(status -> {
            entityManager.createNativeQuery("SELECT set_config('app.tenant_id', ?1, true)")
                    .setParameter(1, tenantId.toString())
                    .getSingleResult();
            return action.get();
        });
    }
}
