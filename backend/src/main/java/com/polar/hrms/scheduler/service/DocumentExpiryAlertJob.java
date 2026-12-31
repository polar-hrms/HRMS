package com.polar.hrms.scheduler.service;

import com.polar.hrms.scheduler.entity.JobRun;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * GAP-M4-02: daily document expiry scan.
 *
 * <p>Creates one in-app notification per recipient when an employee document
 * expires within the next 30 days ({@code DOCUMENT_EXPIRING}) or expired within
 * the last 30 days ({@code DOCUMENT_EXPIRED}). The notification dedupe index
 * makes repeated runs idempotent, so each document produces each alert once
 * per recipient.</p>
 */
@Component
public class DocumentExpiryAlertJob implements TenantJob {

    static final int WINDOW_DAYS = 30;

    private final JdbcTemplate jdbcTemplate;

    public DocumentExpiryAlertJob(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public String name() {
        return JobRun.DOCUMENT_EXPIRY_ALERTS;
    }

    @Override
    public int execute(UUID tenantId) {
        List<Map<String, Object>> documents = jdbcTemplate.queryForList("""
                SELECT d.employee_document_id, d.employee_id, d.document_name, d.expiry_date,
                       e.tenant_user_id,
                       trim(coalesce(e.first_name, '') || ' ' || coalesce(e.last_name, '')) AS employee_name
                FROM polar_emp.emp_employee_documents d
                JOIN polar_emp.emp_employees e
                  ON e.tenant_id = d.tenant_id AND e.employee_id = d.employee_id
                 AND e.is_deleted = FALSE
                WHERE d.tenant_id = ? AND d.is_deleted = FALSE
                  AND d.expiry_date IS NOT NULL
                  AND d.expiry_date <= CURRENT_DATE + ?
                  AND d.expiry_date >= CURRENT_DATE - ?
                ORDER BY d.expiry_date, d.employee_document_id
                """, tenantId, WINDOW_DAYS, WINDOW_DAYS);
        if (documents.isEmpty()) {
            return 0;
        }
        List<UUID> admins = jdbcTemplate.queryForList("""
                SELECT DISTINCT u.tenant_user_id
                FROM polar_tenant.tenant_users u
                JOIN polar_iam.iam_user_role_assignments a
                  ON a.tenant_id = u.tenant_id AND a.tenant_user_id = u.tenant_user_id
                 AND a.is_deleted = FALSE AND a.is_active = TRUE
                JOIN polar_iam.iam_roles r
                  ON r.role_id = a.role_id AND r.is_deleted = FALSE
                WHERE u.tenant_id = ?
                  AND u.is_deleted = FALSE AND u.is_active = TRUE
                  AND r.code IN ('TENANT_ADMIN', 'HR_ADMIN')
                """, UUID.class, tenantId);
        LocalDate today = LocalDate.now();
        int created = 0;
        for (Map<String, Object> document : documents) {
            UUID documentId = (UUID) document.get("employee_document_id");
            UUID employeeId = (UUID) document.get("employee_id");
            String documentName = String.valueOf(document.get("document_name"));
            String employeeName = document.get("employee_name") == null
                    ? "Employee"
                    : document.get("employee_name").toString();
            LocalDate expiryDate = ((java.sql.Date) document.get("expiry_date")).toLocalDate();
            boolean expired = expiryDate.isBefore(today);
            String templateCode = expired ? "DOCUMENT_EXPIRED" : "DOCUMENT_EXPIRING";
            String title = expired ? "Employee document expired" : "Employee document expiring soon";
            String body = expired
                    ? documentName + " for " + employeeName + " expired on " + expiryDate + "."
                    : documentName + " for " + employeeName + " expires on " + expiryDate + ".";
            Set<UUID> recipients = new LinkedHashSet<>();
            if (document.get("tenant_user_id") != null) {
                recipients.add((UUID) document.get("tenant_user_id"));
            }
            recipients.addAll(admins);
            for (UUID userId : recipients) {
                created += insertNotification(
                        tenantId, userId, templateCode, title, body,
                        documentId, employeeId);
            }
        }
        return created;
    }

    private int insertNotification(
            UUID tenantId,
            UUID userId,
            String templateCode,
            String title,
            String body,
            UUID documentId,
            UUID employeeId) {
        return jdbcTemplate.update("""
                INSERT INTO polar_notif.notif_notifications
                    (notification_id, tenant_id, user_id, template_code, title, body,
                     entity_type, entity_id, action_url, is_read, created_at)
                VALUES (gen_random_uuid(), ?, ?, ?, ?, ?, 'EMPLOYEE_DOCUMENT', ?, ?, FALSE,
                        CURRENT_TIMESTAMP)
                ON CONFLICT DO NOTHING
                """, tenantId, userId, templateCode, title, body, documentId,
                "/dashboard/employees/" + employeeId);
    }
}
