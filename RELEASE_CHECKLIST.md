# Release Checklist — Polar HRMS 1.0.0

Pre-flight for pushing the release branch and deploying the release.
Every item is a check an operator or reviewer can perform; tick it only with the
evidence in hand. Procedure details live in [DEPLOYMENT.md](docs/DEPLOYMENT.md)
and [OPERATIONS.md](docs/OPERATIONS.md).

## 1. Repository and build gate

- [ ] Working tree is clean; the release commit is on the release branch
  (current branch: `feat/frontend-design-overhaul`) and nothing is pushed yet.
- [ ] `cd backend && mvn test` — BUILD SUCCESS, 0 failures, 0 errors, 0 skipped.
- [ ] `cd frontend && npx tsc -b` (or `npm run build`, which runs `tsc -b`)
  — exit 0.
- [ ] `cd frontend && npm run lint` — 0 warnings, 0 errors.
- [ ] `cd frontend && npm test` — all files and tests pass.
- [ ] `cd frontend && npm run build` — success; initial chunk **< 300 kB gzip**
  (record the measured size in the release evidence).
- [ ] `bash scripts/check-openapi-contract.sh` — "OpenAPI snapshot matches the
  committed contract". Any API change ships with a `docs/API_DESIGN.md`
  edit in the same commit.
- [ ] `README.md` differs from the pre-Phase-10 baseline (`096ec07`) only for
  the owner-decision 2 scope amendments, disposable-stack Playwright test
  instructions and documentation links; historical phase reports were
  consolidated into `docs/MASTER_DEVELOPMENT.md` "Historical phase record
  (consolidated)" and the archive was removed. Current gaps and closure status
  are tracked in `docs/audit/GAP_AUDIT_AND_FIX_PLAN.md`.
- [ ] No secrets, `.env` files, CSV key files, dumps or build output are staged.
- [ ] `EnvironmentTemplateGuardTest` passes: templates match code/script reads,
  list no unused variables and contain no real-looking keys or passwords.

## 2. Environment variables

The canonical templates are `.env.example` (shared backend/database values),
`backend/.env.example`, `database/.env.example` and `frontend/.env.example`.
Each variable lives in exactly one file: root `.env` holds `DB_USERNAME`,
`DB_PASSWORD`, `APP_DB_RUNTIME_USERNAME`, `APP_DB_RUNTIME_PASSWORD` and
`APP_STORAGE_ROOT`; `backend/.env` holds backend-only settings;
`database/.env` holds database-only and backup settings; `frontend/.env` holds
`VITE_*` only. Precedence is process environment, then module `.env`, then
root `.env`. If a shared variable appears in two files with different values,
startup or `check-env` fails and names only the variable. `PGPASSWORD` and
`PGUSER` are derived from `DB_PASSWORD` and `DB_USERNAME`; do not store copies.
Never commit a real `.env` file or CSV key file. Missing or invalid required
values fail startup with a message naming the variable, never its value.

Required at startup (startup fails fast when one is missing):

- [ ] `DB_URL` in `backend/.env`; `DB_USERNAME`, `DB_PASSWORD`,
  `APP_DB_RUNTIME_USERNAME=polar_runtime`, `APP_DB_RUNTIME_PASSWORD` and
  `APP_STORAGE_ROOT` in root `.env` — owner and NOBYPASSRLS runtime credentials.
- [ ] `JWT_SECRET` — at least 32 bytes of random material.
- [ ] `APP_ENCRYPTION_MASTER_KEY` — base64-encoded 32-byte key required in every profile; generate a fresh key and never reuse the compromised development key.
- [ ] `APP_PLATFORM_ADMIN_PASSWORD` — strong, not the documented placeholder.
- [ ] `CORS_ALLOWED_ORIGINS`, `FRONTEND_BASE_URL`.
- [ ] `EMAIL_VERIFICATION_REQUIRED` is dev-only: in dev it defaults to `false`
  (registration marks the admin verified and skips the verification email);
  the `prod` profile forces verification on and startup rejects `false`. Do not
  rely on the dev toggle in production.

