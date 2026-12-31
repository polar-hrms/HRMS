# Security

## Phase 12 Status

Phase 12 adds organization depth and the employee 360° records (education,
family, bank accounts, statutory identifiers, lifecycle events, exit process)
with field-level encryption for the two sensitive record types.

- **Field-level encryption.** `emp_employee_bank_accounts.account_number_encrypted`
  and `emp_employee_statutory_ids.id_value_encrypted` are encrypted with
  AES-256-GCM before insert. Keys are envelope-encrypted: one DEK per tenant in
  `polar_emp.emp_tenant_data_keys`, wrapped by the master key
  (`APP_ENCRYPTION_MASTER_KEY`). The payload is `[version=1][12-byte IV][ciphertext
  + tag]` with AAD `tenantId|employeeId|fieldName`, so ciphertext cannot be
  transplanted between tenants, employees or fields. Startup fails when the
  master key is blank or malformed.
- **Plaintext never leaves the API.** Statutory IDs and bank accounts return only
  the masked value (`ABCD****234F`, `****9012`). `StatutoryIdResponse.idValue`
  and `BankAccountResponse.accountNumber` are always `null`; `revealed` is always
  `false`. Values can be replaced but never read back through the API. A bank
  edit that leaves the account number blank keeps the existing ciphertext.
- **Read auditing.** A caller holding `EMPLOYEE_STATUTORY_READ` or
  `EMPLOYEE_BANK_READ` who lists the records writes `STATUTORY_ID_VIEWED` /
  `BANK_ACCOUNT_VIEWED` for each row. Metadata contains only the employee ID and
  the masked value; plaintext is never logged.
- **Permissions.** `EMPLOYEE_BANK_READ` and `EMPLOYEE_STATUTORY_READ` (V41) are
  granted only to `TENANT_ADMIN` and `HR_ADMIN`. `MANAGER` receives only the
  organization read set and `ORG_CHART_READ`; `EMPLOYEE` receives neither
  decrypt permission.
- **Audit actions.** V55.1 extends the `ck_audit_events_action` allow-list with
  the Phase 12 actions: `ORG_DIVISION_*`, `ORG_TEAM_*`, `ORG_TEAM_MEMBER_ADDED`,
  `ORG_TEAM_MEMBER_REMOVED`, `ORG_JOB_GRADE_*`, `ORG_COST_CENTER_*`,
  `ORG_POSITION_*`, `EMPLOYEE_EDUCATION_*`, `EMPLOYEE_FAMILY_*`,
  `BANK_ACCOUNT_CREATED/UPDATED/VERIFIED/DELETED/VIEWED`,
  `STATUTORY_ID_CREATED/UPDATED/VERIFIED/DELETED/VIEWED`,
  `EMPLOYEE_LIFECYCLE_EVENT_RECORDED`, `EMPLOYEE_PROBATION_REVIEWED`,
  `EMPLOYEE_EXIT_INITIATED` and `EMPLOYEE_EXIT_CLEARANCE_UPDATED`.
  The append-only trigger and retention purge are unchanged.

## Phases 13–16 Status (consolidated)

These phase reports were consolidated here from the former archive.

- **Leave approval authority (Phase 13, PA-09).** Admin override is an explicit
  permission, `LEAVE_REQUEST_OVERRIDE`, granted to `TENANT_ADMIN` and `HR_ADMIN`
  by V83. Approve and reject both enforce the current stage assignment; an
  approver acting before their stage is due receives
  `403 LEAVE_STAGE_NOT_ASSIGNED`. Approver types `MANAGER`, `SKIP_LEVEL`,
  `HR`, `DESIGNATION` and `USER_GROUP` are resolved server-side; the applicant
  cannot approve their own request unless `app.leave.allow-self-approval=true`.
  Escalation is evaluated lazily and `autoApproveOnEscalation` records a system
  actor approval. Override actions are audited (V80/V81).
- **Fail-closed master validation (Phase 14).** Pattern B references (gender,
  marital status, document category, punch type, profile geography, currency,
  timezone, date format) must point at active, non-deleted platform rows;
  invalid ids or inconsistent parent chains return `400 VALIDATION_ERROR`.
  Imports require the tenant write permission for the master; platform broadcast
  requires `PLATFORM_ADMIN`. Broadcast runs per-tenant transactions and never
  overwrites tenant-owned rows. Provisioning seeding can be disabled with
  `app.master.seed.enabled=false`.
- **Notification overrides, geography, code sets (Phase 15).** Tenant
  notification overrides require `TENANT_NOTIFICATION_READ` /
  `TENANT_NOTIFICATION_WRITE` (granted to `TENANT_ADMIN`); empty fields inherit
  platform copy and an inactive override falls back to the platform row. Branch
  and work-location geography ids are validated for parent-chain consistency.
  `GET /api/v1/reference/code-sets/{codeSetCode}` requires authentication and is
  read-only. Legacy `gender` and `document_type` columns remain for compatibility.
- **Tenant roles and administrator provisioning (Phase 16).** Registration
  creates the tenant administrator's linked employee in the same transaction;
  the audit event is `EMPLOYEE_CREATED` with actor type `SYSTEM`. The read-only
  role catalogue (`/api/v1/tenant/roles`, `/api/v1/tenant/roles/{roleCode}/permissions`)
  requires `TENANT_SETTINGS_MANAGE` or `TENANT_USER_MANAGE`; unknown or
  platform-only role codes return `404 NOT_FOUND`. Global role rows
  (`iam_roles`, `iam_permissions`, `iam_role_permissions`) remain reference data
  without RLS; `iam_user_role_assignments` stays RLS-protected and member counts
  are filtered by tenant. V78 makes `TENANT_ADMIN` the highest-privilege tenant
  role (85 permissions vs `HR_ADMIN` 80, `MANAGER` 41, `EMPLOYEE` 23).
  Role assignment (promote/demote) is not exposed by the API.
- **Known tooling gaps.** No automated axe accessibility run exists. The
  Playwright suite runs in CI through `.github/workflows/e2e.yml` (from Phase
  15), but mobile visual screenshots were not manually reviewed in the
  stabilization pass.

