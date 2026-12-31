# Operations

This runbook covers the production operation of Polar HRMS after the initial
release: scheduled jobs, backups and restores, monitoring, email, rate limits,
and common incidents.

## Health and metrics

- `GET /actuator/health` is public and returns `UP` or `503`.
- The `scheduledJobs` component reports `DOWN` when scheduler dispatch is
  enabled and any active tenant has no successful run inside roughly twice its
  cron window. When dispatch is disabled it reports `UP` with
  `scheduler=disabled`; this is expected before the scheduler is enabled.
- `GET /actuator/prometheus` is served by a **separate management listener** in
  production: `MANAGEMENT_PORT` (default `19090`) bound to `MANAGEMENT_ADDRESS`
  (default `127.0.0.1`). It is not reachable from another host and must not be
  published by the reverse proxy. The prod profile sets
  `app.security.metrics-public=true` so a local Prometheus agent can scrape it
  without a bearer token; this is safe only because the listener is loopback.
  If `MANAGEMENT_ADDRESS` is ever changed to a non-loopback value, put an
  authenticated proxy in front of it and set
  `app.security.metrics-public=false` in the same deployment.
- Scrape recipe (on the application host):

  ```bash
  curl -fsS http://127.0.0.1:19090/actuator/prometheus | head
  ```

  Prometheus job:

  ```yaml
  - job_name: polar-hrms
    static_configs:
      - targets: ["127.0.0.1:19090"]
  ```

- In dev and test the management endpoints share the application port and remain
  authenticated; only the prod profile applies the loopback model.
- Key counters:
  - `attendance_check_ins_total`
  - `attendance_check_outs_total`
  - `leave_requests_approved_total`
  - `leave_requests_rejected_total`
  - `scheduled_job_runs_total{job,status}`

## Scheduled jobs

Fifteen tenant job types exist (constraint `ck_sys_job_runs_job_name`, latest
updated by V145; V116–V126 add no job; paid-period reminders reuse
`SUBSCRIPTION_TRIAL_REMINDER`):

| Job | Default cron (tenant-local) | Purpose |
|-----|-----------------------------|---------|
| `AUTO_ABSENT_MARKER` | `0 15 2 * * *` | Mark overdue unmarked working days absent |
| `LEAVE_ACCRUAL` | `0 30 2 1 * *` | Post the period accrual for accrual policies |
| `AUDIT_RETENTION` | `0 0 3 * * *` | Delete the tenant's audit events older than the retention window |
| `DATA_RETENTION` | `0 30 3 * * *` | Run the configured retention purge (dry-run by default) |
| `BREACH_DEADLINE_REMINDER` | `0 0 8 * * *` | Remind security contacts of approaching breach deadlines |
| `LEAVE_CARRY_FORWARD` | `0 45 2 1 1 *` | Post year-end leave carry-forward and lapse |
| `OVERTIME_CALCULATION` | `0 10 1 * * *` | Derive overtime entries from attendance records |
| `MISSING_PUNCH_DETECTION` | `0 5 1 * * *` | Flag missing check-in/check-out days for review |
| `NOTIFICATION_RETRY` | `0 */15 * * * *` | Retry due email/notification outbox deliveries |
| `DOCUMENT_EXPIRY_ALERTS` | `0 0 7 * * *` | Notify employees and HR admins about expiring/expired document files |
| `LEAVE_ESCALATION_SCAN` | `0 */30 * * * *` | Escalate overdue leave approval stages and auto-approve configured stages |
| `OFFBOARDING_GRACE_EXPIRY` | `0 5 0 * * *` | Suspend tenants whose offboarding grace period has ended |
| `REPORT_SCHEDULE_RUN` | `0 0 * * * *` | Render due scheduled reports and enqueue email delivery |
| `SUBSCRIPTION_TRIAL_REMINDER` | `0 0 9 * * *` | Send 7/3/1-day trial reminders; skips locked tenants |
| `BILLING_RECONCILE` | `0 */15 * * * *` | Expire stale billing orders, retry billing events and reconcile captured payments |

Dispatch is disabled by default (`SCHEDULER_ENABLED=false`). Enable it only
after a verified backup and restore drill. Each run writes a `sys_job_runs` row
per tenant; a failure is terminal for that row and does not stop other tenants.

Manual trigger (tenant administrator/HR with `SCHEDULER_JOB_RUN`; the
destructive `AUDIT_RETENTION` and `DATA_RETENTION` jobs additionally require
`AUDIT_RETENTION_RUN`, granted to `TENANT_ADMIN` only):

```bash
curl -X POST https://hrms.example.com/api/v1/scheduler/jobs/AUTO_ABSENT_MARKER/run \
  -H "Authorization: Bearer <access-token>"
```

Use manual triggers for recovery or verification. The trigger writes the
`RUNNING` `sys_job_runs` row and the `SCHEDULER_JOB_TRIGGERED` audit event in
the same transaction (DB-004), so an attempt abandoned before dispatch stays
visible as `RUNNING` instead of appearing as an audit event with no run. The
runner executes against that same row and completes it.

### Audit retention (GAP-012)

`polar_audit.audit_events` is still append-only for every request path. The
retention job is the single sanctioned delete path: it sets the
transaction-local database flag `app.audit_purge = 'on'`, and the append-only
trigger permits `DELETE` only while that flag is set. The flag is cleared at
commit (`set_config(..., true)`), so it cannot leak to the next request on a
pooled connection. `UPDATE` remains forbidden for every role.

- Window: `AUDIT_RETENTION_DAYS` (default `365`). Eviction is by `occurred_at`,
  not by tenant-local date, so a tenant timezone never changes the boundary.
- `0` (or any negative value) disables the purge. The job then logs a warning
  and completes with `processedCount = 0`.
- Deletes run in batches of 5,000 rows inside one tenant transaction. Prune
  cadence is daily at 03:00 by default (`SCHEDULER_RETENTION_CRON`, on the
  application clock); a daily no-op costs one indexed range scan.
- Only the calling tenant's rows are touched. Platform-level events
  (`tenant_id IS NULL`) are not tenant data and are retained for operator
  review rather than purged by a tenant job.
- Security and workflow actions are exempt from the short purge (GAP-M10-07):
  authentication, session, MFA, role/permission, tenant lifecycle,
  subscription/offboarding, approval/workflow, privacy, retention, breach and
  audit-export actions have their own retention rules and are never deleted by
  this job. The exact exempt list is `AuditRetentionJob.EXEMPT_ACTIONS` and the
  run audit metadata records it as `exemptActions`; database security events
  that these actions reference therefore remain defensible.
