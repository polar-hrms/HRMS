package com.polar.hrms.scheduler.service;

import com.polar.hrms.auth.service.EmailService;
import com.polar.hrms.scheduler.entity.JobRun;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * WF-NOTIF-003: retries workflow email outbox rows that failed on the first
 * synchronous send. Rows with five failed attempts are left FAILED for support.
 */
@Component
public class NotificationRetryJob implements TenantJob {

    private static final Logger log = LoggerFactory.getLogger(NotificationRetryJob.class);
    private static final int MAX_ATTEMPTS = 5;

    @PersistenceContext
    private EntityManager entityManager;

    private final EmailService emailService;

    public NotificationRetryJob(EmailService emailService) {
        this.emailService = emailService;
    }

    @Override
    public String name() {
        return JobRun.NOTIFICATION_RETRY;
    }

    @Override
    public int execute(UUID tenantId) {
        @SuppressWarnings("unchecked")
        List<Object[]> rows = entityManager.createNativeQuery("""
                SELECT o.outbox_id, o.user_id, o.template_code, o.subject, o.body,
                       u.email, o.attempts
                FROM polar_notif.notif_outbox o
                JOIN polar_tenant.tenant_users u
                  ON u.tenant_id = o.tenant_id AND u.tenant_user_id = o.user_id
                WHERE o.tenant_id = ?1
                  AND o.status = 'FAILED'
                  AND o.attempts < ?2
                ORDER BY o.created_at
                """)
                .setParameter(1, tenantId)
                .setParameter(2, MAX_ATTEMPTS)
                .getResultList();
        int processed = 0;
        for (Object[] row : rows) {
            UUID outboxId = (UUID) row[0];
            UUID userId = (UUID) row[1];
            String templateCode = (String) row[2];
            String subject = (String) row[3];
            String body = (String) row[4];
            String email = (String) row[5];
            String status = "SENT";
            String error = null;
            try {
                emailService.sendWorkflowEmail(tenantId, email, templateCode, subject, body);
            } catch (RuntimeException exception) {
                status = "FAILED";
                error = exception.getClass().getSimpleName();
                log.warn("Workflow email retry failed: tenant={} template={}",
                        tenantId, templateCode);
            }
            Instant now = Instant.now();
            entityManager.createNativeQuery("""
                    UPDATE polar_notif.notif_outbox
                       SET status = ?1, attempts = attempts + 1,
                           last_error = ?2, updated_at = ?3,
                           sent_at = CASE WHEN ?1 = 'SENT' THEN ?3 ELSE sent_at END
                     WHERE outbox_id = ?4
                    """)
                    .setParameter(1, status)
                    .setParameter(2, error)
                    .setParameter(3, now)
                    .setParameter(4, outboxId)
                    .executeUpdate();
            processed++;
        }
        return processed;
    }
}
