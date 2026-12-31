# Changelog

All notable changes to Polar HRMS are recorded here.

The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

- **Billing security and Razorpay test mode (V141):** simulated payments are off by default and require `BILLING_SIMULATION_ENABLED=true` with an explicit secret; the default simulated secret is removed; startup refuses simulation and `rzp_live_` keys in `prod`; `rzp_test_` keys enable Checkout without confirmed settings and mark orders/documents TEST, outside real serials, MRR and the GST register; webhook events limited to `order.paid`, `payment.captured` and `payment.failed`.

### Added

- **Tenant billing (Part A, V139–V140):** prepaid monthly/annual billing with
  Razorpay Checkout (TEST keys from environment only; signed simulated flow
  when live payments are disabled), server-calculated integer paise amounts,
  billing profile per tenant, orders, payments, immutable GST invoices (Rule 46
  particulars, CGST+SGST or IGST, gapless 16-character FY serials, PDF), credit
  notes, HMAC-SHA256 webhooks with event de-duplication, out-of-order tolerance
  and reconciliation, offline bank transfer entry with TDS, refunds with
  step-up, GST register CSV, overdue tenants and MRR from real paid
  subscriptions. Upgrades are pro-rated and immediate; downgrades apply at
  period end; paid periods move to `PAST_DUE` with 7 days' grace then lock via
  `SUBSCRIPTION_REQUIRED`, computed on request. Adds tenant
  `/dashboard/settings/billing` and expands the platform Billing console. Live
  Razorpay test-mode payment stays NOT VERIFIED until test keys are present;
  e-invoicing (IRN) is not built; CA confirmations are pending.
- **Legal review pack and Owner sign-off (PADM-018, V140):** re-checked CERT-In
  Directions and DPDP Rules 2025 against official sources with citations;
  corrected breach clocks to board notification without delay (0 h) and
  detailed report within 72 hours from detectedAt; added
  `docs/LEGAL_REVIEW_PACK.md` (duties, implementation evidence, notice
  templates, retention periods, open questions, blank sign-off block) and an
  Owner-only, append-only, audited legal review sign-off record in Platform →
  Compliance (uploaded signed document, wording/clock hash; later wording or
  clock changes return it to pending review). PADM-018 remains BLOCKED pending
  a real signed review.

- **Platform visual regression baselines (PADM-013):** adds deterministic
  Playwright screenshot baselines for the platform dashboard, tenants, audit and
  breach register at 1440 px. Platform API responses are fixed fixtures; the
  sidebar clock and dashboard "As of" timestamp are masked/fixed so runs do not
  depend on live data or time.
- **Breach register affected tenants (PADM-017, V138):** breach incidents now
  link one or more affected tenants through
  `priv_breach_incident_affected_tenants` with RLS, replacing the single
  `affected_tenant_id` column (existing values are backfilled). The API uses
  `affectedTenantIds`; platform incidents accept zero or more validated tenant
  ids, tenant incidents may list only their own tenant, and the platform form
  takes a comma-separated list and displays every linked tenant.
- **Global master broadcast coverage (PADM-020):** adds
  `GET /api/v1/platform/masters/broadcast-capabilities` listing all global
  master kinds, the supported flags and the reason live-reference masters have
  no per-tenant copy. Unsupported broadcast calls return `400 VALIDATION_ERROR`
  with that reason; the Global Masters page shows the same coverage list.
- **Tenant announcements screen (PADM-023):** adds `/dashboard/announcements`
  with a My Workspace sidebar link. Tenant users see only platform
  announcements sent to their organization, in DD-MM-YYYY HH:mm IST format,
  with loading, empty and error states.
- **Subscription trial enforcement and plan requests (Task 2, V137):** trial
  expiry is enforced on every request in `Asia/Kolkata`, with a central
  `403 SUBSCRIPTION_REQUIRED` filter that keeps only login, logout, account
  security, notifications, announcements, plan viewing/requesting, profile and
  privacy rights available while locked. Tenant admins choose a paid plan and
  send a request; platform Owner/Billing approve or reject after step-up, and
  approval activates the paid plan for 30 days without any payment gateway.
  Adds the days-remaining banner, the locked screen, 7/3/1-day email
  reminders, scheduled-report skipping for locked tenants, audit events, and
  the `tenant_subscription_requests` table with RLS. Existing expired trials
  receive a 14-day notice and the demo tenant becomes `ACTIVE`.

- **Sidebar navigation and RBAC hardening (Sidebar Audit):** the sidebar now
  groups links into Workspace, People, Shifts, Approvals, Time & Attendance,
  Organization, Compliance, Settings, System & Logs and Platform; uses the
  256 px expanded / 80 px collapsed width tokens; shows the tenant name, an
  approved date format and permission-derived pending approval badges for
  admins and managers; refreshes badge counts after every approval action;
  remembers the open group and scrolls the active link into view; and adds
  visible focus rings, a polite live count announcement, reduced-motion
  handling, sticky group headers and measured-height collapsed flyouts with
  Tab containment. Navigation items and routes now require explicit gates:
  Privacy Notice and Erasure Requests are tenant-only, Erasure Requests lets
  employees submit their own request while approval controls stay with
  `PRIVACY_ERASURE_MANAGE`, setup screens require write permissions, and
  `/dashboard/settings/security` is guarded by `MFA_MANAGE` or
  `PLATFORM_ADMIN`.