## Phase 9 Status

Phase 9 turns the security baseline into production readiness:

- **Audit log.** `polar_audit.audit_events` is append-only (database trigger),
  written in the same transaction as the business change, with request id, IP,
  user agent, actor type, action, entity, and sanitised metadata. Tenant and
  platform audiences are separated by forced RLS: tenant rows require
  `app.tenant_id`, and platform rows require the transaction-local
  `app.is_platform_admin` flag (V27) plus an explicit query filter.
  `safe_metadata` filters credential, token, contact, address, birth-date,
  salary, Aadhaar, and PAN keys; employees' names and emails are never placed
  in it.
- **Account provisioning.** HR with `EMPLOYEE_PROVISION_USER` can create one
  linked tenant user per employee. The placeholder password is random and is
  never returned or logged. The employee receives a single-use onboarding
  token, sets their own password, verifies their email, and existing refresh
  tokens are revoked. Deprovisioning soft-deletes the user and revokes all
  refresh tokens.
- **HTTP hardening.** `SecurityHeadersFilter` sets CSP, X-Frame-Options,
  X-Content-Type-Options, Referrer-Policy, Permissions-Policy, and (prod only)
  HSTS. The CSP allows Razorpay Checkout domains and Google Fonts so test/live
  Checkout can load while keeping `default-src 'self'`, `object-src 'none'`
  and `frame-ancestors 'none'`. `RateLimitFilter` applies per-IP fixed windows to login (10/60s),
  forgot-password (5/300s), and registration (3/3600s). The production profile
  rejects both tenant headers, disables API docs, sets secure cookies, and
  requires SMTP/TLS configuration. API TLS may terminate at the proxy or in
  Spring via `TLS_ENABLED` and the certificate paths.
- **Supply chain and secrets.** CI adds dependency review, secret-pattern
  scanning, and Dependabot update PRs. `.gitignore` excludes certificates,
  keys, and local environment files; `.env.example` contains placeholders only.
- **Verification.** `AuthSecurityIT`, `SecurityHeadersIT`, `RateLimitFilterTest`,
  `TenantHeaderRejectionFilterTest`, `AuditAccessGuardIT`, `AuditRlsIT`,
  `AuditRecordingIT`, `AuditSafeMetadataIT`, and `TenantIsolationSweepIT`
  cover missing/tampered tokens, CSRF resistance, SQL injection as literal
  text, audit audience separation (including the platform-admin flag),
  append-only rows, PII-free metadata, and forced RLS with cross-tenant reads
  on every tenant table.

## Phase 8 Status

Phase 8 adds four read-only dashboard endpoints under `/api/v1/dashboard`:
tenant admin/HR, manager, employee self-service, and platform. It adds no
migration, table, RLS policy, permission, or write path. Each endpoint is
gated by existing read authorities and runs inside the existing tenant
transaction, so forced RLS and the `polar_runtime` NOBYPASSRLS boundary apply
unchanged. A role mismatch is rejected with `403` at the endpoint, and each
service returns only sections the caller may read; other sections are `null`.
The platform dashboard reads only tenant registry counts and never exposes
tenant business data. Self-service dashboards resolve the employee from the
authenticated email and return `404 {"canLink": false}` when no profile is
linked. Dashboards surface no PII beyond what the corresponding existing
endpoints already return: the admin/manager views expose aggregate counts and
display names only, and the employee view exposes the caller's own profile.
Recent activity is capped at 20 events per dashboard and batch-loads actor
display names. Phase 8 does not add caching, materialized views, audit logs,
CSV/PDF exports, notifications, or Phase 9 hardening.

## Phase 7 Status

Phase 7 adds leave types, effective-dated policies, employee leave requests, a
single approval stage, yearly balances, and an append-only ledger and approval
trail on top of the Phase 6 attendance calendar and Phase 5 shift assignments.
The six leave tables are tenant-owned and protected by forced RLS. Tenant
endpoints authorize with 13 new leave permission codes plus the reused
`LEAVE_REQUEST_APPROVE` code; self, reporting-chain, and tenant-wide object
scopes are checked in `LeaveAccessGuard`. Self-approval is blocked by default,
approval is an atomic balance/attendance write that rejects locked periods, and
the attendance module remains the only owner of the holiday calendar. Phase 7
does not add payroll, loss-of-pay, encashment, accrual or carry-forward batch
execution, multi-stage approval, comp-off, CSV import, or a duplicate holiday
calendar. Phase 6 remains the source of attendance and period-lock rules, Phase
5 the source of shift and work-location rules, and Phase 4 the source of
employee field visibility and self-service email mapping.

## Authentication Flow

1. `POST /api/v1/auth/login` verifies the password with BCrypt and returns a
   15-minute JWT access token plus a 7-day opaque refresh token in an httpOnly
   cookie.
2. The frontend keeps the access token in memory only and sends it as
   `Authorization: Bearer <token>`.
3. `POST /api/v1/auth/refresh` reads the refresh cookie, rotates it, and issues
   a new access token.
4. `POST /api/v1/auth/logout` revokes the presented refresh token and clears
   the cookie.
5. `GET /api/v1/auth/me` returns the authenticated identity from the token and
   database records.

Platform administrators are checked against `sys_platform_users` before tenant
users. They receive `roles: ["PLATFORM_ADMIN"]` and `tenantId: null`, and no
refresh token is issued because they have no `tenant_users` row. Their
15-minute access token requires a new login when it expires.

## Password Hashing and Policy

- Passwords are never stored in plaintext and are hashed with BCrypt(12).
- `PasswordEncoder.matches` is used for login; `PasswordEncoder.encode` is used
  for registration and password reset.
- Password hashes are never logged or returned by an API.
- Passwords must be 12–72 characters and contain at least one letter, one
  number, and one symbol. The 72-character upper bound reflects BCrypt's input
  limit.
- Password reset revokes every refresh token for the user.

## JWT Access Tokens