- Each run writes an `AUDIT_RETENTION_PURGE` event with `purgedCount`,
  `retentionDays` and `cutoff`. The purge record itself is newer than the
  cutoff, so it is never deleted by the run that created it.
- The scheduler must be enabled for the cron, or an operator can run it on
  demand with `POST /api/v1/scheduler/jobs/AUDIT_RETENTION/run`. Check the
  latest result with `GET /api/v1/scheduler/jobs` or
  `/dashboard/operations`.

### Document file storage (GAP-M4-02)

Employee document files are stored on local disk under `APP_STORAGE_ROOT`
(empty defaults to a folder under the system temp directory in non-prod only).
The `prod` profile refuses to start when `APP_STORAGE_ROOT` is blank or points
inside the system temporary directory. Set `APP_STORAGE_ROOT` to a persistent
volume that is backed up with the database; `sys_files` rows are tenant-scoped
and RLS protected. Uploads accept PDF, PNG and JPEG only, verified by magic bytes and
declared content type, and are capped at `APP_STORAGE_MAX_BYTES` (default 5 MB).
Deleting an employee document or erasing personal data removes the stored blob
and redacts the file row.

### Tenant offboarding (GAP-M2-04)

Offboarding schedules a close date with a grace period and keeps the tenant
ACTIVE during that period, so the tenant administrator can self-export its own
data with `POST /api/v1/tenant/export`. That self-export includes employee
document file contents as Base64 and marks metadata `complete=false`,
`truncated=true` and `truncatedSections` whenever a section hits the 5,000-row
cap or a stored file is missing. The `OFFBOARDING_GRACE_EXPIRY` scheduled job
suspends the tenant when the grace period ends. The platform administrator
never receives employee, attendance, leave or document content: the platform
export (`GET /api/v1/platform/tenants/{id}/export`) and the offboarding archive
are metadata-only manifests with a schema version, row counts, ID-based
checksums, non-personal file metadata and a reference to the latest
tenant-owned self-export file. Permanent purge is disabled by default and
returns `409 PURGE_DISABLED`; enabling `OFFBOARDING_PURGE_ENABLED=true` is an
explicit operator and legal decision after verified backups.

Existing archive files stored before this change with `owner_type =
'TENANT_EXPORT'` may contain HR content. They are kept and are not reachable
from any platform route; the owner must decide whether to delete or re-store
them.

### Platform global masters and tenant status

- Global master create, update, deactivate and import actions are audited with
  the master kind, entity id and changed fields (`PLATFORM_MASTER_*`).
  Deactivation is refused with `409 MASTER_IN_USE` while tenant records still
  reference the row. Import validates the whole file before any write. The
  broadcast endpoint accepts `?dryRun=true` and writes nothing in that mode.
- Tenant status changes require a reason (stored in status history and audit
  metadata). Repeating the current status is a no-op. Offboarding keeps the
  tenant active during the grace period.

Run the job manually once before enabling the scheduler so the first large
purge happens under observation:

```bash
curl -X POST https://hrms.example.com/api/v1/scheduler/jobs/AUDIT_RETENTION/run \
  -H "Authorization: Bearer <access-token>"
```

### Job failure triage

1. Find the run row:

```sql
SELECT job_run_id, tenant_id, job_name, status, started_at, finished_at,
       processed_count, error_message
FROM polar_sys.sys_job_runs
ORDER BY started_at DESC
LIMIT 20;
```

2. Read the backend log by `job_run_id`/tenant and the job name.
3. Fix the tenant data or configuration (for example a missing attendance
   policy or invalid shift assignment).
4. Re-run manually. `AUTO_ABSENT_MARKER` is idempotent for already-marked days;
   `LEAVE_ACCRUAL` is idempotent through `last_accrual_run_at`.

Do not update terminal job-run rows; the database trigger rejects it.

## Backup

`database/backup.sh` writes a compressed custom-format database dump, verifies
it with `pg_restore --list`, and archives `APP_STORAGE_ROOT` to
`storage-<timestamp>.tar.gz` so employee document files are recoverable too.
`DB_PASSWORD` (or an explicit `PGPASSWORD`) and an existing `APP_STORAGE_ROOT`
are required. The script loads `database/.env` and root `.env` as fallback
(precedence: process environment, then `database/.env`, then root `.env`), so
it works from any subfolder. `PGPASSWORD` is derived from `DB_PASSWORD` and
`PGUSER` from `DB_USERNAME`; do not store copies in `database/.env`.

```bash
export PGHOST=db.internal
export PGPORT=5440
export PGDATABASE=polar_hrms
export BACKUP_DIR=/var/backups/polar
export APP_STORAGE_ROOT=/var/lib/polar-hrms/storage
./database/backup.sh
```

Run it at least daily, retain several generations, encrypt at rest, and copy
off host. The script does not encrypt, upload, or rotate files.

## Restore drill

`database/restore.sh` restores into a fresh database, runs a smoke query, and
restores stored files into an empty `RESTORE_STORAGE_DIR` when the storage
archive is supplied. Never point `RESTORE_STORAGE_DIR` at the live
`APP_STORAGE_ROOT`. It uses the same env loading and derived `PGUSER` /
`PGPASSWORD` rules as `backup.sh`.

```bash
export PGHOST=db.internal
export RESTORE_STORAGE_DIR=/var/restore/polar-storage
./database/restore.sh /var/backups/polar/backup-YYYYMMDD-HHMMSS.dump polar_hrms_restore /var/backups/polar/storage-YYYYMMDD-HHMMSS.tar.gz
```

The target database is dropped and recreated. Never point the target at the
live database. Verify:

```sql
SELECT count(*) FROM polar_tenant.tenant_users;
SELECT count(*) FROM polar_audit.audit_events;
SELECT version FROM flyway_schema_history WHERE success
ORDER BY installed_rank DESC LIMIT 1;
```

Record the drill date, dump name, duration, and row counts. Enable the scheduler
only after a drill passes.

### Executed drill — 2026-12-08

This transcript was produced locally against PostgreSQL 17.12 in Docker
(`postgres:17`, host port `55432`). The application ran with its normal
default profile, so Flyway applied the then-current 30 migrations before any
data was written (the current head is V145; rerun this drill on the current
schema before enabling the scheduler).