- **Leave sandwich rule, approval delegation, approved-leave cancellation and
  escalation job (GAP-M6-02, GAP-M6-04, GAP-M6-05, GAP-M6-06):** V115 adds
  `sandwich_rule_enabled` to leave policies (off-days and holidays between leave
  dates count toward duration and `ON_LEAVE` attendance), time-boxed approval
  delegations with RLS, `ESCALATED` approval actions, `LEAVE_ESCALATION_SCAN`
  scheduler job (scheduler remains off by default; manual run supported,
  auto-approves configured stages and finalizes the ledger/attendance), and
  `POST /leave/requests/{id}/cancel-approved` (atomic refund, attendance
  reversal, audit and notification). New templates `LEAVE_ESCALATED`,
  `LEAVE_APPROVED_CANCELLED`, `DELEGATION_CREATED` and `DELEGATION_REVOKED`.
- **Production storage root guard, stored-file backup/restore and complete
  tenant export:** the `prod` profile now fails fast when `APP_STORAGE_ROOT` is
  blank or inside the system temp directory. `database/backup.sh` archives
  `APP_STORAGE_ROOT` alongside the database dump and `database/restore.sh`
  restores it into an empty `RESTORE_STORAGE_DIR`; `DatabaseRecoveryIT` proves a
  real restore of database and stored files. Tenant export includes employee
  document contents as Base64 and sets `complete`/`truncated`/
  `truncatedSections` when a row cap or missing file makes it partial.

### Fixed

- **Bulk employee import hardening (GAP-M4-01 follow-up):** commit imports
  check the whole valid batch against the `MAX_EMPLOYEES` plan limit before
  writing rows, so an over-limit file returns `409 PLAN_LIMIT_REACHED`, marks
  the job `FAILED` and creates no partial employees. CSV error report cells
  are neutralised against formula injection. XLSX parsing now rejects
  malformed archives, too many rows/columns and zip bombs (64 entries, 6 MB per
  entry, 10 MB total uncompressed) with `400 VALIDATION_ERROR`; multipart
  limits are configured at 6 MB so the 5 MB parser limit returns the normal
  error envelope.
- **Restore MFA audit actions in audit constraint (GAP-M1-01 follow-up):**
  V107 rebuilds `ck_audit_events_action` with the four `AUTH_MFA_*` actions that
  V105's whitelist rebuild accidentally omitted, so MFA enrolment/verification/
  disable/reset audit writes succeed again (`MfaLoginIT` passes).
- **Preserve V99 MFA audit actions across V100-V105 migrations (GAP-M1-01
  follow-up):** V100-V105 rebuilt `ck_audit_events_action` without
  `AUTH_MFA_ENROLLED`, `AUTH_MFA_VERIFIED`, `AUTH_MFA_DISABLED` and
  `AUTH_MFA_RESET`, so upgrading a V99 database with existing MFA audit rows
  failed at V100 with SQLSTATE `23514`. Each V100-V105 allowlist now preserves
  its predecessor's values plus that migration's new actions; V107 and V108 are
  unchanged. Added `AuditActionUpgradeIT` (all V99 audit rows survive to V108
  and a new MFA audit row inserts) and `MigrationConstraintGuardTest`
  (migration allowlist superset guard plus application audit-action coverage),
  documented checksum mismatch detection/repair in `docs/OPERATIONS.md`, and
  exposed the explicit standalone `repair-db` action in the launchers.

### Documentation

- **Release, operations and roadmap docs aligned to current schema (GAP-M12-05):**
  release checklist, operations runbook, roadmap and development docs aligned
  to the migration head, all nine scheduled job types, all rate-limited auth
  endpoints and current deferral/source-of-truth links. Follow-up corrected
  stale V83/V106 migration references in `DEPLOYMENT.md`, `ARCHITECTURE.md`,
  `MASTER_ROADMAP.md` and `MASTER_DEVELOPMENT.md`; true historical drill and
  phase notes are retained.
- **README §16 endpoint deviation table (GAP-M11-05):** `docs/API_DESIGN.md`
  now accounts for every README §16 path, including the unimplemented
  `/tenant/settings` proposal, shift-assignment routes and path-variable
  naming; the OpenAPI contract script references the table.

### Added

- **Employee document files and expiry alerts (GAP-M4-02):** V111 adds
  tenant-scoped `polar_sys.sys_files` (RLS forced), audit actions
  `EMPLOYEE_DOCUMENT_FILE_UPLOADED`/`EMPLOYEE_DOCUMENT_FILE_DELETED`,
  `DOCUMENT_EXPIRING`/`DOCUMENT_EXPIRED` notification templates and the
  `DOCUMENT_EXPIRY_ALERTS` job. `POST/GET/DELETE
  /api/v1/employees/{employeeId}/documents/{documentId}/file` validate PDF/PNG/
  JPEG magic bytes and declared type, cap files at 5 MB, store under generated
  tenant-scoped keys, enforce the same read scope as document metadata and audit
  uploads/deletes without file names. Personal-data export now includes file
  metadata and erasure removes file blobs and redacts file records. UI document
  list adds upload, replace, download and remove controls.
