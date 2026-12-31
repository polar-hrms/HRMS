package com.polar.hrms.org.service;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Rebuilds the organization-chart materialized view. The view has no RLS of
 * its own, so the refresh function is SECURITY DEFINER and the application only
 * ever reads it with an explicit tenant predicate.
 *
 * <p>WF-ORG-001: the refresh no longer runs inside the employee write
 * transaction. It is scheduled in a separate transaction after the business
 * change commits, and a refresh failure is logged without rolling back the
 * employee change. The refresh still finishes before the service call returns,
 * so a caller that reads the chart right after the write sees the new state.</p>
 */
@Component
public class OrgChartRefresher {

    private static final Logger log = LoggerFactory.getLogger(OrgChartRefresher.class);

    @PersistenceContext
    private EntityManager entityManager;

    private final TransactionTemplate requiresNew;

    public OrgChartRefresher(PlatformTransactionManager transactionManager) {
        this.requiresNew = new TransactionTemplate(transactionManager);
        this.requiresNew.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public void refresh() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    refreshIsolated();
                }
            });
        } else {
            refreshIsolated();
        }
    }

    private void refreshIsolated() {
        try {
            requiresNew.executeWithoutResult(status ->
                    entityManager.createNativeQuery("SELECT polar_org.refresh_org_chart()")
                            .getSingleResult());
        } catch (RuntimeException exception) {
            // The employee write is already committed. A chart refresh failure
            // must not fail the request; the next successful write or a manual
            // refresher call will rebuild the view.
            log.warn("Org chart refresh failed after a committed employee change: {}",
                    exception.getClass().getSimpleName());
        }
    }
}
