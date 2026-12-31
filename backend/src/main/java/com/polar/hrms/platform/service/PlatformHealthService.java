package com.polar.hrms.platform.service;

import com.polar.hrms.tenant.PlatformAdminTransactionCallback;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * PADM-021: authenticated platform health and operations details. These are
 * metadata only: no tenant employee, attendance, leave or document rows.
 */
@Service
public class PlatformHealthService {

    private final JdbcTemplate jdbc;
    private final PlatformAdminTransactionCallback platformAdminCallback;
    private final boolean schedulerEnabled;
    private final String appVersion;
    private final String smtpHost;
    private final String backupEvidence;

    public PlatformHealthService(
            JdbcTemplate jdbc,
            PlatformAdminTransactionCallback platformAdminCallback,
            @Value("${app.scheduler.enabled:false}") boolean schedulerEnabled,
            @Value("${app.version:dev}") String appVersion,
            @Value("${spring.mail.host:}") String smtpHost,
            @Value("${app.operations.backup-evidence:not configured}") String backupEvidence) {
        this.jdbc = jdbc;
        this.platformAdminCallback = platformAdminCallback;
        this.schedulerEnabled = schedulerEnabled;
        this.appVersion = appVersion;
        this.smtpHost = smtpHost;
        this.backupEvidence = backupEvidence;
    }

    public Map<String, Object> health() {
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("status", "UP");
        response.put("service", "polar-hrms");
        response.put("version", appVersion);
        response.put("generatedAt", Instant.now().toString());
        Map<String, Object> components = new LinkedHashMap<>();
        components.put("database", component("UP", "PostgreSQL queried successfully"));
        components.put("flyway", component("UP", "schema migration head " + migrationVersion()));
        components.put("scheduler", component(schedulerEnabled ? "UP" : "DISABLED",
                schedulerEnabled ? "Scheduler enabled" : "Scheduler disabled by configuration"));
        components.put("mail", component(smtpHost == null || smtpHost.isBlank() ? "DISABLED" : "UP",
                smtpHost == null || smtpHost.isBlank()
                        ? "SMTP host is not configured" : "SMTP host configured"));
        components.put("storage", component("UP", storageSummary()));
        components.put("backup", component("UNKNOWN",
                "Backup/restore evidence: " + backupEvidence));
        response.put("components", components);
        response.put("scheduler", schedulerSummary());
        response.put("mailOutbox", outboxSummary());
        response.put("failedJobs", failedJobs());
        response.put("openIncidents", countSafe("""
                SELECT count(*) FROM polar_priv.priv_breach_incidents
                 WHERE is_deleted = FALSE AND status <> 'CLOSED'
                """));
        List<String> alerts = new ArrayList<>();
        if (!"UP".equals(((Map<?, ?>) components.get("database")).get("status"))) {
            alerts.add("Database connectivity needs attention");
        }
        Map<String, Object> outbox = outboxSummary();
        if (((Number) outbox.getOrDefault("failed", 0)).longValue() > 0) {
            alerts.add("Notification outbox has failed messages");
        }
        if (!failedJobs().isEmpty()) {
            alerts.add(failedJobs().size() + " failed/skipped job run(s) in the last 24 hours");
        }
        response.put("alerts", alerts);
        return response;
    }

    private String migrationVersion() {
        try {
            return jdbc.queryForObject("""
                    SELECT version FROM flyway_schema_history
                     WHERE success = TRUE ORDER BY installed_rank DESC LIMIT 1
                    """, String.class);
        } catch (Exception ex) {
            return "UNKNOWN";
        }
    }

    private String storageSummary() {
        try {
            Map<String, Object> row = jdbc.queryForMap(
                    "SELECT count(*) AS files, COALESCE(sum(file_size), 0) AS bytes FROM polar_sys.sys_files");
            return row.get("files") + " files, " + row.get("bytes") + " bytes";
        } catch (Exception ex) {
            return "Storage metadata unavailable";
        }
    }

    private Map<String, Object> schedulerSummary() {
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("enabled", schedulerEnabled);
        try {
            List<Map<String, Object>> rows = jdbc.queryForList("""
                    SELECT job_name, status, count(*) AS runs, max(started_at) AS last_started
                      FROM polar_sys.sys_job_runs
                     WHERE started_at >= CURRENT_TIMESTAMP - INTERVAL '24 hours'
                     GROUP BY job_name, status ORDER BY job_name, status
                    """);
            summary.put("last24h", rows);
        } catch (Exception ex) {
            summary.put("last24h", List.of());
        }
        return summary;
    }

    private Map<String, Object> outboxSummary() {
        Map<String, Object> summary = new LinkedHashMap<>();
        try {
            List<Map<String, Object>> rows = jdbc.queryForList("""
                    SELECT status, count(*) AS total FROM polar_notif.notif_outbox
                     GROUP BY status
                    """);
            long pending = 0, failed = 0, sent = 0;
            for (Map<String, Object> row : rows) {
                long value = ((Number) row.get("total")).longValue();
                switch (String.valueOf(row.get("status"))) {
                    case "PENDING" -> pending = value;
                    case "FAILED" -> failed = value;
                    case "SENT" -> sent = value;
                    default -> {
                    }
                }
            }
            summary.put("pending", pending);
            summary.put("failed", failed);
            summary.put("sent", sent);
        } catch (Exception ex) {
            summary.put("pending", 0);
            summary.put("failed", 0);
            summary.put("sent", 0);
            summary.put("note", "Outbox visibility unavailable");
        }
        return summary;
    }

    private List<Map<String, Object>> failedJobs() {
        try {
            return jdbc.query("""
                    SELECT job_run_id, tenant_id, job_name, status, started_at, error_message
                      FROM polar_sys.sys_job_runs
                     WHERE status IN ('FAILED', 'SKIPPED')
                       AND started_at >= CURRENT_TIMESTAMP - INTERVAL '24 hours'
                     ORDER BY started_at DESC LIMIT 20
                    """, (rs, i) -> {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("jobRunId", rs.getObject("job_run_id"));
                row.put("tenantId", rs.getObject("tenant_id"));
                row.put("jobName", rs.getString("job_name"));
                row.put("status", rs.getString("status"));
                row.put("startedAt", rs.getTimestamp("started_at").toInstant());
                row.put("errorMessage", rs.getString("error_message"));
                return row;
            });
        } catch (Exception ex) {
            return List.of();
        }
    }

    private long countSafe(String sql) {
        try {
            Number value = jdbc.queryForObject(sql, Number.class);
            return value == null ? 0 : value.longValue();
        } catch (Exception ex) {
            return 0;
        }
    }

    private Map<String, Object> component(String status, String detail) {
        Map<String, Object> component = new LinkedHashMap<>();
        component.put("status", status);
        component.put("detail", detail);
        return component;
    }
}