- **Platform plan changes, feature retirement and tenant offboarding
  (GAP-M2-02, GAP-M2-03, GAP-M2-04):** V112 adds tenant subscription history;
  `POST /api/v1/platform/tenants/{id}/subscription/change` and
  `GET .../subscription/history` let the platform administrator change a plan
  immediately with a live-usage downgrade guard (`409 PLAN_DOWNGRADE_BLOCKED`),
  history row, audit events and tenant notification. V113 retires the
  unimplemented `API_ACCESS`, `API_CALLS_PER_MONTH` and `ADVANCED_REPORTS`
  features so plans and subscriptions no longer advertise them; usage meters
  stay in sync with active plan features. V114 adds tenant offboarding:
  `POST /api/v1/platform/tenants/{id}/offboard`, `GET .../offboarding`,
  `POST .../offboarding/archive`, `POST .../offboarding/purge`,
  `GET /api/v1/platform/tenants/{id}/export` and tenant `POST
  /api/v1/tenant/export`; offboarding suspends the tenant, exports only its own
  row-capped data, archives after the grace period and keeps permanent purge
  disabled by default (`OFFBOARDING_PURGE_ENABLED=false`).
- **Audit retention exemption (GAP-M10-07):** the 365-day default stays, but
  security and workflow actions (authentication, tenant lifecycle, roles,
  approvals, privacy, retention, breach) are exempt from the short purge.
- **Standard reports hub and safe exports (GAP-M9-01, GAP-M9-02):** V110 adds
  `ix_att_records_tenant_employee_date` and audit actions `REPORT_VIEWED`,
  `REPORT_EXPORTED`, `ATTENDANCE_MUSTER_EXPORTED` and `AUDIT_EXPORTED`.
  `GET /api/v1/reports` lists permission-filtered standard reports;
  `GET /api/v1/reports/{code}` and `/reports/{code}/export` serve HEADCOUNT,
  JOINING_LEAVING, ATTENDANCE_REGISTER, LEAVE_UTILISATION, OVERTIME,
  REGULARIZATION, SHIFT_ROSTER, DOCUMENT_EXPIRY and AUDIT with manager team
  scope, tenant isolation, a 366-day range cap and CSV/XLSX export. A shared
  `ExportService` caps rows, sanitises filenames and neutralises spreadsheet
  formulas; audit export reuses it and the audit page adds an Export CSV
  button. UI route `/dashboard/reports`.
- **Monthly muster roll and shift auto-end (GAP-M5-02, GAP-M7-03):** employee
  termination/inactive status ends active and future shift assignments and
  rotations effective on the status date with history reason metadata.
  `GET /api/v1/attendance/muster` and `/muster/export` return the monthly
  attendance grid and CSV/XLSX export for tenant or team scope; UI route
  `/dashboard/attendance/muster`.
- **Workflow notification coverage (GAP-M8-01):** V109 adds IN_APP and EMAIL
  platform templates for overtime submit/approve/reject, missing-punch
  detected/resolved, shift assignment/end, rotation start/end and leave
  encashment create/approve/reject. Overtime/attendance/shift/rotation/
  encashment services and the overtime/missing-punch jobs now emit
  in-app + outbox notifications in the business transaction with existing
  dedupe keys, role-based recipients and module deep links; the notifications
  page labels the new template families.
- **Bulk employee import and bulk update (GAP-M4-01):** V108 adds
  `polar_emp.emp_import_jobs` and `polar_emp.emp_import_row_errors` with
  tenant-scoped RLS. `GET /api/v1/employees/import/template` downloads a CSV
  or XLSX template; `POST /api/v1/employees/import` validates or commits a
  file (up to 2,000 rows) with per-row errors for duplicates, bad emails,
  mobiles, dates, unknown or cross-tenant references; `GET
  /api/v1/employees/import/{jobId}` returns the job and `GET .../errors`
  downloads the CSV error report. `POST /api/v1/employees/bulk-update` updates
  department, reporting manager, work location, employee category or shift
  for up to 200 employees. Import writes `EMPLOYEE_IMPORT_STARTED/COMPLETED`
  audits and an `EMPLOYEE_IMPORT_COMPLETED` HR/admin notification; bulk update
  writes `EMPLOYEE_BULK_UPDATED`. New `/dashboard/employees/import` page and
  employee-list bulk action.
- **Holiday calendar scope by branch/state/establishment (GAP-M3-04):**
  V106 adds branch, state and establishment-type scope to `att_holidays`
  with scoped uniqueness and RLS; one resolver enforces location > branch >
  state/establishment > global precedence across attendance/leave
  calculations, auto-absent and overtime jobs; holiday API/UI expose and
  filter by scope.
- **Labour-code configuration and leave policy criteria (GAP-M6-10, GAP-M6-01):**
  V105 adds tenant employee-category and establishment-type masters with
  seeded defaults and RLS, branch establishment/working-condition/exemption
  fields, employee category assignment, master CRUD APIs/UI
  (`/dashboard/settings/labour-code`), and leave-policy applicable category,
  establishment-type and state criteria with specificity-ordered resolution.