- Algorithm: HS256 (`jjwt` 0.12.6).
- Lifetime: 15 minutes (`app.jwt.access-ttl-minutes`).
- Issuer: `polar-hrms`; the issuer is required during validation.
- Claims: `sub` (user id), `iat`, `exp`, `email`, `roles`, `permissions`, and
  `tenant_id` for tenant users. Platform admin tokens omit `tenant_id`.
- The signing secret comes from `JWT_SECRET` and must be at least 32 bytes.
  `StartupConfigValidator` fails startup when it is missing; `JwtService` also
  rejects secrets shorter than 32 bytes.
- Tokens and secrets are never logged.
- Access tokens are stateless. Revocation takes effect when the token expires
  (at most 15 minutes); refresh tokens are revoked immediately.

## Refresh Tokens

- Opaque random values: 48 bytes from `SecureRandom`, Base64URL-encoded.
- Stored as deterministic SHA-256 hex hashes. A fast hash is appropriate
  because the input has at least 256 bits of entropy and must be used as a
  direct lookup key; BCrypt is reserved for passwords.
- Lifetime: 7 days (`app.jwt.refresh-ttl-days`).
- Rotated on every successful refresh: the old row is marked revoked with
  `replaced_by`, and a new row is issued.
- Reuse of a revoked or already-rotated token is treated as theft: **all**
  refresh tokens for that user are revoked, including the replacement token.
- Logout revokes the presented token only.
- Cookie attributes: `HttpOnly`, `SameSite=Strict`, `Path=/api/v1/auth`,
  `Max-Age=604800` (7 days). `Secure` is added in the `prod` profile and is
  intentionally off for local HTTP development.
- Refresh is rejected when the user is inactive/deleted or the tenant is
  suspended/deleted; the user's refresh tokens are revoked at that point.

## Login Rate Limiting

- Five failed login attempts within 15 minutes lock the account for 30 minutes.
- A locked account returns `423 ACCOUNT_LOCKED` even when the supplied password
  is correct.
- The lock is keyed by normalized email. Client IP addresses are recorded for
  audit but do not weaken the account lock.
- A successful login resets the failure window used by the check.
- Failed attempts are recorded for unknown users, bad passwords, inactive
  accounts, and bad platform-admin credentials.

### Deployment limitation (SEC-003)

The per-IP limiter (`10/min` login, `5/5min` forgot-password, `3/hour`
registration) is `RateLimitFilter`, which stores counters **in memory, per
application instance**. The key is the socket peer address (`getRemoteAddr()`).
`X-Forwarded-For` is read only when that peer is listed in
`RATE_LIMIT_TRUSTED_PROXIES` (comma-separated proxy IPs), and then the
right-most untrusted hop is used so a caller cannot choose a bucket by
prepending a header (PA-03). It is correct for the current single-instance
deployment but is not a shared control: two instances behind a load balancer
double the effective allowance per IP, and registration is the most sensitive
window. Any multi-instance deployment **must** enforce an equivalent per-IP
rate limit at the edge proxy or in a shared store before the second instance
is added; the in-memory limiter stays enabled as a floor. The deploy check is
in [DEPLOYMENT.md](DEPLOYMENT.md) and the live windows are in
[OPERATIONS.md](OPERATIONS.md).

## Email Verification and Password Reset

- Verification tokens are 48-byte random values, stored as SHA-256 hex hashes,
  single-use, and expire after 24 hours.
- Password-reset tokens use the same generation and hashing, are single-use,
  and expire after 60 minutes.
- Verification marks both the token and `tenant_users.email_verified`.
- Forgot-password always returns `202 Accepted` to avoid account enumeration.
- Reset requires the same password policy as registration and revokes all
  refresh tokens.
- Raw email links are logged only by the dedicated `EMAIL_LINK` logger in
  dev/test. The logging provider is never used in `prod`; production uses SMTP
  and does not log raw tokens.

## CSRF

CSRF protection is intentionally disabled because the access token is a bearer
token held in memory, not a cookie, and the refresh cookie is `HttpOnly`,
`SameSite=Strict`, and scoped to `/api/v1/auth`. The refresh endpoint accepts no
request body and only acts on the cookie. Revisit this decision if
browser-based cross-site authentication or non-strict cookies are introduced.

## Tenant Identity and Isolation

- `tenant_id` is derived only from authenticated server-side identity.
- For authenticated requests, the JWT `tenant_id` claim opens the tenant
  context. A client-supplied header can never override an authenticated
  tenant.
- Client-supplied `tenant_id`, `user_id`, `role_id`, or `employee_id` values are
  never trusted without authorization checks.
- Every tenant-owned query is scoped to the authenticated tenant.
- Tenant-scoped unique keys and composite foreign keys include `tenant_id`.
- PostgreSQL Row-Level Security is active on all tenant-owned tables:
  - Phase 2: `tenant_users`, `tenant_status_history`,
    `iam_user_role_assignments`.
  - Phase 3: `auth_refresh_tokens`, `auth_email_verifications`,
    `auth_password_resets`.
  - Phase 4: `org_organization_profiles`, `org_departments`,
    `org_designations`, `org_branches`, `org_work_locations`,
    `org_employment_types`, `emp_employees`, `emp_employee_addresses`,
    `emp_employee_contacts`, `emp_employee_documents`,
    `emp_employee_history`.
  - Phase 5: `shift_shifts`, `shift_working_days`, `shift_assignments`.
  - Phase 6: `att_policies`, `att_holidays`, `att_records`,
    `att_attendance_history`, `att_regularization_requests`,
    `att_period_locks`.
  - Policies use `tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid`
    with `ENABLE` and `FORCE ROW LEVEL SECURITY`.
  - Tenant context is set transaction-locally with
    `set_config('app.tenant_id', ?, true)`.
  - The runtime application role `polar_runtime` is `NOSUPERUSER` and
    `NOBYPASSRLS`.
- `auth_login_attempts` is deliberately not tenant-scoped or RLS-protected:
  login is pre-authentication, the table contains no passwords or tokens, and
  access is limited to the login flow.