| Step | Command / check | Result |
|---|---|---|
| Schema | Application startup, `dev` profile | `Successfully applied 30 migrations… now at version v30 (0.656 s)` |
| Dataset | `POST /api/v1/auth/register` + 5 employee rows + 3 audit rows | 1 tenant user, 5 employees, 4 audit events |
| Backup | `database/backup.sh` | `backup-20261208-080531.dump`, 345,173 bytes, `pg_restore --list` passed |
| Restore | `database/restore.sh <dump> polar_hrms_restore` | target dropped/created, `pg_restore --exit-on-error` passed, 2 s |
| Smoke query | Script's built-in `tenant_users` count | 1 |
| Count parity | tenant_users / employees / audit_events | `1 / 5 / 4` in both source and restore |
| Schema parity | Flyway version; RLS policies; non-internal triggers | `30 / 30`; `36 / 36`; `7 / 7` |
| Functional check | Application booted against the **restored** database | `/actuator/health` → `UP`, Flyway `Successfully validated`, login `200`, `GET /api/v1/employees` → `200` with the restored rows |

Verification notes:

- The functional check matters more than the counts: it proves the restored
database works with the runtime role, forced RLS (the login and employee read
both passed `app.tenant_id`), the append-only triggers and the Flyway history,
not merely that rows exist.
- `max(version)` must be read as `max(version::int)`; `version` is text, so a
lexical maximum reports `9` once `30` exists.
- The drill wrote no data to a production system. The container, dump and
restored database were removed afterwards; the dump is a disposable local
artifact.

### Enabling the scheduler (GAP-013)

`SCHEDULER_ENABLED` stays `false` for the initial release. That is deliberate:
the jobs write real attendance, leave-ledger and audit rows, and the release
cannot verify an operator's backup, restore and monitoring setup for them.
While it is `false`, `/actuator/health` reports the `scheduledJobs` component as
`UP` with `scheduler=disabled`, and the dashboard's "not marked yet" figure is
still roster-derived (BE-001), so the product remains correct.

An operator flips it only after all of the following are true in **their**
environment, not from this transcript alone:

1. `database/backup.sh` runs on schedule against the production database, the
   dump is copied off host and encrypted, and the latest dump restored into a
   scratch database with the verification above.
2. The restore included the production `flyway_schema_history` at the release's
   version, and the application booted against the restored copy.
3. The operator has run each of the fifteen job types manually for one pilot
   tenant (`/dashboard/operations` or the curl above) and reviewed the
   `sys_job_runs` row plus the audit event.
4. Attendance, leave and audit data look correct for that pilot tenant after
   the run; locked periods, holidays and approved leave were skipped as
   expected.
5. Monitoring scrapes `scheduled_job_runs_total{job,status}` and alerts on
   `FAILED` or on the `scheduledJobs` health component turning `DOWN`.

Then set the environment variable and restart the API:

```bash
SCHEDULER_ENABLED=true
SCHEDULER_AUTO_ABSENT_CRON="0 15 2 * * *"              # optional override
SCHEDULER_LEAVE_ACCRUAL_CRON="0 30 2 1 * *"            # optional override
SCHEDULER_RETENTION_CRON="0 0 3 * * *"                 # optional override
SCHEDULER_DATA_RETENTION_CRON="0 30 3 * * *"           # optional override
SCHEDULER_BREACH_REMINDER_CRON="0 0 8 * * *"           # optional override
SCHEDULER_LEAVE_CARRY_FORWARD_CRON="0 45 2 1 1 *"      # optional override
SCHEDULER_OVERTIME_CALCULATION_CRON="0 10 1 * * *"     # optional override
SCHEDULER_MISSING_PUNCH_DETECTION_CRON="0 5 1 * * *"   # optional override
# NOTIFICATION_RETRY uses app.scheduler.notification-retry-cron (default every 15 minutes)
# SCHEDULER_SUBSCRIPTION_TRIAL_REMINDER_CRON defaults to "0 0 9 * * *"
```

After the restart, confirm `GET /actuator/health` no longer reports
`scheduler=disabled`, wait for the first cron window, and confirm a `COMPLETED`
row per active tenant in `polar_sys.sys_job_runs`. If a job fails, triage with
"Job failure triage" above; the failure is isolated to that tenant. Reverting is
the same switch back to `false` plus a restart — no migration or data change is
needed.

## Migration reversal

Flyway Community is forward-only: there are no `U*` undo scripts, and an
applied migration is never edited (current chain V1–V145). The policy is **expand/contract**
with a compensating migration, not a rollback.

1. **Expand** — ship additive DDL only: new tables, new nullable columns, new
   indexes. The previous application release must still run against the new
   schema, because the old JAR stays deployable during the rollout.
2. **Backfill** — populate the new columns or rows in a separate, idempotent
   step. Do not combine the backfill with the deploy that starts reading the
   new shape.
3. **Switch** — deploy the code that reads and writes the new shape. Leave the
   old column or table in place.
4. **Contract** — after at least one full release, and only with a verified
   backup, ship a migration that drops the old object.

Checklist before any destructive migration:

- [ ] The previous release no longer reads the object
- [ ] `database/backup.sh` produced a dump and the restore drill passed
- [ ] The migration ran against a restored production dump in staging
- [ ] The transcript (timings, row counts, warnings) is attached to the change
- [ ] The previous backend JAR and frontend build remain available

Large tables:

- Flyway runs each migration in a transaction. On a table large enough that a
  blocking `CREATE INDEX` build matters, create the index with
  `CREATE INDEX CONCURRENTLY` in a change window, record it, and keep the
  forward migration for new environments. V29 uses a plain `CREATE INDEX`
  because the leave-request table is currently small; an index rollback is
  simply `DROP INDEX`.
- Backfill in batches (~10k rows per statement) and make every statement
  re-runnable; a failed backfill must not require a restore.