- **Personal-data breach register and runbook (GAP-M10-05):** V104 adds
  `priv_breach_incidents` with tenant/platform RLS,
  `BREACH_REGISTER_MANAGE`, audited status transitions
  (`BREACH_INCIDENT_RECORDED/UPDATED/NOTIFIED/CLOSED`), configurable
  notification deadlines, security-contact notifications and the
  `BREACH_DEADLINE_REMINDER` job. New tenant and platform Breach Register
  pages and the breach response runbook in `docs/OPERATIONS.md`.
- **Retention configuration and per-category job (GAP-M10-04):** platform
  defaults/floors and tenant overrides for employee, attendance, leave,
  document, notification and export retention (`TENANT_SETTINGS_MANAGE`,
  platform admin floors). The `DATA_RETENTION` job is registered in the job
  catalogue/health indicator and runs dry-run by default per owner decision 4;
  legal hold skips a category. Dry-run endpoint reports candidate counts;
  destructive runs require `AUDIT_RETENTION_RUN` and audit
  `RETENTION_PURGE_COMPLETED`. New `/dashboard/settings/retention` page.
- **Privacy erasure/anonymisation workflow (GAP-M10-03):** data principals can
  request erasure of their own linked employee record and privacy officers
  (`PRIVACY_ERASURE_MANAGE`) can request, approve, reject, dry-run and execute
  erasure requests. Requesters cannot approve their own request; legal holds
  block execution; execution is disabled by default per owner decision 4.
  Execution irreversibly anonymises names/contact/address/document/attendance
  notes/leave reasons while preserving ids, aggregates, masked bank/statutory
  rows, append-only consent evidence and audit references, and stores a
  completion report. Audits `ERASURE_REQUESTED/APPROVED/REJECTED/COMPLETED`.
  New `/dashboard/privacy/erasure` page and sidebar link.
- **Personal-data access/export package (GAP-M10-02):** employees can create a
  self export and HR (`EMPLOYEE_READ`) can create an export for an employee.
  The package covers profile, addresses, contacts, education, family, document
  metadata, attendance, leave, shifts, masked bank/statutory identifiers,
  consent records and audit references with per-section row caps. Downloads
  are JSON or CSV, audited (`PERSONAL_DATA_EXPORT_REQUESTED/COMPLETED/DOWNLOADED`),
  trigger an in-app notification, and expire after 24 hours (`410
  EXPORT_EXPIRED`). Sensitive sections need the matching read permission for
  HR callers. New export panel on My Profile and Employee Detail.
- **Privacy notice versions and consent evidence (GAP-M10-01):** a seeded
  platform-default placeholder notice (`2026-01`) with optional tenant override
  versions managed under `TENANT_SETTINGS_MANAGE`. Users can fetch the current
  notice, accept it, withdraw optional bank/statutory data consent and view
  their append-only consent history (version, purpose, IP, user agent). The
  placeholder notice is non-blocking per owner decision 4; withdrawing optional
  consent blocks bank/statutory processing until the notice is accepted again.
  Publishing a tenant version notifies active users and audits
  `PRIVACY_NOTICE_ACCEPTED/WITHDRAWN/PUBLISHED`. New `/dashboard/privacy` page
  and My Profile link.
- **Optional TOTP multi-factor authentication with recovery codes (GAP-M1-01):**
  tenant admins/HR (`MFA_MANAGE`) and platform admins can enrol an
  authenticator app, confirm it with a code, receive 8 single-use recovery
  codes, and disable it with a valid code. Login returns `mfaRequired` and a
  short-lived challenge token with no tokens until `/auth/mfa/challenge`
  succeeds; wrong codes share the login lockout. Admins with
  `TENANT_USER_MANAGE` can reset a user's MFA inside their own tenant. Secrets
  are encrypted at rest, recovery codes are hashed, and all changes audit
  `AUTH_MFA_ENROLLED/VERIFIED/DISABLED/RESET`. New `/dashboard/settings/security`
  page and login challenge step.
- **Admin unlock for locked logins (Batch 5, V91, WF-AUTH-004):**
  `POST /api/v1/auth/unlock` lets HR/Tenant Admin (`EMPLOYEE_PROVISION_USER`)
  clear a lockout in their own tenant immediately. The action is audited as
  `AUTH_UNLOCKED`; unknown or cross-tenant addresses are a silent no-op.
- **Plan limit enforcement (Batch 5, WF-TENANT-003):** creating an employee or
  branch that would exceed the tenant plan limit (`MAX_EMPLOYEES`,
  `MAX_BRANCHES`) now returns `409 PLAN_LIMIT_REACHED`. The check uses the same
  live counts that `GET /api/v1/tenant/usage` reports; unlimited plans are not
  blocked.
- **Registration delivery status and resend action (Batch 5, WF-TENANT-006):**
  the registration response adds `verificationEmailStatus` (`SENT`, `FAILED`,
  `NOT_REQUIRED`). The registration success view shows the status, and the
  sign-in page offers “Resend verification email” after an
  `EMAIL_NOT_VERIFIED` error.