- **Decision (SEC-001, Phase 10-A):** the table no longer stores a readable
  email. `email_hash` holds a deterministic HMAC-SHA-256 (hex) of the
  normalised address, keyed from a key derived from `JWT_SECRET`; the
  determinism is what keeps the five-failures/15-minute lockout query working
  across restarts. Legacy rows were discarded in migration V28 (they are
  transient and at most 30 minutes old). A **90-day retention window** is
  enforced by `AuthLoginAttemptService`, which deletes expired rows on write at
  most once per hour. Because the hash is keyed, rotating `JWT_SECRET` resets
  lockout history; that is acceptable and is the intended trade for not storing
  a password-equivalent identifier.
- Cross-tenant isolation tests are required for every module before it is
  considered complete.

## Metrics Exposure (SEC-004)

**Decision (Phase 10-A):** production exposes Actuator metrics on a dedicated
management listener bound to loopback (`management.server.port=19090`,
`management.server.address=127.0.0.1`). A Prometheus agent on the same host
scrapes it directly. Because a standard scraper cannot present a bearer token,
the prod profile sets `app.security.metrics-public=true`, which permits
`/actuator/metrics` and `/actuator/prometheus` without authentication **only on
that loopback listener**. The flag must never be enabled with a non-loopback
management address; `DEPLOYMENT.md` and `OPERATIONS.md` record the pairing as a
deployment precondition. In dev and test the flag is `false`, so the endpoints
remain authenticated (`MetricsEndpointIT` proves the 401 path,
`MetricsExposureIT` proves the configured exposure path).

The error envelope is now complete: an unauthenticated request returns
`401 {"code":"UNAUTHORIZED","message":"Authentication is required","correlationId":"<request id>"}`
and every error body's `correlationId` equals the `X-Request-Id` response header
(API-004, BE-003). The only documented exception is the `404` "no linked
employee" body, which keeps its `canLink` shape and now also carries
`correlationId`.

## Platform Administration and Tenant APIs

Platform administrators authenticate against `sys_platform_users`, receive a
JWT without a `tenant_id` claim, and are restricted to
`/api/v1/platform/**`. Every organization, employee, shift, and attendance
endpoint derives the tenant from the JWT; there is no tenant claim to derive
for a platform administrator, so `AuditActor.requireTenantId` rejects the
request with `403 FORBIDDEN`.

This is intentional: platform administration is a separate plane and does not
grant access to tenant HR data. Platform administrators are not given
`ORG_*` or `EMPLOYEE_*` permissions, and the tenant RLS policies cannot match
an empty tenant setting.

Platform operator MFA is controlled by `APP_PLATFORM_MFA_REQUIRED` (default
`true`) and applies to platform operators only; tenant MFA behaviour is
unchanged. With `true`, an operator without confirmed MFA receives only a
pending token that can call `/api/v1/auth/mfa/*` and the UI opens `/mfa-setup`
until enrollment is confirmed; confirming the code returns the full platform
session and refresh cookie. Platform APIs still enforce live MFA. With
`false`, login gives the full platform role and refresh cookie, accounts with
enrolled MFA are still challenged, and step-up accepts the account password
when the operator has no MFA. Startup logs a warning and writes a
`PLATFORM_MFA_OPTIONAL` platform audit event whenever the flag is off. Platform
operators use `/dashboard/my-profile` for their own name, email, password, MFA
and sessions; other tenant routes redirect to the platform dashboard.

## Personal Employee Data

- The employee list and team responses intentionally omit `personal_email`,
  `contact_number`, `date_of_birth`, and emergency contacts (D-22).
- The detail shape includes the personal profile fields only for
  `EMPLOYEE_READ`, `EMPLOYEE_READ_SELF`, or `EMPLOYEE_READ_TEAM` after an
  object-level check. Emergency contacts are read through the contacts
  subresource with the same authorization.
- `EMPLOYEE_READ_SELF` resolves the employee row by matching the authenticated
  user's email to `official_email`. `EMPLOYEE_READ_TEAM` walks the
  reporting-manager chain up to 50 levels.
- Aadhaar, PAN, bank details, and file uploads are deliberately out of scope;
  employee documents store metadata and an external URL only.
- Personal values must not be written to application logs or error responses.

## Shift Assignments and Self-Service

- Shift master data is readable with `SHIFT_READ` and writable with
  `SHIFT_WRITE`. Assignment history is readable with `SHIFT_ASSIGNMENT_READ`
  and writable with `SHIFT_ASSIGNMENT_WRITE`; only `TENANT_ADMIN` and
  `HR_ADMIN` hold the write codes by default.
- `SHIFT_SELF_READ` allows an employee to call `GET /api/v1/shifts/me` and to
  read their own employee-scoped assignment history. `ShiftAccessGuard`
  resolves self by matching the authenticated email to
  `emp_employees.official_email` and rejects a different employee ID with
  `403 FORBIDDEN`.
- An account with no linked employee profile receives `404 NOT_FOUND` from
  `/shifts/me`; this is not treated as an empty assignment.
- Shift reads and writes are tenant-scoped. The shift tables use ENABLE + FORCE
  RLS with the standard tenant policy, and composite tenant foreign keys stop
  assignments from referencing another tenant's employee, shift, or assigning
  user.
- Shift times are wall-clock values in the organization-profile timezone only.
  No endpoint accepts a client-supplied timezone, and no shift row stores one
  (D-29).
- Editing a shift does not rewrite assignment history, and a shift with any
  assignment history cannot be deleted; it is deactivated instead (D-28).
- A shift may be scoped to one work location. The location ID is validated
  inside the tenant transaction; a missing or deleted location returns
  `404 WORK_LOCATION_NOT_FOUND` and an inactive location returns
  `400 WORK_LOCATION_INACTIVE` (D-30).
- Assignment enforces the work-location scope. A location-scoped shift cannot
  be assigned to an employee whose `work_location_id` is null or different;
  the API returns `400 WORK_LOCATION_MISMATCH` (D-31).