If a committed migration must be undone, write a new compensating migration.
Restoring the last verified dump is the fallback, and it loses everything
written since that dump — see [DEPLOYMENT.md](DEPLOYMENT.md#rollback).

## Flyway checksum mismatch and schema-history repair

Flyway validates the checksum of every applied migration on startup and on
`migrate-db`. A mismatch stops the run before any pending migration executes:

```text
Validate failed: Migrations have failed validation
Migration checksum mismatch for migration version 100
```

Treat this as a deployment stop, not as something to click past. Confirm what
the database has applied and whether a failed row exists:

```sql
SELECT installed_rank, version, description, script, checksum, success, installed_on
FROM public.flyway_schema_history
WHERE version IS NOT NULL
ORDER BY installed_rank;

SELECT count(*) AS failed_history_rows
FROM public.flyway_schema_history
WHERE success = FALSE;
```

If an applied migration was corrected before release (for example this branch's
V100-V105 repairs preserving the four `AUTH_MFA_*` audit actions), the schema
must be verified before realigning the checksum. Flyway `repair` only realigns
`flyway_schema_history` (checksums, failed rows and missing rows); it does not
change schema or data and must never be used to pretend an unrun migration is
applied.

Procedure:

1. **Stop writes and take a verified backup.** Stop the backend and scheduler,
   then run the repository launcher's backup action:
   - Windows PowerShell: `.\scripts\polar-hrms-start.ps1 -Action backup-db`
   - Linux/macOS: `./scripts/polar-hrms-start.sh --action backup-db`

   The backup action verifies the dump with `pg_restore --list`. For production
   or shared environments use `database/backup.sh` as well, copy the dump off
   host, and restore it into a scratch database if the change is high risk.
   Do not continue if the dump is missing, empty or unreadable.

2. **Verify the live schema matches the corrected migration files.** Run on the
   schema-owner connection:

   ```sql
   -- Latest successful applied version and any failed entries.
   SELECT version, description, success, installed_on
   FROM public.flyway_schema_history
   WHERE success = TRUE
   ORDER BY installed_rank DESC
   LIMIT 5;

   SELECT version, description, success
   FROM public.flyway_schema_history
   WHERE version IN ('100', '101', '102', '103', '104', '105', '107', '108', '109')
   ORDER BY installed_rank;

   -- The audit-action constraint must be the corrected superset.
   SELECT pg_get_constraintdef(oid) AS audit_action_check
   FROM pg_constraint
   WHERE conrelid = 'polar_audit.audit_events'::regclass
     AND conname = 'ck_audit_events_action';
   ```

   For the V100-V105 fix, `audit_action_check` must contain all four values
   `AUTH_MFA_ENROLLED`, `AUTH_MFA_VERIFIED`, `AUTH_MFA_DISABLED` and
   `AUTH_MFA_RESET`, and all existing audit rows must satisfy the constraint.
   If the schema does not match the corrected files (for example an older
   V100-V105 is present without the MFA actions), do **not** repair over it:
   restore the verified backup or write a new forward migration.

3. **Run Flyway repair explicitly.** This is a deliberate, non-interactive
   action; it is not in the interactive menu and is not run automatically.
   - Windows PowerShell: `.\scripts\polar-hrms-start.ps1 -Action repair-db`
   - Linux/macOS: `./scripts/polar-hrms-start.sh --action repair-db`

   The launcher invokes the repository's standalone migrator through the
   backend JAR (`com.polar.hrms.platform.tools.FlywayMigrator repair` with
   `PropertiesLauncher`). It loads root `.env` and `backend/.env` and requires
   `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` and `APP_DB_RUNTIME_PASSWORD`. Inspect the
   `[flyway] Repair actions:` output; do not edit `flyway_schema_history` by
   hand.

4. **Apply pending migrations.** After repair succeeds, run the normal migration
   action and confirm every migration succeeds:
   - Windows PowerShell: `.\scripts\polar-hrms-start.ps1 -Action migrate-db`
   - Linux/macOS: `./scripts/polar-hrms-start.sh --action migrate-db`

5. **Verify history and application health.** Re-run the history query above
   and confirm `failed_history_rows = 0`, the latest successful version is the
   expected head (currently `109`), and the audit constraint still contains the
   MFA actions. Start the backend, confirm `/actuator/health` is `UP`, and check
   the application log for `Successfully validated` with no checksum warning.

A database still at V99 has no applied V100+ checksum to mismatch; after pulling
the corrected migrations, run `migrate-db` directly without repair. If a repair
fails or schema verification is inconclusive, restore the verified backup and
investigate rather than forcing the history table.

## Email

Production uses SMTP with auth and STARTTLS. Startup fails fast when
`MAIL_HOST`, `MAIL_PORT`, `MAIL_USERNAME`, `MAIL_PASSWORD`, or `MAIL_FROM` is
missing. Onboarding and verification links are one-time tokens; the raw token
is never stored, only its hash.

If SMTP is down:

- Registration and provisioning still succeed; onboarding reports
  `onboardingEmailSent=false`.
- There is no automatic retry/outbox. Fix SMTP, then deprovision and
  reprovision the employee to issue a fresh onboarding link, or use the
  password-reset flow.
- Never log or paste raw onboarding/reset links into tickets.

## Duplicate tenant user emails (PA-18)

`V79__tenant_user_email_global_unique.sql` creates a global unique index on
active tenant user emails. The `beforeMigrate.sql` callback checks for
duplicates first and fails startup with an actionable `PA-18` message instead
of a raw index error. Fresh databases are unaffected.

Find the duplicate groups on the migration/owner connection:

```sql
SELECT lower(email) AS email, count(*) AS active_accounts,
       array_agg(tenant_id ORDER BY created_at) AS tenant_ids,
       array_agg(tenant_user_id ORDER BY created_at) AS user_ids
FROM polar_tenant.tenant_users
WHERE is_deleted = FALSE
GROUP BY lower(email)
HAVING count(*) > 1;
```

Resolve every group before retrying the upgrade. Take a verified backup first.
For each group choose one account to keep and either change the email on the
other account or retire it with a soft delete
(`is_deleted = TRUE`, `is_active = FALSE`, `status = 0`, `deleted_by = <actor>`,
`deleted_at = NOW()`, `updated_at = NOW()`). Do not edit applied migrations.
After resolving, restart the application (or re-run Flyway) and confirm V79
and all later migrations complete.

## Rate limits

`RateLimitFilter` applies per-IP in-memory windows:

| Path | Limit |
|------|-------|
| `/api/v1/auth/login` | 10 requests / 60 seconds |
| `/api/v1/auth/mfa/challenge` | 10 requests / 60 seconds |
| `/api/v1/auth/forgot-password` | 5 requests / 300 seconds |
| `/api/v1/auth/register` | 3 requests / 3600 seconds |
| `/api/v1/auth/reset-password` | 5 requests / 900 seconds |
| `/api/v1/auth/verify-email` | 10 requests / 60 seconds |
| `/api/v1/auth/resend-verification` | 2 requests / 300 seconds |
| `/api/v1/auth/unlock` | 10 requests / 60 seconds |
| `/api/v1/auth/refresh` | 60 requests / 60 seconds |
| `/api/v1/auth/onboarding` | 10 requests / 60 seconds |
| `/api/v1/auth/change-password` | 5 requests / 900 seconds (route reserved for GAP-M1-03) |
| `/api/v1/auth/logout` | 30 requests / 60 seconds |

The limiter is per application instance (SEC-003). A multi-instance deployment
must add an equivalent limit at the proxy or a shared store before the second
instance receives traffic; the in-memory limiter remains a floor. The first-run
checklist in [DEPLOYMENT.md](DEPLOYMENT.md) enforces the check. Tests set
`RATE_LIMIT_ENABLED=false`; production keeps it enabled.

The key is the socket peer IP. Behind a reverse proxy, set
`RATE_LIMIT_TRUSTED_PROXIES` to the comma-separated proxy IPs; only a trusted
peer's `X-Forwarded-For` is parsed, using the right-most untrusted hop so a
caller cannot choose its bucket (PA-03). Leave it empty when clients connect
directly.

## Local demo seeding

`DEMO_SEED_ENABLED` defaults to `false`. The local start scripts set it to
`true` and require `DEMO_ADMIN_PASSWORD`; if the variable is blank, startup logs
an error and creates no demo tenant (PA-02). The seeder inserts only missing
demo attendance rows, so HR corrections and self punches survive restarts
(PA-07).

## Audit investigation

Tenant administrators and HR read `/dashboard/audit-log` (authority
`AUDIT_LOG_READ`). Platform administrators read `/dashboard/platform/audit`.
Audit rows are append-only and include `requestId`, `ipAddress`, `userAgent`,
actor type/id, action, entity, and sanitised metadata. The only deletion path
is `AUDIT_RETENTION` past `AUDIT_RETENTION_DAYS`; an investigation must export
what it needs before the window closes, because the rows are genuinely gone.

Useful queries (owner/migration role only; runtime RLS applies):

```sql
SELECT occurred_at, actor_type, actor_user_id, action, entity_type, entity_id,
       request_id, safe_metadata
FROM polar_audit.audit_events
WHERE tenant_id = :tenant_id
ORDER BY occurred_at DESC
LIMIT 100;
```

`safe_metadata` intentionally omits names, emails, phone numbers, addresses,
birth dates, salary, Aadhaar, and PAN. Do not add them to "improve" an
investigation.

## Incident checklist

- **5xx spike:** check `/actuator/health`, database connectivity, recent
  migrations, and logs by `requestId`.
- **Login failures:** check lockout/rate-limit behaviour and the
  `login_attempts` trail; confirm SMTP only if reset mail is involved.
- **Cross-tenant concern:** capture the access token's tenant, the `requestId`,
  and the relevant audit rows. Do not query tenant tables with the owner role
  unless performing a documented recovery.
- **Suspected secret exposure:** rotate `APP_PLATFORM_ADMIN_PASSWORD`, SMTP
  credentials, JWT signing material, and database passwords; invalidate
  sessions by rotating the signing key; preserve logs.
- **Restore required:** follow the restore drill into a fresh database, verify
  row counts and Flyway version, then switch `DB_URL` during a maintenance
  window.

## Logging

Logs are structured; the `requestId`/correlation id is present in the response
header and audit rows. Production emits JSON via `logback-spring.xml`. Never
log passwords, tokens, cookies, or full personal records.

## Data retention schedule (GAP-M10-04)

`polar_priv.priv_retention_policies` holds platform defaults/floors and tenant
overrides per category. Platform administrators can adjust floors via
`PUT /api/v1/platform/privacy/retention`; tenant administrators configure
periods at `/dashboard/settings/retention` or
`PUT /api/v1/tenant/settings/retention`, bounded by the platform floor.

| Category | Default floor | Default action | Notes |
| --- | --- | --- | --- |
| `EMPLOYEES` | 365 days | Anonymise | Inactive/terminated employee profiles past cutoff; ids, aggregates and statutory rows stay. |
| `ATTENDANCE` | 365 days | Delete | Attendance rows older than cutoff. |
| `LEAVE_REQUESTS` | 365 days | Delete | Leave requests older than cutoff. |
| `EMPLOYEE_DOCUMENTS` | 365 days | Delete | Document metadata older than cutoff. |
| `NOTIFICATIONS` | 90 days | Delete | In-app notifications older than cutoff. |
| `DATA_EXPORTS` | 30 days | Delete | Export artefacts past cutoff or expiry. |
| `AUDIT_EVENTS` | 365 days | Delete | Separate `AUDIT_RETENTION` job controlled by `AUDIT_RETENTION_DAYS`; security and workflow actions are exempt (`AuditRetentionJob.EXEMPT_ACTIONS`). |

`DATA_RETENTION` is scheduled at 03:30 daily when `SCHEDULER_ENABLED=true` and
is **dry-run by default** (`DATA_RETENTION_DRY_RUN=true`, owner decision 4):
it counts candidates and audits `RETENTION_PURGE_COMPLETED` with
`dryRun=true`; no rows change. Set `DATA_RETENTION_DRY_RUN=false` only after
backups are verified and legal/owner sign-off is recorded. Legal-hold
categories are skipped. Manual destructive runs require `AUDIT_RETENTION_RUN`.

## Personal-data breach response runbook (GAP-M10-05)

**Status:** operational procedure implemented in the product; named contacts
and legal sign-off are completed by the owner/DPO before go-live (see
"Approval" below).

### Roles and contacts

| Role | Responsibility | Contact placeholder |
| --- | --- | --- |
| Incident lead (Security/Platform Admin) | Declares the incident, owns containment and evidence, runs the register. | security@example.com (to be confirmed) |
| Privacy officer / DPO | Assesses personal-data impact, decides notification duties, signs off closure. | dpo@example.com (to be confirmed) |
| Tenant administrator / HR administrator | Records tenant incidents, notifies the tenant's affected persons, keeps tenant evidence. | Tenant admin contact in tenant profile |
| Engineering on-call | Technical containment, log preservation, root-cause input. | on-call rota in internal runbook |
| Legal counsel | Reviews notification text and regulator correspondence. | legal@example.com (to be confirmed) |

Tenant users with `BREACH_REGISTER_MANAGE` (seeded for `TENANT_ADMIN` and
`HR_ADMIN`) use `/dashboard/privacy/breach-incidents`. Platform administrators
use `/dashboard/platform/breach-incidents` and can see all scopes.

### Detection and recording (target: same day, before any external notice)

1. Incident lead or tenant privacy officer records the incident in the
   Breach Register: title, description, category (`CONFIDENTIALITY`,
   `INTEGRITY`, `AVAILABILITY`), severity, and actual detected time. The
   system assigns a `BR-YYYYMMDD-XXXXXX` reference and calculates deadlines.
2. Record only facts needed for response. Do not paste raw personal data,
   credentials or secrets into the description.
3. The register audits `BREACH_INCIDENT_RECORDED` and notifies tenant
   security contacts (`TENANT_ADMIN`, `HR_ADMIN`) with template
   `BREACH_INCIDENT_RECORDED`.
4. Move the status to `ASSESSED` after the initial triage; record root cause
   and remediation notes when known.

### Containment and evidence preservation

1. Revoke compromised credentials, links, tokens and sessions; isolate
   affected hosts; preserve logs before cleanup.
2. Take a snapshot/copy of audit events, access logs, notification outbox and
   relevant database rows. Store evidence access-restricted with a hash and
   chain-of-custody note.
3. Mark the incident `CONTAINED` when spread is stopped. Keep the incident
   open until notification decisions and remediation are complete.

### Assessment and notification timelines

Deadlines are configurable (`BREACH_BOARD_NOTIFICATION_HOURS`, default 0
meaning without delay; `BREACH_DETAILED_REPORT_DAYS`, default 3;
`BREACH_CERT_IN_HOURS`, default 6; `BREACH_DPDP_DETAILED_HOURS`, default 72)
and displayed on each incident.
These defaults are operational settings, not legal advice; the DPO/legal
counsel confirm the applicable DPDP requirements and update environment
variables if needed.

1. Assess likelihood and nature of harm to Data Principals; document the
   decision and rationale.
2. If notification is required, notify affected Data Principals without
   undue delay, in clear language, with the breach details, likely impact,
   mitigation steps and contact point.
3. Intimate the Data Protection Board within the configured board deadline,
   including nature, extent, timing and likely impact, mitigation, and the
   report of the DPO or person responsible.
4. Submit the detailed report within the configured detailed report deadline.
5. Record notification by moving the incident to `NOTIFIED` and selecting
   `boardNotified` and/or `affectedNotified`. The system sets timestamps and
   audits `BREACH_INCIDENT_NOTIFIED`; affected-person and Board templates are
   listed below.

### Notification templates

- **Affected Data Principal:** "We detected a personal-data breach affecting
  [data categories] on [date]. What happened: [facts]. What we are doing:
  [containment/remediation]. What you can do: [steps]. Contact: [DPO
  contact]."
- **Data Protection Board intimation:** "Organisation, breach reference,
  date/time of detection, nature and extent of breach, data categories and
  approximate number of Data Principals affected, likely impact, mitigation
  taken, DPO contact, proposed remediation and timelines."
- **Internal security contact (system-generated):** template codes
  `BREACH_INCIDENT_RECORDED`, `BREACH_INCIDENT_NOTIFIED`,
  `BREACH_INCIDENT_CLOSED`, `BREACH_DEADLINE_REMINDER` (in-app inbox).

### Deadline reminders

`BREACH_DEADLINE_REMINDER` runs daily at 08:00 when `SCHEDULER_ENABLED=true`.
For open tenant incidents whose board notification deadline is within 24
hours and not yet notified, it sends one `BREACH_DEADLINE_REMINDER`
in-app notification to security contacts and audits
`BREACH_DEADLINE_REMINDER_SENT`. Repeated runs within 20 hours do not send
duplicates. Platform incidents are monitored directly on the platform
register page (overdue flag).

### Closure and post-incident review

1. Verify remediation, evidence retention and any required notifications.
2. Move the incident to `CLOSED`; the system audits
   `BREACH_INCIDENT_CLOSED` and notifies tenant security contacts.
3. Complete a post-incident review within 10 working days: timeline,
   root cause, control gaps, corrective actions with owners/dates, and
   lessons learned. Store the review with the incident evidence.
4. Update this runbook and perform a tabletop exercise at least annually
   (record date, participants, scenario and actions in the evidence log).

### Approval

Technical controls and this runbook are implemented. Owner/DPO/legal review
and sign-off remain required before production reliance; record the signed
version, reviewer names, date and any changes to the contact table or
statutory timelines.


### Platform operator security (PADM-002 to PADM-005)

- **Named roles:** `OWNER`, `BILLING`, `COMPLIANCE`, `SUPPORT` (read-only)
  and `AUDITOR`. The seeded platform account is `OWNER`. The server enforces
  the role-by-endpoint matrix from the platform audit report §5.3 in
  `PlatformAuthorizationFilter`; UI hiding is only a convenience.
- **Mandatory MFA:** with `APP_PLATFORM_MFA_REQUIRED=true` (default), a
  platform operator with a correct password but no confirmed TOTP factor
  receives only a pending token that can call `/api/v1/auth/mfa/*`; the UI
  sends the operator straight to `/mfa-setup` (QR code, manual key, code
  confirmation, recovery codes). Platform APIs return `403 MFA_REQUIRED`
  until enrollment is confirmed. Confirming the code returns the full platform
  session and refresh cookie. Disabling MFA for a platform account requires a
  fresh TOTP/recovery code plus a step-up token and revokes platform refresh
  sessions. When `APP_PLATFORM_MFA_REQUIRED=false` (platform operators only;
  tenant MFA is unchanged), no forced enrollment occurs, login gives the full
  role and refresh cookie, enrolled operators are still challenged, and
  step-up asks for the account password when the operator has no MFA. Startup
  logs a warning and writes a `PLATFORM_MFA_OPTIONAL` platform audit event.
  Step-up tokens still expire after 5 minutes.
- **Sessions:** platform login and MFA challenge set an `HttpOnly`,
  `SameSite=Strict` `polar_refresh_token` cookie scoped to `/api/v1/auth` (Secure in
  production). `POST /api/v1/auth/refresh` rotates it. Replaying a rotated,
  revoked or logged-out token revokes every platform session for that operator
  and audits `AUTH_REFRESH_REUSED`. Operators can list and revoke sessions at
  `/api/v1/auth/sessions`.
- **Step-up:** destructive actions (tenant suspend/activate/offboard,
  offboarding archive/purge, subscription assign/change, global master
  write/broadcast/deactivate/import, operator-user mutations) require an
  `X-Step-Up-Token` header issued by `POST /api/v1/auth/step-up` after a fresh
  TOTP or recovery code. Tokens expire after 5 minutes.
- **Password bootstrap:** `APP_PLATFORM_ADMIN_PASSWORD` and
  `APP_PLATFORM_ADMIN_EMAIL` initialize the seeded account only while the
  migration placeholder is present. After an in-app password change,
  restarts ignore the environment password. For an explicit emergency reset,
  set `APP_PLATFORM_ADMIN_FORCE_SYNC=true` for one restart, then remove it;
  record the action in the owner change log. Self-service password change
  (`POST /api/v1/auth/change-password`) requires the current password, revokes
  all platform refresh sessions, issues one fresh session, audits
  `AUTH_PASSWORD_CHANGED` and sends a best-effort notice.
- **Break-glass recovery:** if the only Owner loses their authenticator or is
  locked out, a second Owner signs in and calls
  `POST /api/v1/platform/operator-users/{id}/reset-mfa` (or `unlock` /
  `reset-password`) with step-up. The affected operator is signed out and must
  enroll MFA again at next login. If no second Owner can sign in, the
  environment force-sync flag above is the documented emergency path; it is
  not enabled by default and is never a normal rotation method.
- **Operator management:** `GET/POST /api/v1/platform/operator-users`,
  `PATCH /{id}` (role/display name), and `POST /{id}/disable|enable|reset-password|reset-mfa|unlock`.
  The last active Owner cannot be demoted or disabled; an operator cannot
  disable or reset their own account through these endpoints.
- **Migration:** V131 adds `sys_platform_users.role`, the
  `sys_platform_refresh_tokens` table and the new audit actions while keeping
  every V129 audit action.


### Platform settings, support tools and compliance clocks (PADM-007, 018, 023)

- **Platform settings:** `GET/PUT /api/v1/platform/settings` reads and updates
  allow-listed keys in `polar_sys.sys_app_settings`. Owner role plus step-up
  is required to write. Writes audit `PLATFORM_SETTINGS_UPDATED` with before
  and after values. SMTP and JWT secrets stay environment-only and are
  returned only as `CONFIGURED` / `NOT_CONFIGURED`. `registration.open=false`
  rejects new tenant self-registration with `403 REGISTRATION_CLOSED`.
- **Announcements, contact log and support requests:** platform Owner and
  Support roles can draft/schedule/send announcements, log tenant contacts
  and manage support requests. Tenant users can read announcements delivered
  to them and create/list their own support requests. These screens carry a
  personal-data warning: never enter employee, attendance, leave or document
  content. Delivery, contact and support actions are audited. No support
  impersonation or tenant data access exists (D7).
- **Compliance clocks and legal review (BLOCKED pending legal sign-off):**
  `compliance.breach_board_notification_hours`,
  `compliance.breach_detailed_report_days`,
  `compliance.log_retention_years` and `compliance.clock_source` are
  configurable platform settings. Defaults are internal starting points
  pending legal review, with source `INTERNAL_DEFAULT_PENDING_LEGAL_REVIEW`.
  Applicable duties referenced by the platform audit report: CERT-In
  Directions (28 April 2022) 6-hour incident reporting and rolling 180-day
  log retention in India; DPDP Act 2023 / DPDP Rules 2025 Rule 7 breach
  intimation (Rules 3, 5–16, 22, 23 in force 13 May 2027 per Gazette
  G.S.R. 846(E), Rule 1(4)). Product wording and retention floors must not
  be treated as legal advice; counsel must confirm applicability and record a
  signed decision before production reliance. Audit retention default is
  365 days (`AUDIT_RETENTION_DAYS`). CERT-In's rolling 180-day log duty is a
  minimum, not a shorter deletion target: positive values below 180 days are
  rejected, 0 disables the purge, and exempt security/workflow actions stay.
- **Independent regulatory clocks and evidence (V133):** each breach incident
  stores CERT-In 6-hour due/reported timestamps (`BREACH_CERT_IN_HOURS`), DPDP
  initial intimation, DPDP 72-hour detailed-report due/reported timestamps
  (`BREACH_DPDP_DETAILED_HOURS`), and affected-person notification separately.
  The breach reminder job escalates at 24 h, 6 h and overdue, and records the
  escalation level. `GET /api/v1/platform/privacy/breach-incidents/{id}/evidence`
  and the tenant equivalent return a JSON evidence pack (timeline, clocks,
  notifications, root cause, remediation, legal notice) and audit
  `BREACH_EVIDENCE_EXPORTED`. Company-specific escalation owners/channels must
  be configured outside the product; legal sign-off stays pending.
- **Optional platform IP allowlist (PADM-005, V134):**
  `security.ip_allowlist_enabled` is off by default. When enabled,
  `security.ip_allowlist` accepts comma-separated exact IPs or CIDR ranges
  (for example `203.0.113.10,10.0.0.0/8`). Blocked operator calls return
  `403 IP_NOT_ALLOWED`. An enabled allowlist with an empty or invalid list, or
  a settings lookup failure, allows access and logs a warning to avoid locking
  every operator out. Configure the real operator egress IP before enabling it.
- **Health and operations:** `GET /api/v1/platform/health` (and
  `/platform/operations`) returns metadata-only component status (database,
  migration head, scheduler, mail configuration, mail outbox counts, storage
  metadata, backup evidence and app version) plus failed/skipped job runs in
  the last 24 hours. No tenant HR content is returned. Tenant roles receive
  `403`.

## Billing operations (Part A)

- **Payment modes:** with no Razorpay keys and simulation off (the default),
  the tenant billing screen says that gateway keys are missing and offers
  offline bank transfer only. Razorpay TEST keys (`rzp_test_...`) enable
  Checkout without `billing.settings_confirmed` or CA/supplier details; those
  orders and documents are marked TEST and stay out of real invoice serials,
  MRR and the GST register. `rzp_live_` keys are refused outside `prod` or
  without the owner live switch (`app.billing.live-enabled=true`); in `prod`
  they are accepted only after LIVE mode, confirmed real supplier settings with
  dummy values removed and the owner switch are set. This release keeps LIVE
  off. The prod profile refuses TEST keys and simulated payments. Simulation is allowed only
  when `BILLING_SIMULATION_ENABLED=true` with `BILLING_SIMULATED_SECRET` set,
  and is refused under prod.
- **Missed webhooks:** use **Reconcile missed payments** in Platform → Billing
  (`POST /api/v1/platform/billing/reconcile`) or open a pending Razorpay order
  in the console. Reconciliation calls the gateway API and activates captured
  orders once. Checkout verification (`/orders/{id}/verify`) also activates
  without a webhook.
- **Webhook events:** `POST /api/v1/billing/webhooks/razorpay` verifies the raw
  body HMAC signature over `RAZORPAY_WEBHOOK_SECRET`, requires no login, and
  uses `order.paid` and `payment.captured` to activate an order once,
  `payment.failed` for a failure audit, and `refund.*` (for example
  `refund.processed`) to sync dashboard refunds into idempotent credit notes by
  gateway refund id; all other events are recorded and ignored. A webhook whose
  book mode does not match the order or current billing mode returns
  `400 WEBHOOK_MODE_REJECTED` and raises `WEBHOOK_MODE_MISMATCH`. Duplicate event
  ids and out-of-order events are acknowledged and recorded.
- **Local webhook testing (cloudflared, Windows PowerShell):** use only a
  disposable local stack with Razorpay TEST keys in `backend/.env`
  (  `RAZORPAY_KEY_ID`, `RAZORPAY_KEY_SECRET`, `RAZORPAY_WEBHOOK_SECRET`) and the
  backend running at `http://localhost:18080` (adjust the port if different).
  The templates are `.env.example` (shared backend/database values),
  `backend/.env.example`, `database/.env.example` and
  `frontend/.env.example`. Each variable lives in exactly one file;
  process environment values beat module files, and module files beat root
  `.env`. `PGPASSWORD` and `PGUSER` are derived, not stored.
  1. Install `cloudflared` and open a new PowerShell window.
  2. Start a quick tunnel to the local backend:
     ```powershell
     cloudflared tunnel --url http://localhost:18080
     ```
     Copy the `https://<random>.trycloudflare.com` URL printed in the output.
  3. In Razorpay Dashboard → Settings → Webhooks (Test Mode), add the webhook
     URL `https://<random>.trycloudflare.com/api/v1/billing/webhooks/razorpay`
     and set the secret to the same value as `RAZORPAY_WEBHOOK_SECRET` in your
     untracked env file. Never print, log or commit the secret.
  4. Subscribe to the events `order.paid`, `payment.captured` and
     `payment.failed`.
  5. Complete a test payment with Razorpay Checkout test card details; check
     the webhook responses in the Razorpay dashboard and the backend logs.
     If no webhook arrives, use **Reconcile missed payments** or checkout
     verification.
  6. **Stop the tunnel:** press `Ctrl+C` in the PowerShell window and close it
     when the test is done. The public `trycloudflare.com` URL stops working
     and must not be left open; a new run gives a new URL.
- **Offline bank transfer:** Owner/Billing records tenant, plan, cycle, bank
  reference, payment date, amount received and TDS (step-up required). The
  server sets invoice total = net received + TDS.
- **Refunds:** Owner/Billing only with step-up and a reason; partial or full
  refunds update the payment and issue an immutable credit note (serial `CRN`).
- **GST register:** export CSV from Platform → Billing (invoices and credit
  notes) for the CA; confirm the statutory retention period with the CA.
- **Lifecycle:** after `currentPeriodEnd` (IST) a paid subscription evaluates as
  `PAST_DUE` with 7 days' grace, then requests return `403
  SUBSCRIPTION_REQUIRED`. Billing stays reachable while locked so the tenant
  can renew. Reminders at 7/3/1 days are sent by the existing
  `SUBSCRIPTION_TRIAL_REMINDER` job (`SUBSCRIPTION_PAYMENT_REMINDER_{n}`).
  Scheduled downgrades apply on the first request at or after the effective
  date. Offboarding, erasure and purge keep invoices and payment records.
- **MRR:** Platform → Billing summary uses real paid ACTIVE subscriptions
  (monthly price, or annual price / 12); trials and free plans contribute zero.
- **DEMO and LIVE books:** `billing.mode` (`DEMO` default, `LIVE` refused until the
  owner switch and all real legal fields are set) keeps DEMO and LIVE orders,
  payments, invoices, credit notes and ledger journals in separate books. DEMO
  documents and exports say `DEMO - NOT A TAX INVOICE`. Do not mix books in one
  export or report.
- **In-app ledger:** the double-entry ledger is the system of record. Use
  Platform → Billing → **Export ledger CSV** for the accountant. Issued invoices
  are never rewritten: refunds create credit notes and reversing journals.
  Revenue recognition, period close, settlement import, write-offs and backfill
  are in `PlatformBillingController` (`/platform/billing/ledger/*`,
  `/settlements`, `/write-offs`) and require step-up where marked.
- **Billing event queue:** money events are written to the outbox and retried
  with backoff. `BILLING_RECONCILE` runs every 15 minutes. Failed or dead events
  appear in Platform → Billing → **Event queue**; after fixing the cause, enter
  the step-up code and use **Replay event**. **Process due events** runs the
  queue on demand.
- **Billing alerts:** open alerts (failed webhook bursts, dead events, reconcile
  mismatch, job failure) appear in Platform → Billing → **Billing alerts**.
  Acknowledge with step-up after triage. Alerts do not replace the operational
  dashboards or job-run evidence.
- **GST returns and e-invoicing:** Platform → Billing exports the GST register,
  GSTR-1 summary and GSTR-3B summary as CSVs marked DEMO where applicable. The
  e-invoicing provider is a disabled extension point; no IRN is generated.
  Confirm applicability, retention and filing with the CA before LIVE.
- **Backup and retention for billing and ledger:** include the billing, ledger,
  audit and outbox schemas in every scheduled `database/backup.sh` dump and
  restore drill. Keep invoices, credit notes, payments, journals and audit
  evidence for the statutory period confirmed by the CA; do not delete or
  rewrite them through offboarding or retention purge. Retain backups and
  restore evidence for the same period. Re-run the migration and restore drill
  before any LIVE switch.

## Legal review sign-off (PADM-018)

- `docs/LEGAL_REVIEW_PACK.md` lists the CERT-In and DPDP duties checked against
  official sources on 2026-12-28, the corrected clocks (board notification
  without delay, detailed report within 72 hours, CERT-In 6 hours), breach
  notice templates, retention periods and open questions for counsel.
- The Owner records the real signed review in Platform → Compliance → Legal
  review sign-off (reviewer, organisation, date, version, signed document,
  step-up). Records are append-only and audited (`COMPLIANCE_REVIEW_SIGNED`);
  changing the legal-notice wording or breach-clock settings returns the
  status to pending review. PADM-018 stays BLOCKED until then.