- **Resend verification email (Batch 5, WF-AUTH-002):** public `POST
  /api/v1/auth/resend-verification` always returns `202`, sends a fresh
  verification token to an active unverified tenant user, and applies a
  60-second per-address cooldown. The resend is audited as
  `AUTH_EMAIL_VERIFICATION_RESENT`.
- **Overtime review guard (Batch 5, WF-ATT-003):** overtime approve and reject now
  block self-review (including HR/Tenant Admin) with `403
  ATTENDANCE_SELF_REVIEW_FORBIDDEN`. Managers with
  `ATTENDANCE_REGULARIZATION_REVIEW` can review overtime for their reporting
  chain and led team; `ATTENDANCE_WRITE` keeps tenant-wide scope.
- **Auth audit events (Batch 5, V90, WF-AUTH-001):** login success and failure,
  account lockout, logout, email verification, verification resend and password
  reset (request and reset) are now written to the audit log. Tenant-user
  events are tenant-scoped; unknown-account and platform-admin events are
  platform-scoped. Metadata holds only the reason and a keyed identifier hash.
- **Workflow notifications and in-app inbox (V85):** tenant-scoped notification
  inbox (`notif_notifications`) and email outbox (`notif_outbox`) with
  idempotent dedupe indexes, `NOTIFICATION_READ` permission for all standard
  tenant roles, and `/api/v1/notifications` list, unread-count, mark-read and
  read-all endpoints. Leave, attendance regularization, shift swap, employee
  lifecycle/exit/provisioning and tenant suspend/activate now emit in-app and
  email notifications in the same transaction as the state change.
- **Exit completion:** `POST /api/v1/employees/{employeeId}/exit/complete`
  completes an exit once clearance is complete, sets final settlement to
  `COMPLETED`, moves the employee to `TERMINATED`, and removes login access.
- **Platform audit for status changes:** suspend/activate writes a
  platform-scoped audit row in addition to the tenant row.
- **Notification bell and inbox UI (Batch 2, GAP-01 frontend):** the header
  bell shows the live unread count from `GET /api/v1/notifications/unread-count`
  (30s polling) and opens a panel with the latest items, mark-read and
  mark-all-read. A `/dashboard/notifications` page adds pagination, an
  unread-only filter, empty and error states. The bell is hidden without
  `NOTIFICATION_READ`.
- **Tenant status history (Batch 2, WF-TENANT-007):**
  `GET /api/v1/platform/tenants/{tenantId}/status-history` for platform
  administrators, with a History row detail in the platform tenant registry.
- **Shift swap target consent (Batch 3, V86, WF-SHIFT-001):** swaps now start
  in `AWAITING_TARGET_CONSENT`. The target employee accepts or declines with
  `POST /shifts/swap/{id}/accept` and `/decline` (`SHIFT_SWAP_CREATE`, target
  only). Each decision appends an append-only
  `shift_swap_consent_history` row and audits
  `SHIFT_SWAP_CONSENT_RECORDED`. Manager/HR review requires consent
  (`409 SHIFT_SWAP_CONSENT_PENDING`). The target is notified
  (`SHIFT_SWAP_CONSENT_PENDING`), and the requester, managers and HR are
  notified when the target responds (`SHIFT_SWAP_CONSENT_RECORDED`).
- **Workflow versioning (Batch 3, WF-LEAVE-004):** editing a leave policy
  workflow now creates a new workflow version row and retires the previous
  one. In-flight requests keep their pinned `workflow_id` and stages; new
  requests use the latest active version. Leave request responses add
  `workflowVersion`.
- **Retired unused workflow templates (Batch 3, V87, WF-LEAVE-007 /
  WF-ATT-007):** the three Phase 11 templates no engine read are soft-deleted.
- **Team-lead approval routing (Batch 4, V88, WF-ORG-002, WF-LEAVE-003):**
  leave workflows accept a `TEAM_LEAD` approver type. The active team lead of
  the request employee, taken from the existing team master and team members,
  can approve and sees the team's pending requests and attendance in team
  scopes. Team leads also receive the leave pending notification. A first
  stage with no resolvable approver is skipped to the next stage on submit.
- **Scoped org chart (Batch 4, WF-ORG-003):** `GET /api/v1/org/chart` stays
  tenant-wide for callers with tenant-wide employee read, and is limited to
  the caller's own node, reporting subtree and led-team members for other
  `ORG_CHART_READ` holders (for example managers).
- **Scheduled job concurrency guard (Batch 5, V89, WF-SCHED-002):** a tenant
  and job can have only one `RUNNING` run. A manual trigger during a running
  job returns `409 JOB_ALREADY_RUNNING`; the scheduled path skips the job with
  status `SKIPPED`.
- **Lifecycle event effects (Batch 4, WF-EMP-002):** recording a `TRANSFER`,
  `PROMOTION`, `DEMOTION` or `REHIRE` lifecycle event now updates the employee
  record from `newValues` (department, designation, work location, reporting
  manager) and writes the change to employee history. `REHIRE` returns a
  terminated employee to `ACTIVE`. Log-only events without id keys still work.