- Auto-close on reassignment only re-dates the previous open row inside the
  same transaction. It does not disable or weaken the GiST exclusion
  constraint; a same-start-date or otherwise overlapping request still returns
  `409 SHIFT_ASSIGNMENT_OVERLAP` (D-32).

## Attendance and Period Locks

- Attendance records, policy, holidays, regularization requests, and period
  locks are tenant-owned. All six tables use ENABLE + FORCE RLS with the
  standard tenant policy, and composite tenant foreign keys stop attendance
  from referencing another tenant's employee, shift, location, or reviewing
  user.
- Self check-in/check-out resolves the employee from the authenticated email to
  `emp_employees.official_email`. `ATTENDANCE_SELF_READ` permits only the
  caller's own record, summary, and history; a different employee ID is checked
  with `AttendanceAccessGuard` and returns `403 FORBIDDEN`.
- `ATTENDANCE_TEAM_READ` permits records for the caller's direct and indirect
  reports, walking the reporting-manager chain up to 50 levels.
  `ATTENDANCE_READ` is the tenant-wide HR read code.
- `ATTENDANCE_WRITE` is limited to `TENANT_ADMIN` and `HR_ADMIN` by default.
  Manual entry and correction validate the status matrix and write an
  append-only history row in the same transaction. `NOT_MARKED` cannot be set
  manually, and a conflict with an existing record returns
  `409 ATTENDANCE_ALREADY_EXISTS` instead of overwriting it.
- Regularization review requires `ATTENDANCE_REGULARIZATION_REVIEW` plus object
  access: tenant-wide review for `ATTENDANCE_READ`, otherwise only requests
  from direct/indirect reports. Approval is blocked while the period is locked
  and writes a `REGULARIZATION_APPROVED` history row atomically.
- Cancellation requires `ATTENDANCE_REGULARIZATION_SELF_CREATE` plus the same
  object-level self check as check-in, so an employee can cancel only their own
  `PENDING` request. A non-pending request returns `409
  ATTENDANCE_REGULARIZATION_NOT_PENDING`; cancellation writes no history and
  never touches the attendance record.
- Period locks are manual month-level episodes. While a month is locked,
  employee self check-in/check-out, self-service regularization creation, and
  regularization cancellation are rejected with `409
  ATTENDANCE_PERIOD_LOCKED`, and approval is blocked. Authorized HR corrections
  remain possible and are fully audited; this is an intentional exception for
  `ATTENDANCE_WRITE`, not a bypass of RLS. The code checks the `att_period_locks`
  table per mutation; no cached `is_locked` flag exists on attendance rows.
- `att_attendance_history` is append-only. The repository exposes insert/read
  only and a database trigger rejects `UPDATE` and `DELETE`, so history cannot
  be rewritten or removed even by the table owner.
- Attendance lacks biometric, GPS, selfie, face-recognition, device, and
  third-party integrations by design. Check-in/check-out time is server time;
  clients cannot submit an arbitrary self-service timestamp.

## Leave and Attendance Integration

- Leave types, policies, requests, balances, ledger, and approvals are
  tenant-owned. All six tables use ENABLE + FORCE RLS with the standard tenant
  policy, and composite tenant foreign keys stop leave from referencing another
  tenant's employee, leave type, work location, or reviewing user.
- Employee self-service resolves the employee from the authenticated email to
  `emp_employees.official_email`, exactly like attendance and shifts. A
  different employee ID is checked with `LeaveAccessGuard` and returns
  `403 FORBIDDEN`.
- `LEAVE_REQUEST_READ` is the tenant-wide HR scope, `LEAVE_REQUEST_READ_TEAM`
  walks the reporting-manager chain for direct and indirect reports, and
  `LEAVE_REQUEST_SELF_READ` permits only the caller's requests. Balance reads
  apply the same self/team/tenant checks through
  `LEAVE_BALANCE_SELF_READ`, `LEAVE_BALANCE_READ`, and
  `LEAVE_BALANCE_READ_TEAM`.
- Application validates the calendar span (`app.leave.max-request-days`, default
  30), the look-back window (`app.leave.max-lookback-days`, default 90), working
  days after holidays and weekly offs, policy half-day and consecutive-day
  rules, a same-calendar-year range (cross-year requests return `400
  LEAVE_CROSS_YEAR_NOT_ALLOWED`, D-46), overlapping pending/approved requests,
  existing attendance stamps, and non-negative balance. The database GiST
  exclusion constraint and duplicate deduction index remain authoritative
  fallbacks.
- Approval and rejection require `LEAVE_REQUEST_APPROVE` plus object access:
  tenant-wide for HR holders of `LEAVE_REQUEST_READ`, otherwise only requests
  from direct or indirect reports. Both actions also require the caller to be
  actionable for the current workflow stage (PA-08); an assigned manager acting
  out of turn receives `403 LEAVE_STAGE_NOT_ASSIGNED`. Self-approval is rejected
  with `403 LEAVE_SELF_APPROVAL_FORBIDDEN` unless
  `app.leave.allow-self-approval=true` is a deliberate environment decision.
  Stage override requires the explicit `LEAVE_REQUEST_OVERRIDE` permission
  (granted to `TENANT_ADMIN` and `HR_ADMIN` in V83, PA-09); a custom role with
  read and approve does not inherit it.
- Approval is atomic. After checking period locks and attendance conflicts, one
  tenant transaction writes the negative ledger deduction, updates the balance
  cache, converts or creates `ON_LEAVE` attendance rows, writes a
  `LEAVE_APPROVED` history row for each change, marks the request `APPROVED`, and
  appends the approval row. A locked attendance period returns `409
  ATTENDANCE_PERIOD_LOCKED` and rolls back the whole approval. `ON_LEAVE` rows
  never carry check-in or check-out stamps; an existing presence stamp is
  rejected with `409 LEAVE_ATTENDANCE_CONFLICT` rather than overwritten.
- Cancellation requires the same self object check and is limited to a
  `PENDING` request. Rejection and cancellation append an approval row but do not
  touch balances or attendance. Approved cancellation, which would require a
  refund and attendance reversal, is deferred.