Production profile (`SPRING_PROFILES_ACTIVE=prod` is load-bearing, SEC-005):

- [ ] `SPRING_PROFILES_ACTIVE=prod` is set; startup did not fail the
  profile/SSL/secure-cookie assertion.
- [ ] `MAIL_HOST`, `MAIL_PORT`, `MAIL_USERNAME`, `MAIL_PASSWORD`, `MAIL_FROM`
  are set and SMTP delivers a test message.
- [ ] `APP_STORAGE_ROOT` is a persistent path (not empty or under `/tmp`).
- [ ] Placeholder values are not used for `JWT_SECRET`, `DB_PASSWORD`,
  `APP_DB_RUNTIME_PASSWORD`, `APP_PLATFORM_ADMIN_PASSWORD`, `MAIL_PASSWORD`
  or `APP_ENCRYPTION_MASTER_KEY`; prod startup refuses them.
- [ ] `RATE_LIMIT_ENABLED=true`.
- [ ] `MANAGEMENT_ADDRESS` stays loopback (`127.0.0.1`) and
  `MANAGEMENT_PORT` is not published by the proxy.
- [ ] `TLS_ENABLED=false` when TLS terminates at the proxy, with
  `X-Forwarded-Proto: https` forwarded.
- [ ] Optional, recorded decisions: `SCHEDULER_ENABLED=false`,
  `AUDIT_RETENTION_DAYS=365`, `SCHEDULER_*_CRON` overrides,
  `LEAVE_ALLOW_SELF_APPROVAL=false`.
- [ ] Frontend build uses `VITE_API_BASE_URL` set to the deployed API URL; no
  secret is placed in any `VITE_*` variable.
- [ ] Database backup/restore variables are set: `PGPASSWORD` and `PGUSER`
  are derived from the shared `DB_PASSWORD` and `DB_USERNAME` (do not store
  copies), `APP_STORAGE_ROOT`, `DB_PORT`, `BACKEND_PORT`, `FRONTEND_PORT` and
  `MANAGEMENT_PORT` come from root `.env`, `PGPORT` is derived from `DB_PORT`,
  and `PGHOST`, `PGDATABASE`, `BACKUP_DIR`, `RESTORE_STORAGE_DIR` are reviewed
  (defaults in `database/.env.example`).

## 3. Database and migrations

- [ ] A baseline backup exists if the target database is not empty.
- [ ] Flyway applies all migrations V1–V146 in order on an empty PostgreSQL 17
  database; `flyway_schema_history` shows **V146** as the latest successful
  version. Verify with `SELECT version FROM flyway_schema_history WHERE success
  ORDER BY installed_rank DESC LIMIT 1;` (do not cast versions with `.1`
  suffixes to integer).
- [ ] `polar_runtime` exists, is `NOBYPASSRLS`, and the application connects
  with it (not as the owner).
- [ ] V30 baseline checks still pass: `ck_sys_job_runs_job_name` includes
  `AUDIT_RETENTION`, `ck_audit_events_action` includes `AUDIT_RETENTION_PURGE`,
  and the append-only audit trigger is present.