### Changed

- **Spring Boot 4.2.1 upgrade (GAP-M12-01):** the backend parent moved from
  Spring Boot 3.4.2 to 4.2.1 on `chore/spring-boot-4.2` (Spring Framework
  7.1.1, Spring Security 7.2.1, Hibernate 7.4.18, Flyway 12.11.0, springdoc
  3.3.0). The code uses Jackson 3 (`tools.jackson`) with Jackson 2
  compatibility defaults, Hibernate's `Jackson3JsonFormatMapper` for JSONB
  entity fields (`jjwt-jackson` 0.12.6 still uses Jackson 2 databind),
  relocated actuator health imports, and `@MockitoBean` plus
  `spring-boot-starter-restclient` for tests. The OpenAPI snapshot was
  regenerated for springdoc 3 schema rendering only (no endpoint, field or
  error-code change). Full backend suite: 320 tests, 0 failures, 0 errors.
- **Batch 5 remediation close-out:** 69 findings are fixed, 13 remain deferred
  with written rationale and owner action, and 1 observation stays open without a
  reproduction. V92–V95 add probation state, platform audit actions, the
  notification retry job, and removal of unused SMS/PUSH channels. See
  `docs/audit/WORKFLOW_AUDIT.md` (`## Remediation Closed`).
- **Email outbox retry (Batch 5, WF-NOTIF-003):** the new `NOTIFICATION_RETRY`
  job retries failed workflow email outbox rows up to five attempts and records
  delivery status and errors.
- **Audit export and platform audit (Batch 5, WF-AUDIT-001/005):**
  `GET /api/v1/audit/events/export` returns a capped CSV export of the filtered
  tenant audit feed. Platform feature, plan, subscription, workflow-template,
  and notification-template changes now write platform audit events (V93).
- **Leave approval history (Batch 5, WF-SHELL-002):** the leave review panel and
  a new History action on My Leave show each approval action, time, and remark.
- **Dashboard work queues (Batch 5, WF-DASH-004):** the admin dashboard returns
  pending overtime, open missing punches, probation due within 30 days, and open
  exits, and shows them as cards when the caller can read them.
- **Stage-aware manager count (Batch 5, WF-DASH-002):** the manager dashboard
  pending-leave count includes only requests the manager can review now.
- **Scheduler visibility (Batch 5, WF-SCHED-003):** `GET /api/v1/scheduler/jobs`
  now returns a description and cron schedule for each known job, and the health
  indicator covers all six jobs.
- **Probation state (Batch 5, WF-EMP-004):** V92 stores `probation_end_date` and
  `confirmation_date` on employees. Employment types accept `probationPeriodMonths`
  and `autoConfirmEnabled`. The probation review action stores the confirmation
  date, and the employee detail API and profile card show both dates.
- **Org-chart refresh isolation (Batch 5, WF-ORG-001):** the org-chart
  materialized view refresh now runs in its own transaction after the employee
  write commits. A refresh failure is logged and no longer rolls back the
  employee change; the chart is still refreshed before the request returns.
- **Batch 5 closure items:** login and registration pages offer a resend
  verification action; employee regularization review rows show `Review` only
  for pending requests; the admin dashboard KPI is labelled `Pending requests`;
  org job grades, cost centers and positions are labelled reference data;
  self-service punches are documented as attendance-history-only (no audit
  event).
- Deactivating or terminating an employee (`PATCH /employees/{id}/status` to
  `INACTIVE`/`TERMINATED`) and `DELETE /employees/{id}` now soft-delete the
  linked login and revoke refresh tokens. `DELETE` is audited as
  `EMPLOYEE_DELETED`.
- Suspending a tenant revokes all live refresh tokens immediately and notifies
  tenant administrators.
- Multi-stage leave approval is available; it is no longer listed as a known
  limitation.
- Current-shift and My Shift reads (`GET /employees/{id}/shift-assignments/current`,
  `GET /shifts/me`) now use the D-33 resolution order (approved swap, rotation,
  plain assignment). `CurrentShiftResponse` adds `swapApplied`,
  `swappedWithEmployeeId` and `swappedWithName` (WF-SHIFT-003).
- Shift swap notice checks use the organization-profile timezone day
  (WF-SHIFT-006); swap review scope is permission-based
  (`SHIFT_ASSIGNMENT_WRITE` for tenant-wide review, WF-SHIFT-009); rotation
  end writes `SHIFT_ROTATION_ENDED` (WF-SHIFT-005); leave encashment
  eligibility and ledger dates use the tenant-local day (WF-LEAVE-010).

### Fixed

- **Dedicated permission for destructive audit retention runs (GAP-M10-08):**
  V98 seeds `AUDIT_RETENTION_RUN` for `TENANT_ADMIN` only. Operators with
  `SCHEDULER_JOB_RUN` can still run non-destructive jobs but get `403 FORBIDDEN`
  for `AUDIT_RETENTION`; the Operations page disables Run without it.
- **Leave reject fails closed (GAP-M6-09):** rejecting a pending leave request
  now returns `403 LEAVE_STAGE_NOT_ASSIGNED` when no workflow stage can be
  resolved (legacy `workflow_id = NULL` with an inactive leave type), instead
  of bypassing the stage check.