- `lev_leave_ledger` and `lev_leave_approvals` are append-only. The repositories
  expose insert/read only and database triggers reject `UPDATE` and `DELETE`.
  Balance rows are a cache recomputed from the ledger, and a database check
  enforces the balance formula.
- Holiday lookup goes exclusively through `HolidayProvider`, implemented by the
  attendance module. Leave never queries `att_holidays` directly, so the tenant
  holiday calendar remains single-sourced.
- Leave does not implement payroll, loss-of-pay, encashment, accrual or
  carry-forward batch execution, expiry, comp-off, multi-stage approval, CSV
  import, or a duplicate holiday calendar.

## Dashboards and Tenant Isolation

- All dashboard endpoints are read-only and authorize with existing read codes:
  `EMPLOYEE_READ`, `EMPLOYEE_READ_SELF`, `EMPLOYEE_READ_TEAM`,
  `ATTENDANCE_READ`, `ATTENDANCE_TEAM_READ`, `ATTENDANCE_SELF_READ`,
  `ATTENDANCE_REGULARIZATION_READ`, `LEAVE_REQUEST_READ`,
  `LEAVE_REQUEST_READ_TEAM`, `LEAVE_REQUEST_SELF_READ`,
  `LEAVE_REQUEST_SELF_CREATE`, `LEAVE_BALANCE_SELF_READ`, and
  `SHIFT_SELF_READ`. No new permission is seeded.
- Role scope is enforced at the endpoint. A manager calling `/dashboard/admin`
  receives `403`, not an admin payload with hidden sections; HR without team
  codes calling `/dashboard/manager` receives `403`. Within a permitted
  endpoint, unpermitted sections are `null` and are never populated by a
  different permission.
- Tenant identity comes only from the JWT `tenant_id` claim. Dashboard queries
  run through `TenantAwareTransactionCallback`, so RLS sees the same
  transaction-local tenant and `polar_runtime` remains NOBYPASSRLS. The
  manager recursive CTE also carries an explicit tenant predicate as defense in
  depth and caps recursion at 50.
- Dashboard DTOs expose aggregates and already-visible identity fields. The
  employee view exposes only the caller's own profile, shift, attendance,
  balances, and requests; it cannot accept another employee ID. The manager
  view exposes only the caller's reporting chain. The platform view exposes
  tenant registry fields only.
- No employee profile linked to the authenticated account returns `404` with
  `{"canLink": false}`; the response deliberately omits identifiers so it does
  not disclose whether a matching employee exists elsewhere.
- Dashboard queries are aggregate reads with no per-employee loop except the
  single recursive team CTE. They add no caching layer, materialized view,
  export, notification, or `audit_logs` table. Recent activity reads the
  existing append-only histories and leave approvals, capped at 20.

## Pre-Authentication Lookup Functions

Login, refresh, email verification, and password reset arrive before a tenant
context exists. RLS on the tenant-owned auth tables would otherwise make the
lookup impossible. Migration V7 adds four narrow `SECURITY DEFINER` functions
that perform exact-match lookups only:

- `polar_auth.fn_lookup_login_user(email)`
- `polar_auth.fn_lookup_refresh_token(token_hash)`
- `polar_auth.fn_lookup_email_verification(token_hash)`
- `polar_auth.fn_lookup_password_reset(token_hash)`

They are owned by `polar_auth_lookup`, a `NOLOGIN`, `NOSUPERUSER`,
`NOCREATEDB`, `NOCREATEROLE`, `BYPASSRLS` role. `polar_runtime` is **not** a
member of that role and receives only `EXECUTE`; `PUBLIC` has no execute
privilege. The functions do not expose password hashes or tokens beyond the
row required by the caller.

## Database Roles

Phase 3 introduced three PostgreSQL roles, still used unchanged in Phase 8:

- **`polar_app`** — Flyway migration owner. Creates schemas, tables, roles,
  and grants. Used only at startup for migrations. Has full DDL rights.
- **`polar_runtime`** — Application runtime role. `NOSUPERUSER NOBYPASSRLS
  NOCREATEDB NOCREATEROLE`. Used by Spring Boot for all runtime queries.
  **Cannot bypass RLS.**
- **`polar_auth_lookup`** — `NOLOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE
  BYPASSRLS` owner of the four pre-authentication lookup functions. It has
  `BYPASSRLS` so the functions can read tenant-owned auth rows before tenant
  context exists. It cannot log in and owns nothing else.

**Why the split exists:** if the application connected as `polar_app` (a
superuser-equivalent role), RLS policies would be silently bypassed because
`BYPASSRLS` is the default for superusers and role owners. By forcing runtime
traffic through `polar_runtime` with `NOBYPASSRLS`, RLS applies to every
runtime query. The migration role is never used for application traffic.

Seven environment variables are required and validated at startup:

| Variable | Role | Purpose |
|----------|------|---------|
| `DB_URL` | both | JDBC connection URL |
| `DB_USERNAME` | `polar_app` | Migration owner username |
| `DB_PASSWORD` | `polar_app` | Migration owner password |
| `APP_DB_RUNTIME_USERNAME` | `polar_runtime` | Runtime role username |
| `APP_DB_RUNTIME_PASSWORD` | `polar_runtime` | Runtime role password |
| `JWT_SECRET` | application | HS256 signing secret, at least 32 bytes |
| `APP_ENCRYPTION_MASTER_KEY` | application | Base64-encoded 32-byte AES-256 master key |

## Platform Admin Bootstrap and Seed Guard

`V82__disable_committed_platform_admin.sql` resets the platform admin row to
the non-credential placeholder (`email='platform.admin@polar.local'`,
`password_hash='CHANGE_ME_AT_RUNTIME'`). The credential that V71 committed is
removed; treat it as compromised.

`PlatformAdminPasswordBootstrap` runs at highest precedence and synchronizes the
seeded administrator from the environment on every startup. It sets the email
from `APP_PLATFORM_ADMIN_EMAIL` (default `platform.admin@polar.local`) and
replaces the hash with a BCrypt hash of `APP_PLATFORM_ADMIN_PASSWORD` when it
does not match. It runs before `PlatformAdminSeedGuard`.