- [ ] Latest schema checks pass: `ck_sys_job_runs_job_name` includes all fifteen
  job types (`AUTO_ABSENT_MARKER`, `LEAVE_ACCRUAL`, `AUDIT_RETENTION`,
  `DATA_RETENTION`, `BREACH_DEADLINE_REMINDER`, `LEAVE_CARRY_FORWARD`,
  `OVERTIME_CALCULATION`, `MISSING_PUNCH_DETECTION`, `NOTIFICATION_RETRY`,
  `DOCUMENT_EXPIRY_ALERTS`, `LEAVE_ESCALATION_SCAN`, `REPORT_SCHEDULE_RUN`,
  `OFFBOARDING_GRACE_EXPIRY`, `SUBSCRIPTION_TRIAL_REMINDER`,
  `BILLING_RECONCILE`); V103 retention-policy tables, V104 breach-register
  tables, V105 employee category/establishment-type master tables, V106
  holiday-scope columns, the V107 MFA audit-action constraint, the V108
  employee-import tables, the V109 workflow-notification templates, the V110
  report/muster audit actions, V111 `sys_files` and document-file actions, V112
  subscription history, V113 retired plan features, V114 tenant offboarding and
  V115 leave sandwich rule, approval delegations and escalation-job support,
  V116 change-password audit/custom fields/roster permission, V117 onboarding
  checklist tables, V118 profile change requests, V119 letter templates and
  acknowledgement tables, V120 notification preferences, V121 custom tenant role
  unique index, V122 `ORG_LOGO` file owner type, V123 `EMPLOYEE_PHOTO` file
  owner type and `EMPLOYEE_PHOTO_UPDATED` action, V124
  `org_work_locations.ip_allowlist`, V125 holiday types and
  `att_optional_holiday_selections`, V126 `COMP_OFF_ADJUSTED` action and
  notification templates, V127 `sys_report_schedules`, `REPORT_SCHEDULE_RUN`, V128 platform export manifest/offboarding, V129 platform master audit actions, V130 subscription assignment history type, V131 platform operator roles/refresh tokens, V132 platform settings/support/compliance tables, V133 breach regulatory clocks/evidence, V134 platform IP allowlist settings, V135 platform support RLS policies, V136 `PLATFORM_MFA_OPTIONAL` audit action,
  V137 subscription trial enforcement (`tenant_subscription_requests` with RLS,
  trial reminder/expiry columns, subscription audit actions and
  `SUBSCRIPTION_TRIAL_REMINDER` job), V138 multi-tenant breach links
  (`priv_breach_incident_affected_tenants` with RLS and backfill), V139 tenant
  billing (`polar_billing` profiles/orders/payments/invoices/credit notes with
  RLS and immutable invoice/credit-note triggers, sequence and webhook-event
  tables, subscription billing columns, billing settings and audit actions)
  V140 compliance review sign-off (`compliance_review_signoffs` append-only
  with signed document and wording hash, corrected breach clocks, audit
  action) and V141 billing test-mode marking (`test_mode` on orders,
  invoices, credit notes and subscriptions, TEST document sequences/titles,
  existing CHECK values kept), V142 billing and accounting foundation (DEMO/LIVE
  books, ledger journals and accounts, deferred revenue, TDS, settlements,
  write-offs, period close, event outbox, alerts, plan price versions, audit
  action allowlist superset), V143 billing reconcile job name
  (`BILLING_RECONCILE` in the scheduled job allowlist), V144 billing audit
  actions and gateway refund key (`BILLING_PRICE_CHANGE_NOTICE`,
  `COMPLIANCE_REVIEW_SIGNED`, unique `gateway_refund_id` per tenant on credit
  notes, re-asserted job allowlist), V145 auto-pay mandates and debits
  (`billing_mandates`, `billing_autopay_debits`, feature flag
  `billing.autopay_enabled` default off, audit actions and re-asserted job
  allowlist), and V146 default employee-code prefix `POL` exist with
  RLS/constraints.
- [ ] No applied migration was edited; reversal is forward-fix only
  (expand → backfill → switch → contract).

## 4. Proxy and rate limiting (SEC-003)

- [ ] TLS terminates with a valid certificate; HTTP redirects to HTTPS.
- [ ] `/api` is proxied to the backend and `frontend/dist` is served statically.
- [ ] The proxy sets `X-Forwarded-For`, `X-Forwarded-Proto` and does not forward
  `X-Tenant-ID` / `X-Test-Tenant-Id`.
- [ ] **Single instance, or** an edge/shared per-IP limiter is configured and
  recorded before a second instance receives traffic. The application limits
  every authentication POST path (see `OPERATIONS.md` "Rate limits"): login,
  MFA challenge, forgot-password, register, reset-password, verify-email,
  resend-verification, unlock, refresh, onboarding, change-password and logout.
  Confirm the proxy preserves the real client IP and trusted-proxy settings.