- **DELETE employee status guard (GAP-M4-08):** deleting an ACTIVE or
  ON_NOTICE employee returns `409 EMPLOYEE_STATUS_TRANSITION_INVALID`;
  INACTIVE/TERMINATED employees can still be deleted. The UI hides Delete
  for non-deletable statuses.
- **Employee document audit trail (GAP-M4-07):** V97 whitelists
  `EMPLOYEE_DOCUMENT_CREATED`, `EMPLOYEE_DOCUMENT_UPDATED` and
  `EMPLOYEE_DOCUMENT_DELETED`; document metadata mutations now write one
  safe audit event each in the same transaction.
- **Rate limits on all auth POST endpoints (GAP-M1-06):** reset-password,
  verify-email, resend-verification, unlock, refresh, onboarding,
  change-password and logout now share the per-IP rate-limit filter with
  login, forgot-password and register. Blocked requests return `429` with
  `RATE_LIMITED` and `Retry-After`; the login page shows the retry hint.
- **Immediate access-token invalidation on tenant suspend (GAP-M2-01):** V96
  adds `session_epoch` to `polar_tenant.tenant_tenants`, tenant access tokens
  include it as a claim, and requests with a stale epoch or an inactive tenant
  return `401 TOKEN_REVOKED`. Suspending or reactivating a tenant bumps the
  epoch; other tenants are unaffected.
- Attendance regularization self-review is blocked (`403
  ATTENDANCE_SELF_REVIEW_FORBIDDEN`); submit and cancel write audit events
  (`ATTENDANCE_REGULARIZATION_SUBMITTED`, `_CANCELLED`).
- Missing-punch `regularize` requires an `APPROVED` regularization for the same
  employee and date (`409 REGULARIZATION_NOT_APPROVED`).
- Shift swap review rejects the requester as reviewer (`403
  SHIFT_SWAP_SELF_REVIEW_FORBIDDEN`).
- Platform-scoped audit rows written from tenant suspend/activate now use the
  transaction-local platform RLS flag (V27), fixing a 500 on tenant status
  changes (Batch 2 verification, VERIFY-B1-01).
- Creating a plain shift assignment over an active rotation, or a rotation
  over a plain assignment, is rejected with `409 SHIFT_ASSIGNMENT_OVERLAP`
  (WF-SHIFT-004).
- Rejecting a leave request enforces stage assignment even when the leave type
  was later deactivated or deleted (WF-LEAVE-006).
- V86 now backfills legacy swap rows at upgrade: open `PENDING` requests move
  to `AWAITING_TARGET_CONSENT`, and completed requests get
  `consent_recorded_by` from the reviewer or last updater (VERIFY-B3-02).
- The duplicate-email upgrade test now expects the V88 migration head.

## [1.0.0] - 2026-12-08

The first production release. It combines the baseline delivered in Phases 1–9
with the Phase 10 design, module and hardening remediation (A–G).

### Added

- **Platform and tenancy:** self-service tenant registration with isolated
  schemas, tenant-scoped roles and permissions, platform-administrator tenant
  registry with suspend and activate, and forced row-level security on every
  tenant-owned table.
- **Authentication and access:** email/password login with short-lived JWT
  access tokens, rotating refresh cookies with reuse detection, password reset,
  email verification, login lockout, first-login onboarding, and
  permission-aware navigation and routes on the client.
- **Core HR:** organization profile, branches, work locations, departments,
  designations, employment types, employee directory with filters, employee
  profiles with addresses, contacts, documents, reporting managers, status
  transitions, and an append-only employee history.
- **Shift management:** shift definitions with working days, grace and break
  periods, overnight support, location scoping, effective-dated assignments
  with overlap protection, automatic closure of the previous assignment, and
  an employee self-service shift view.
- **Attendance:** policy and holiday calendar, server-timed check-in and
  check-out including overnight shifts, monthly summary, late and early
  departure metrics, HR entry and correction with append-only history,
  employee regularization requests, and manual period locks.
- **Leave:** leave types, effective-dated policies, employee requests with one
  approval stage, approval and rejection trails, yearly balances backed by an
  append-only ledger, accrual posting, and atomic `ON_LEAVE` attendance sync.
- **Dashboards:** four role-specific dashboards (tenant administrator, manager,
  employee, platform administrator) with permission-gated sections, a setup
  checklist for new tenants, a seven-day attendance trend, leave-by-type
  distribution, an explained check-in state for every employee action, a
  tenant-timezone leave calendar, and a live "as of" timestamp with refresh.
- **Design system:** a shared component library — `Button`, `PageHeader`, `Card`,
  `Badge`/`StatusBadge`, `DataTable`, `Tabs`, `Drawer`, `Menu`, `Tooltip`,
  `Avatar`, `SearchInput`, `StatCard`, `ChartCard`, `Toast`, `ConfirmDialog`,
  `Skeleton`, `EmptyState` and `ErrorState` — replacing per-page card, button
  and badge markup.
- **Employee picker:** a debounced, accessible combobox that searches the whole
  tenant, replacing selects that truncated at 100 records.