On the `prod` profile, `PlatformAdminSeedGuard` **refuses to start the
application** if the seeded platform admin still has
`password_hash = 'CHANGE_ME_AT_RUNTIME'`. This ensures a production deployment
cannot run with the migration placeholder. `APP_PLATFORM_ADMIN_PASSWORD` is
optional in dev/test but must be supplied for a production deployment that
still has the placeholder.

## Demo Tenant Seeding

`DemoTenantSeeder` is opt-in: `app.demo.seed-enabled` (`DEMO_SEED_ENABLED`)
defaults to `false` and only local start scripts enable it (PA-02). The demo
password comes from `DEMO_ADMIN_PASSWORD`; no password is stored as a source
constant. If seeding is enabled but the password is blank, the seeder logs an
error and skips provisioning. Re-running the seeder only inserts missing demo
attendance rows, so HR corrections and self punches are preserved (PA-07).

## Dev/Test-Only Tenant Header

`TenantContextFilter` accepts `X-Tenant-ID` (and the legacy
`X-Test-Tenant-Id`) **only when** `app.tenant.test-header.enabled=true`, which
is true in `dev`/`test` and false in `prod`. The filter is not installed in the
production security chain.

In `prod`, `TenantHeaderRejectionFilter` rejects either header outright with
`400 TENANT_HEADER_NOT_ALLOWED`. Production tenant context comes exclusively
from the JWT `tenant_id` claim. Even in dev/test, a header cannot override an
authenticated JWT tenant because the JWT filter opens the context first and
`TenantContextFilter` skips when the context is already open.

## Development Email Capture

`GET /api/v1/auth/dev/email-links` is available only in non-`prod` profiles
when `app.email.capture-enabled=true`, and only to loopback callers. It returns
captured verification/reset links for local Playwright tests and returns `404`
in every other environment. It is never enabled in production.

## Input Validation and Error Handling

- Backend request DTOs use Jakarta Validation.
- Frontend forms use React Hook Form with Zod.
- Errors are returned as `code`, `message`, and `correlationId` without stack
  traces or sensitive values.
- Correlation IDs support diagnosis without exposing internals.
- Authentication failures return generic messages and do not reveal whether an
  email exists, except for the explicit lock response.

## SQL Injection

- Spring Data JPA / Hibernate parameterized queries are used.
- Raw SQL with string concatenation is prohibited.
- The pre-authentication lookup functions are parameterized SQL functions with
  a fixed `search_path`.

## CORS

- CORS is restricted to explicitly configured origins.
- Local development allows `http://localhost:15173` only.
- Production origins must be set through `CORS_ALLOWED_ORIGINS`; wildcard
  origins are not acceptable for production.
- Credentials are allowed so the refresh cookie can be sent from the frontend
  origin.

## Actuator and API Documentation Exposure

- The `dev` profile exposes `/actuator/health`, `/actuator/info`,
  `/v3/api-docs`, and `/swagger-ui` for local development.
- The `prod` profile exposes only `/actuator/health`. Springdoc API docs and
  Swagger UI are disabled, and their paths are denied by Spring Security.
- `/actuator/health` returns only `{"status":"UP"}` in both profiles; health
  details are not exposed publicly.
- `app.security.public-api-docs` drives the Spring Security allowlist so the
  same configuration class is safe in both profiles.

## Secrets

