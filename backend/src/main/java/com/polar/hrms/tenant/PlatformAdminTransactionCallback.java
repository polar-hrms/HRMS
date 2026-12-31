package com.polar.hrms.tenant;

import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.function.Supplier;

/**
 * Runs platform-scoped audit work inside one JPA/JDBC transaction and sets the
 * PostgreSQL platform-admin context transaction-locally with
 * {@code set_config('app.is_platform_admin', 'true', true)}.
 *
 * <p>The audit table's platform policy (V27) requires this flag before a
 * {@code tenant_id IS NULL} row can be read or written. The setting is never
 * session-global: PostgreSQL clears it when the transaction commits or rolls
 * back, so a tenant transaction can never inherit it from a pooled
 * connection.</p>
 */
@Component
public class PlatformAdminTransactionCallback {

    private final TransactionTemplate transactionTemplate;
    private final EntityManager entityManager;

    public PlatformAdminTransactionCallback(
            TransactionTemplate transactionTemplate,
            EntityManager entityManager) {
        this.transactionTemplate = transactionTemplate;
        this.entityManager = entityManager;
    }

    public <T> T execute(Supplier<T> action) {
        return transactionTemplate.execute(status -> {
            entityManager.createNativeQuery(
                            "SELECT set_config('app.is_platform_admin', 'true', true)")
                    .getSingleResult();
            return action.get();
        });
    }
}