- **Operations:** append-only audit log with tenant and platform audiences,
  employee account provisioning with onboarding email, an Operations page for
  running and inspecting scheduled jobs, Prometheus metrics, structured
  correlation logging, daily backup and verified-restore scripts, and a
  documented restore drill.
- **Audit retention:** a new `AUDIT_RETENTION` scheduled job deletes tenant
  audit events older than `AUDIT_RETENTION_DAYS` (default 365). It is the only
  sanctioned delete path; the append-only trigger permits it only inside the
  job's flagged transaction. Each run records an `AUDIT_RETENTION_PURGE` event.

### Changed

- **Dashboards** now derive "not marked yet" from the active roster instead of
  stored rows, show all nine attendance tiles (including half days and
  work-from-home), reconcile their totals, and present positive empty states
  and a next action instead of walls of zeros.
- **Navigation** is grouped by task (Mine, People, Time, Organization,
  Platform, System) and filtered by permission; it gains an account menu, a
  keyboard-complete mobile drawer, accessible names when collapsed, route
  breadcrumbs, a skip link, and persisted collapse state.
- **Module screens** use the same primitives as the dashboards: every table is
  a `DataTable` with server-side sorting and pagination, every mutation shows a
  success toast and failures carry the API code and correlation id, and forms
  use React Hook Form with Zod validation.
- **Employee detail** is split into Overview, History and Shift tabs; shift
  detail into Overview and Assignments, both synced to the URL.
- **Frontend delivery:** routes are code-split with `React.lazy`. The initial
  bundle fell from 236.73 kB to 188.67 kB gzipped (864.53 kB to 613.60 kB raw)
  across 55 JavaScript chunks.
- **API contract:** the OpenAPI document is exported to `docs/audit/openapi.json`
  and diffed by `OpenApiContractIT` and the CI contract job, so an accidental
  schema change fails the build.
- **Operations defaults:** the scheduler remains disabled in the initial
  release (`SCHEDULER_ENABLED=false`). `docs/OPERATIONS.md` gives the exact
  procedure and preconditions for enabling it after a verified restore drill.

### Fixed

- Admin and manager attendance counts no longer report zero for an unmarked
  working day; the roster-derived remainder is labelled "not marked yet".
- Dashboard completeness gaps: the platform dashboard shows inactive tenants,
  employee totals reconcile with status buckets, and manager approval counts
  distinguish "none" from "not permitted".
- Unlinked employee and manager accounts receive a linking panel instead of a
  retry loop when the API returns `404 {"canLink": false}`.
- Dashboard links are individually permission-gated, so a permitted section
  never sends the user to an Access Denied page.
- The sidebar no longer shows Audit Log or System Health to roles that cannot
  open them.
- The notification bell that had no behaviour is removed.
- Attendance filter changes issue exactly one request instead of two.
- `401` responses return the documented `UNAUTHORIZED` envelope whose
  `correlationId` equals the `X-Request-Id` response header.
- Attendance list and summary requests reject spans longer than 366 days with
  `ATTENDANCE_RANGE_TOO_LARGE` instead of an ambiguous validation error.
- Leave-type filtering on the leave-request list uses a dedicated
  `(tenant_id, leave_type_id, start_date DESC)` index; measured on 200,000 rows
  it reduced buffers from 3,183 to 296 and time from 2.73 ms to 0.62 ms.
- Manual job triggers write the `RUNNING` run row and its audit event in one
  transaction, so an abandoned trigger stays visible instead of producing an
  audit event with no run.

### Security

- Login-attempt records store only a keyed hash of the identifier, with a
  90-day purge; no readable email remains in `auth_login_attempts`.
- Production startup asserts the literal `prod` profile before serving traffic
  with HSTS, CSP, secure cookies and mandatory SMTP settings.
- Rate limiting is documented as per-instance: a second instance requires an
  edge or shared per-IP limiter, enforced by the deployment checklist.
- Backup, restore, rollback and migration-reversal policies are documented,
  including the expand/contract rule and the executed restore-drill transcript.
- The audit log keeps its append-only guarantees; retention is the only delete
  path and is scoped to one tenant per transaction.

## Known limitations

These are deliberate, documented deferrals rather than defects. The full list
lives in `docs/MASTER_ROADMAP.md` under "Outstanding / Deferred".

- Approved-leave cancellation with refund, split
  attendance sessions, versioned shift definitions, payroll/overtime, OAuth/SSO
  and platform tenant deletion are post-1.0. (Multi-stage leave approval is
  implemented and configured per policy.)
- Remaining findings from `docs/audit/WORKFLOW_AUDIT.md` that are not fixed in
  the V85 remediation batch are listed with status `DEFERRED` in the
  `Remediation Status` section of that document.
- The scheduler ships disabled until an operator completes the restore drill
  and enablement checklist in `docs/OPERATIONS.md`.
- Rate limiting is per application instance; jobs are per-tenant posts without
  a durable retry queue.
- Playwright end-to-end specs exist and pass against a local stack but are not
  CI-gated in this release; the gate is the backend suite, TypeScript, lint,
  unit tests, the production build and the OpenAPI contract check.