- Seven backend environment variables are required:
  `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `APP_DB_RUNTIME_USERNAME`,
  `APP_DB_RUNTIME_PASSWORD`, `JWT_SECRET`, `APP_ENCRYPTION_MASTER_KEY`.
- `APP_PLATFORM_ADMIN_EMAIL` (default `platform.admin@polar.local`),
  `APP_PLATFORM_ADMIN_PASSWORD`, `APP_PLATFORM_MFA_REQUIRED` (default `true`),
  `FRONTEND_BASE_URL`, `MAIL_*`, and
  `CORS_ALLOWED_ORIGINS` are configured per environment. The local stack
  requires `APP_PLATFORM_ADMIN_PASSWORD` because V82 removed the committed
  platform-admin credential; the bootstrap synchronizes the email and BCrypt
  hash on every startup.
- `APP_ENCRYPTION_MASTER_KEY` is the 32-byte base64 AES master key and is
  required in every profile; startup fails when it is blank, malformed, does not
  decode to 32 bytes, or equals the previously committed development key, which
  is rejected everywhere.
- `SCHEDULER_ENABLED` defaults to `false`; the `SCHEDULER_*_CRON` variables
  configure the six per-tenant jobs. `DEMO_SEED_ENABLED` and
  `DEMO_ADMIN_PASSWORD` are used only for non-production demo seeding.
- `RATE_LIMIT_TRUSTED_PROXIES` lists the reverse-proxy IPs allowed to supply
  `X-Forwarded-For`; leave empty when clients connect directly.
- `DEMO_ADMIN_PASSWORD` is required only when non-production demo seeding is
  explicitly enabled.
- The startup profile assertion (SEC-005) fails fast when prod-only flags
  (`server.ssl.enabled` or `app.auth.refresh-cookie-secure`) are enabled under a
  non-`prod` profile; the `prod` profile accepts them and warns when TLS is
  terminated at a proxy.
- Startup fails fast with a message listing every missing required variable;
  there are no credential fallbacks.
- Database passwords and JWT secrets are supplied through environment variables
  or local `.env` files.
- `.env` files are ignored by Git.
- Secrets are never committed, logged, or exposed to the frontend. Frontend
  environment variables must not contain database or JWT secrets.

## Logging

- Passwords, access tokens, refresh tokens, and secrets are never logged.
- The `EMAIL_LINK` logger writes raw verification/reset links only in dev/test.
- Failed-login audit rows store email, IP address, timestamp, success flag, and
  a short failure reason. They never store the attempted password.
- Authorization failures log the correlation id and a generic reason.

## Transport and Production Hardening

- Development uses HTTP on localhost. Production requires HTTPS and sets
  `Secure` on the refresh cookie.
- `SecurityHeadersFilter` is always active. It sets CSP (prod only; allows
  Razorpay Checkout domains and Google Fonts with `default-src 'self'`),
  `X-Frame-Options: DENY`, `X-Content-Type-Options: nosniff`,
  `Referrer-Policy: strict-origin-when-cross-origin`, and a minimal
  `Permissions-Policy`. HSTS is emitted only when the `prod` profile is active.
- TLS can terminate at the reverse proxy (recommended) or in Spring. In Spring,
  set `TLS_ENABLED=true`, `TLS_CERT_PATH`, and `TLS_KEY_PATH`; otherwise leave
  `TLS_ENABLED=false` and let the proxy set `X-Forwarded-Proto`.
- `RateLimitFilter` is in-memory and per instance. A multi-instance deployment
  must enforce an equivalent limit at the proxy or shared edge; see
  `docs/OPERATIONS.md`.
- The production mail provider requires `MAIL_HOST`, `MAIL_PORT`,
  `MAIL_USERNAME`, `MAIL_PASSWORD`, and `MAIL_FROM`; SMTP auth and STARTTLS are
  enabled. Startup fails fast when required values are missing.
- Backups are compressed custom-format dumps produced and verified by
  `database/backup.sh`. Encryption at rest and off-host retention remain
  operator responsibilities; the scripts never print credentials.

## Audit Logging

- Security- and business-relevant actions are recorded in
  `polar_audit.audit_events`.
- Audit rows are append-only; a trigger rejects `UPDATE` for every role and
  rejects `DELETE` unless the transaction-local `app.audit_purge` flag is `on`.
  The only setter is the per-tenant `AUDIT_RETENTION` job (V30,
  `AUDIT_RETENTION_DAYS`, default 365), which deletes that tenant's expired rows
  in batches and audits the purge as `AUDIT_RETENTION_PURGE`. Security and
  workflow actions (`AuditRetentionJob.EXEMPT_ACTIONS`) are excluded from the
  short purge and are recorded in the run metadata as `exemptActions`
  (GAP-M10-07). Platform-level
  events (`tenant_id IS NULL`) are not purged by a tenant job. No tenant
  interface exposes update or delete.
- Each row records `actor_type` as `USER` (tenant user), `SYSTEM` (scheduled
  job or system bootstrap), or `PLATFORM_ADMIN`, plus the actor id when one
  exists.
- Tenant events require `app.tenant_id`. Platform events carry
  `tenant_id = NULL` and are visible only when the transaction sets
  `app.is_platform_admin = 'true'`, which only the `PLATFORM_ADMIN` read path
  does (V27). Neither audience can read the other's rows, at the API or the
  database layer.
- Metadata is a small snapshot. Password, token, cookie, secret, email, phone,
  address, birth-date, salary, Aadhaar, and PAN keys are filtered before the
  insert; callers must still pass the minimum necessary.

## Security Rules

1. Never trust client-supplied tenant or identity identifiers.
2. Never log passwords, tokens, or unnecessary personal data.
3. Never commit secrets or `.env` files.
4. Always use parameterized queries.
5. Always validate input on the backend.
6. Always scope tenant data to the authenticated tenant.
7. Always use DTOs rather than exposing JPA entities.
8. Always return errors without leaking internal details.
9. Always hash refresh, verification, and reset tokens at rest.
10. Always rotate refresh tokens and revoke the whole family on reuse.
11. Authorize tenant business endpoints with permission codes (`hasAuthority`),
    never with role names.
12. Never include personal employee fields in list or team responses; expose
    them only through permission-checked detail views.
13. Reject requests without a tenant claim from tenant HR endpoints, including
    platform-administrator tokens.
14. Scope self-service shift reads to the authenticated employee; never accept a
    client-supplied employee identity as proof of self access.
15. Do not accept a per-shift timezone; resolve shift times in the tenant's
    organization-profile timezone.
16. Enforce shift work-location scope on the backend at assignment time; never
    rely on client-side filtering or option disabling.
17. Keep the assignment GiST exclusion constraint authoritative; auto-close
    may re-date the prior open range but must never bypass the overlap check.
18. Scope attendance self-service to the authenticated employee; never accept a
    client-supplied employee identity as proof of self access.
19. Treat attendance history as append-only; never expose update or delete
    operations for it.
20. Keep period locks enforced on the backend for employee self-service while
    requiring authorized HR corrections to write history.
21. Never derive attendance from biometric, GPS, selfie, device, or third-party
    data; Phase 6 records only server-timed or explicitly authorized HR
    entries.
22. Billing: Razorpay TEST keys and the webhook secret come from environment
    variables only (`RAZORPAY_KEY_ID`, `RAZORPAY_KEY_SECRET`,
    `RAZORPAY_WEBHOOK_SECRET`) and are never logged, stored or returned. The
    server sets every amount in integer paise; the client cannot change it
    (`400 AMOUNT_MISMATCH`). Subscriptions activate only after server-side
    signature and (for Razorpay) gateway payment verification. The webhook
    path is public in SecurityConfig and is authenticated by HMAC-SHA256 over
    the raw request body before JSON parsing; events are de-duplicated by
    event ID. Card, bank and UPI credentials are never stored.
23. Billing access: tenant billing uses the JWT tenant only and remains
    reachable while locked so a tenant can pay; cross-tenant order/invoice ids
    return `404`. Platform billing reads are limited to Owner, Billing and
    Auditor; offline payments, refunds and reconciliation are Owner/Billing
    with step-up on writes. Legal review sign-off is Owner-only with step-up,
    stored append-only with a database trigger and audited.
24. Live payments stay disabled until the Owner confirms billing settings.
    Simulated payments are off by default, require `BILLING_SIMULATION_ENABLED=true`
    plus an explicit `BILLING_SIMULATED_SECRET`, and are refused under `prod`.
    Without a gateway and without simulation, tenants can pay only by offline
    bank transfer recorded by the platform. Never invent a GSTIN, address, tax
    rate or legal approval; with no supplier GSTIN, no tax is charged and the
    document is not a Tax Invoice.