- [ ] `/actuator/health` is reachable; `/actuator/prometheus` is not reachable
  from another host.

## 5. Scheduler flags (GAP-013)

- [ ] `SCHEDULER_ENABLED=false` for the initial release.
- [ ] `/actuator/health` reports `scheduledJobs` `UP` with
  `scheduler=disabled`; this is the expected state, not a fault.
- [ ] The backup → restore → verify drill has been executed in this
  environment, with row-count, schema and functional checks recorded
  (`OPERATIONS.md` "Executed drill").
- [ ] If enabling: all enablement preconditions in `OPERATIONS.md`
  "Enabling the scheduler" are satisfied, all fifteen job types in the
  "Scheduled jobs" table have been run manually for a pilot tenant, and
  monitoring alerts on `FAILED` runs and a `DOWN` health component.

## 6. Backup, restore and rollback

- [ ] `database/backup.sh` produces a compressed dump and `pg_restore --list`
  succeeds; the schedule, off-host copy, encryption and retention are
  configured.
- [ ] `database/restore.sh` into a scratch database matches the source row
  counts, Flyway version, RLS policy and trigger counts, and the application
  boots against the restored database.
- [ ] The previous backend JAR and frontend build are retained for rollback.
- [ ] Rollback path is rehearsed: redeploy the previous JAR/build; if the schema
  must be undone, restore the verified dump and repoint `DB_URL`.

## 7. Post-deploy smoke

- [ ] `/actuator/health` returns `UP`.
- [ ] Platform administrator login succeeds and the platform dashboard renders.
- [ ] Tenant registration and tenant administrator login succeed (after
  email verification in production).
- [ ] An employee can be created and appears in the directory.
- [ ] Check-in and check-out succeed; the employee dashboard and admin
  dashboard show consistent today counts.
- [ ] A leave request can be applied and approved; the balance and attendance
  sync update.
- [ ] A mutation shows a success toast; a forced 4xx shows a toast carrying the
  code and correlation id.
- [ ] `/dashboard/audit-log` shows the smoke changes.
- [ ] No 5xx in the first-hour logs; no unexpected `FAILED` job runs.

## Billing and legal review (Part A / PADM-018)

- [ ] Billing settings are confirmed by the Owner with CA-agreed GST rate, SAC
  code, supplier legal name, address, state, GSTIN and invoice prefix; a CA
  confirms the statutory invoice/payment retention period and whether
  e-invoicing (IRN) applies by turnover (not built in the app).
- [ ] Razorpay configuration: `RAZORPAY_KEY_ID` and `RAZORPAY_KEY_SECRET` are
  test-mode keys (`rzp_test_`) in the environment only, `RAZORPAY_WEBHOOK_SECRET`
  is set, the webhook URL is registered and one real Razorpay test-mode payment
  is completed end to end (otherwise record it as NOT VERIFIED). Live keys
  (`rzp_live_`) are refused outside `prod` or without the owner live switch;
  this release keeps LIVE off. Prod refuses test-mode keys and simulation.
- [ ] Tenant billing screen (`/dashboard/settings/billing`) shows plan,
  renewal date, billing profile, pay/renew/change plan, payment history and
  invoices; a locked tenant can still reach it and pay.
- [ ] Platform billing console shows payments, offline entry with TDS,
  invoices, refunds with step-up and credit note, overdue tenants, GST
  register CSV export, MRR from real paid subscriptions, and reconciliation.
- [ ] PADM-018: counsel has reviewed `docs/LEGAL_REVIEW_PACK.md`; the Owner has
  recorded the real signed review in Platform → Compliance; the audit report
  still shows PADM-018 BLOCKED until that record exists.
- [ ] Invoices and payment records remain after tenant offboarding, erasure
  and purge.
