# Architecture

## System Shape

Polar HRMS is a **Modular Monolith**:

- One Spring Boot backend (Java 21) exposing a versioned REST API.
- One React + TypeScript frontend built with Vite.
- One PostgreSQL 17 database running in Docker Compose.
- Backend and frontend run on the host during development.

Business modules will be added inside the single backend deployment. They must not
be split into microservices. Each module owns its controllers, services, repositories,
entities, DTOs, and validation.

## Repository Layout

```text
backend/                 Spring Boot application (Maven)
database/                PostgreSQL 17 Docker Compose configuration
docs/                    Implementation documentation
frontend/                React application (Vite)
```

## Backend Package Layout

Package root: `com.polar.hrms`

Current package layout (through Phase 9):

```text
com.polar.hrms
  PolarHRMSApplication.java
  att/
    controller/   AttendanceController, AttendanceRegularizationController,
                  AttendancePolicyController, AttendanceHolidayController,
                  AttendancePeriodLockController
    dto/          Check-in/out, manual entry, correction, record, summary,
                  regularization, policy, holiday, lock, and history DTOs
    entity/       AttendanceRecord, AttendancePolicy, AttendanceHoliday,
                  AttendanceRegularizationRequest, AttendancePeriodLock,
                  AttendanceHistory
    mapper/       AttendanceMapper
    repository/   Spring Data repositories; the history repository is
                  insert/read only
    service/      AttendanceRecordService, AttendanceRegularizationService,
                  AttendancePolicyService, AttendanceHolidayService,
                  AttendancePeriodLockService, AttendanceCalculationService,
                  AttendanceAccessGuard
    validation/   AttendanceValidation
  audit/
    controller/   AuditController (tenant and platform audit reads)
    dto/          AuditEventResponse
    entity/       AuditEvent
    repository/   AuditEventRepository (insert/read only)
    service/      AuditService (transactional append-only writes and
                  safe-metadata filtering)
  auth/
    controller/   TenantRegistrationController, AuthController (including
                  POST /auth/onboarding), DevEmailCaptureController
    dto/          Registration, login, refresh, me, verification, reset, and
                  onboarding DTOs
    entity/       RefreshToken, EmailVerification, PasswordReset, LoginAttempt
    exception/    Auth-specific error codes
    repository/   JPA repositories + AuthLookupRepository (pre-auth functions)
    service/      AuthService, AuthLoginAttemptService, PasswordPolicy,
                  EmailService, LoggingEmailService, SmtpEmailService,
                  EmailCaptureService
  common/
    audit/        AuditActor
    dto/          PageResponse
    holiday/      HolidayProvider (cross-module holiday contract)
    persistence/  BaseTenantEntity (mandatory tenant columns)
  config/         JwtProperties, StartupConfigValidator, OpenAPI configuration
  dashboard/
    controller/   DashboardController (four read-only GET endpoints)
    dto/          Admin, manager, employee, and platform dashboard responses,
                  section records, and recent-activity/tenant DTOs
    mapper/       DashboardMapper
    service/      AdminDashboardService, ManagerDashboardService,
                  EmployeeDashboardService, PlatformDashboardService,
                  DashboardAccessGuard, EmployeeLinkRequiredException
  emp/
    controller/   EmployeeController, EmployeeAddressController,
                  EmployeeContactController, EmployeeDocumentController
    dto/          Employee detail/summary/request/status, address, contact,
                  document DTOs
    entity/       Employee, EmployeeAddress, EmployeeContact, EmployeeDocument
    mapper/       EmpMapper
    repository/   Spring Data repositories
    service/      EmployeeService, EmployeeAddressService, EmployeeContactService,
                  EmployeeDocumentService, EmployeeAccessGuard,
                  EmployeeCodeGenerator, EmployeeViewAssembler,
                  EmployeeUserProvisioningService, EmployeeHistoryRecorder,
                  EmployeeHistoryService
    validation/   EmpValidation
  exception/      Global exception handling and error responses
  lev/
    config/       LeaveProperties (request window and self-approval)
    controller/   LeaveTypeController, LeavePolicyController,
                  LeaveRequestController, LeaveBalanceController
    dto/          Leave type/policy/apply/preview/request/review/cancel,
                  balance, ledger, approval, and initialize DTOs
    entity/       LeaveType, LeavePolicy, LeaveRequest, LeaveBalance,
                  LeaveLedger, LeaveApproval
    mapper/       LeaveMapper
    repository/   Spring Data repositories; ledger and approval repositories
                  are insert/read only
    service/      LeaveTypeService, LeavePolicyService, LeaveRequestService,
                  LeaveBalanceService, LeaveWorkingDayService,
                  LeaveAttendanceSyncService, LeaveAccessGuard
    validation/   LeaveValidation
  org/
    controller/   OrganizationProfileController, DepartmentController,
                  DesignationController, BranchController, WorkLocationController,
                  EmploymentTypeController
    dto/          Profile and master-data request/response DTOs
    entity/       OrganizationProfile, Department, Designation, Branch,
                  WorkLocation, EmploymentType
    mapper/       OrgMapper
    repository/   Spring Data repositories
    service/      OrganizationProfileService, DepartmentService,
                  DesignationService, BranchService, WorkLocationService,
                  EmploymentTypeService, OrgReferenceGuard
    validation/   OrgValidation
  observability/
    CorrelationIdFilter, HrmsMetrics, ScheduledJobsHealthIndicator
  platform/
    config/       PlatformAdminSeedGuard
    controller/   PlatformTenantController
    dto/          PlatformTenantSummary, TenantStatusUpdateRequest
    entity/       PlatformUser
    repository/   PlatformUserRepository
    service/      PlatformTenantService, PlatformAdminPasswordBootstrap
  security/
    SecurityConfig, AuthenticatedUser, TokenHasher, TenantHeaderRejectionFilter,
    SecurityHeadersFilter, RateLimitFilter
    jwt/          JwtService, JwtAuthenticationFilter, JwtValidationException
  shift/
    controller/   ShiftController, EmployeeShiftAssignmentController
    dto/          Shift request/response, assignment request/response,
                  current-shift and self-service DTOs
    entity/       Shift, ShiftWorkingDay, ShiftAssignment
    mapper/       ShiftMapper, ShiftViewAssembler
    repository/   Spring Data repositories
    service/      ShiftService, ShiftAssignmentService, ShiftAccessGuard
    validation/   ShiftValidation
  scheduler/
    config/       ScheduledJobsProperties, SchedulerConfig
    controller/   SchedulerController (manual per-tenant trigger)
    entity/       JobRun
    repository/   JobRunRepository
    service/      TenantJobRunner, TenantJob, ScheduledJobTrigger,
                  AutoAbsentJob, LeaveAccrualJob
  tenant/
    dto/          Registration request/response DTOs
    entity/       Tenant, TenantUser, TenantStatusHistory
    repository/   Spring Data repositories
    service/      TenantService (registration + provisioning)
    TenantContext, TenantContextFilter, TenantAwareTransactionCallback,
    PlatformAdminTransactionCallback
```

Phase 2 added tenant registration and the tenant/user/role model. Phase 3 adds
the auth module, JWT security, platform tenant administration, and the
pre-authentication lookup path. Phase 4 adds the `org` and `emp` modules plus
shared tenant persistence helpers. Phase 5 adds the `shift` module for shift
definitions, weekly working days, and effective-dated employee assignments.
Phase 6 adds the `att` module for daily attendance, policy and holiday
configuration, regularization requests, append-only attendance history, and
manual period locks. Phase 7 adds the `lev` module for leave types, policies,
requests, approval, balances, and the transactional ledger, plus a shared
`HolidayProvider` contract that keeps the leave module independent of the
attendance holiday tables. Phase 8 adds the `dashboard` module of read-only,
permission-gated aggregate endpoints. Phase 9 adds the `audit` module
(append-only events with separate tenant and platform reads), the `scheduler` module (per-tenant auto-absent and
leave-accrual jobs), employee account provisioning in `emp`, the onboarding
endpoint in `auth`, and the observability helpers. The audit module and
scheduler module were added in Phase 9. No further business modules are
planned for the initial release; the out-of-scope items in README §1.3 remain
out of scope.

A module will use a consistent internal structure when it is introduced:

```text
module/
  controller/
  service/
  repository/
  entity/
  dto/
  mapper/
  validation/
```

Controllers stay thin; business logic belongs in services; JPA entities are never
returned directly from APIs.

## Frontend Layout

```text
frontend/src/
  auth/         AuthContext, ProtectedRoute, in-memory token store
  hooks/        TanStack Query hooks
  layouts/      AuthLayout and DashboardLayout
  modules/
    auth/       Login, registration, forgot/reset password, verify email
    dashboard/  Role-aware dashboards (admin, manager, employee, platform)
    employees/  Directory, create/edit, detail, self/team, subresources
    attendance/ My attendance, regularization, HR records, review, policy,
                holidays, and period locks
    leave/      My leave, approvals, leave types, policies, and balances
    org/        Organization profile and master-data pages
    platform/   Platform tenant administration
    shifts/     Shift list/create/edit/detail, employee panel, My Shift
  routes/       React Router route definitions
  services/     Axios API client + refresh interceptor
  types/        Shared TypeScript types
```

Public routes are `/login`, `/register`, `/forgot-password`,
`/reset-password`, and `/verify-email`. Everything under `/dashboard` is
protected. Dashboard navigation is permission-aware: organization and employee
  sections appear only when the user holds the matching read permission, shift
links appear with `SHIFT_READ` / `SHIFT_SELF_READ`, attendance links appear with
the matching attendance permission, and leave links appear with the matching
leave permission, while platform administrators see the tenant registry. The
Dashboard nav item is always visible and `/` renders the highest-privilege
dashboard for the signed-in user: platform, tenant admin/HR, manager, then
employee. The dashboards are read-only and do not add navigation sub-items.
Page-level route guards show an access-denied panel for direct URLs outside the
user's permissions.

Phase 10 replaced the shell with permission-filtered groups (Mine, People, Time,
Organization, Platform, System), an accessible mobile drawer, account menu,
breadcrumbs, skip link, and a persisted collapsed rail
(`polar.sidebar.collapsed`). Fifteen shared UI primitives live under
`components/ui/` (including `DataTable`, `Tabs`, `Drawer`, `Toast`,
`ConfirmDialog`, `Menu`, `Tooltip`, `SearchInput`, `StatCard`, `ChartCard`).
Dashboard routes are code-split with `React.lazy` (34 page entries) behind one
`<Suspense>` boundary in `DashboardLayout`; auth pages stay eager. Dashboard
charts are dependency-free CSS bars with text summaries; no chart library is
used. Phases 11–16 add the platform masters/plans/settings, organization
structure/chart, advanced time and leave screens, notification override
settings, and the roles and permissions page to the frontend module set.

## Tenant Strategy

**Shared PostgreSQL database + shared schema + `tenant_id` isolation.**

- A tenant is an independent organization using the same application and database.
- Every tenant-owned business table includes a non-null `tenant_id`.
- `tenant_id` is derived only from authenticated server-side identity. A
  client-supplied tenant identifier is never trusted.
- Every tenant-owned query is scoped to the authenticated tenant.
- Unique business keys are tenant-scoped (`tenant_id` is part of the index).
- Composite foreign keys include `tenant_id` when the reference stays inside the
  same ownership boundary.
- PostgreSQL Row-Level Security (RLS) is applied as defense in depth, in addition
  to application-level filtering.

**Current state (Phase 9 delivered):**
- **Tenant-owned tables (RLS-protected):** `tenant_users`,
  `tenant_status_history`, `iam_user_role_assignments`,
  `auth_refresh_tokens`, `auth_email_verifications`, `auth_password_resets`,
  `org_organization_profiles`, `org_departments`, `org_designations`,
  `org_branches`, `org_work_locations`, `org_employment_types`,
  `emp_employees`, `emp_employee_addresses`, `emp_employee_contacts`,
  `emp_employee_documents`, `emp_employee_history`, `shift_shifts`,
  `shift_working_days`, `shift_assignments`, `att_policies`, `att_holidays`,
  `att_records`, `att_attendance_history`, `att_regularization_requests`,
  `att_period_locks`, `lev_leave_types`, `lev_leave_policies`,
  `lev_leave_requests`, `lev_leave_balances`, `lev_leave_ledger`,
  `lev_leave_approvals`, `audit_events` (tenant rows), `sys_job_runs` (tenant
  rows)
- **Nullable-tenant exceptions (RLS-protected):** `audit_events` and
  `sys_job_runs` also hold platform rows where `tenant_id IS NULL`. Audit
  platform rows require the transaction-local `app.is_platform_admin` flag;
  job-run platform rows remain visible without a tenant setting. Tenant
  sessions never see platform rows from either table.
- **Global tables (no RLS, shared across tenants):** `iam_roles`,
  `iam_permissions`, `iam_role_permissions`
- **Platform-scoped tables (no RLS, platform service only):**
  `tenant_tenants`, `sys_platform_users`, `sys_app_settings`
- **Pre-authentication audit table (no RLS):** `auth_login_attempts`

The `tenant_tenants` table is a registry table accessed only by platform services
and is not RLS-protected. All other tenant-scoped tables have RLS ENABLE + FORCE
with policies based on `current_setting('app.tenant_id', true)::uuid`.

Phase 9 adds two new tables (`polar_audit.audit_events`,
`polar_sys.sys_job_runs`) and three new columns
(`emp_employees.tenant_user_id`, `att_policies.auto_absent_window_hours`,
`lev_leave_policies.last_accrual_run_at`) via migrations V24–V26. V27 hardens
the audit platform policy. Audit events are append-only. `sys_job_runs` rows are
mutable exactly once, from `RUNNING` to a terminal status, and append-only
after that. All new tenant-owned tables carry the standard RLS policy. The
audit table has an additional policy for platform events (`tenant_id IS NULL`)
that requires the transaction-local `app.is_platform_admin` flag, as described
in the Audit Module section below.

## Schema per Module

PostgreSQL schemas organize tables by module inside the shared database. This is
**not** schema-per-tenant isolation; tenants share the same schemas and are
separated by `tenant_id`.

- Logical schema name: `POLAR_<MODULE>` (stored lowercase by PostgreSQL).
- Table name: `<MODULE>_<ENTITY_PLURAL>`.
- Primary key: `<ENTITY_SINGULAR>_ID`.
- Schema ownership follows the module, not the tenant.

Examples:

| Module | Schema | Table | Primary key |
| --- | --- | --- | --- |
| Platform | `POLAR_SYS` | `SYS_APP_SETTINGS` | `SETTING_ID` |
| Tenant | `POLAR_TENANT` | `TENANT_USERS` | `TENANT_USER_ID` |
| Auth | `POLAR_AUTH` | `AUTH_REFRESH_TOKENS` | `TOKEN_ID` |
| Shift | `POLAR_SHIFT` | `SHIFT_SHIFTS` | `SHIFT_ID` |
| Attendance | `POLAR_ATT` | `ATT_RECORDS` | `ATTENDANCE_ID` |
| Leave | `POLAR_LEV` | `LEV_LEAVE_REQUESTS` | `LEAVE_REQUEST_ID` |

See [DATABASE_DESIGN.md](DATABASE_DESIGN.md) for the mandatory common columns and
constraint rules.

## Database Migrations

**PostgreSQL 17 is locked. Flyway is required.**

- Compose runs `postgres:17`; no downgrade to 14, 15, or 16 is allowed.
- Flyway owns every schema change. Migrations live in
  `backend/src/main/resources/db/migration/` and are named
  `V{version}__{description}.sql`.
- PostgreSQL 17 support is provided by the
  `org.flywaydb:flyway-database-postgresql` runtime dependency. If Flyway reports
  an unsupported PostgreSQL 17 database, the dependency is fixed — never the
  database version.
- No `DatabaseInitializer`, manual DDL bootstrap, or ad-hoc schema creation exists.
- Hibernate schema generation is not used (`ddl-auto` is not configured), so the
  database schema comes only from Flyway.
- Phase 1 migration `V1__create_foundation_schema.sql` creates the module schemas
  and no business tables. Flyway's `flyway_schema_history` table is the migration
  record; no custom `schema_meta` table is needed.
- Flyway placeholders use `#{...}` (configured in `application.yml`), not
  `${...}`, so they cannot collide with Spring property resolution. The runtime
  password is passed as `spring.flyway.placeholders.runtimePassword` and V6
  writes `PASSWORD '#{runtimePassword}'`. Do not put placeholder text in
  migration comments; Flyway substitutes inside comments too (Phase 13 RCA).
- The bash launcher strips a trailing carriage return from `.env` values because
  `backend/.env` uses CRLF on Windows. Both launchers pre-flight the
  `polar_runtime` login before starting Java on an existing database; on a
  fresh volume V6 creates the role first.
- Flyway is forward-only. The expand → backfill → switch → contract policy and
  the restore-drill requirement are in `OPERATIONS.md` (DB-002). If a local
  database reports a checksum mismatch or history that no longer matches the
  migration files, reset the local volume with `docker compose down -v` in
  `database/` and reapply V1–V145; never edit an applied migration.

## Row-Level Security Approach

Phase 2 delivered RLS on the tenant/user/role tables; Phase 3 extended the same
model to the auth tables, Phase 4 applies it to all organization and employee
tables, Phase 5 applies it to the three shift tables, and Phase 6 applies it to
the six attendance tables:

1. `ENABLE ROW LEVEL SECURITY` and `FORCE ROW LEVEL SECURITY` on every tenant-owned table.
2. Tenant policy uses `tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid`.
3. Tenant context set per transaction with `set_config('app.tenant_id', ?, true)` (transaction-local), never a session-global `SET`.
4. Application connects as `polar_runtime` role: `NOSUPERUSER NOBYPASSRLS NOCREATEDB NOCREATEROLE`. The Docker bootstrap user (`polar_app`) is a local development administrator only; Phase 2 introduced the restricted runtime role.
5. Automated tests prove cross-tenant reads and writes fail for every module before that module is considered complete.

Pre-authentication operations (login, refresh, verify, reset) cannot open a
tenant context before the user or token is known. Migration V7 therefore adds
four narrow `SECURITY DEFINER` lookup functions owned by
`polar_auth_lookup` (`NOLOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE BYPASSRLS`).
The runtime role can only `EXECUTE` these exact-match functions; it is not a
member of the lookup role. See DATABASE_DESIGN.md and SECURITY.md for details.

## Credential Split

Phase 2 introduced a strict credential split between database roles; Phase 3
adds a narrow pre-authentication lookup role:

- **`polar_app`** — Flyway migration owner. Owns schemas, runs all DDL, creates
  roles, grants privileges. Used only for migrations at startup.
- **`polar_runtime`** — Application runtime role. `NOSUPERUSER NOBYPASSRLS
  NOCREATEDB NOCREATEROLE`. Used by the Spring Boot application for all
  runtime queries. Cannot bypass RLS.
- **`polar_auth_lookup`** — `NOLOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE
  BYPASSRLS` owner of the four pre-authentication lookup functions. It cannot
  log in and is not used for application traffic; the runtime role receives
  only `EXECUTE` on those functions.

**Seven required environment variables** (validated at startup by
`StartupConfigValidator`; fail-fast names every missing one):

| Variable | Role | Purpose |
|----------|------|---------|
| `DB_URL` | both | JDBC connection URL |
| `DB_USERNAME` | `polar_app` | Migration/user owner credentials |
| `DB_PASSWORD` | `polar_app` | Migration/user owner credentials |
| `APP_DB_RUNTIME_USERNAME` | `polar_runtime` | Runtime role username |
| `APP_DB_RUNTIME_PASSWORD` | `polar_runtime` | Runtime role password |
| `JWT_SECRET` | application | HS256 signing secret, at least 32 bytes |
| `APP_ENCRYPTION_MASTER_KEY` | application | Base64-encoded 32-byte AES-256 master key, required in every profile |

The isolated stack ports are also defined once in root `.env`:
`DB_PORT=5440`, `BACKEND_PORT=18080`, `FRONTEND_PORT=15173` and
`MANAGEMENT_PORT=19090`.

`PlatformAdminPasswordBootstrap` synchronizes the platform admin email from
`APP_PLATFORM_ADMIN_EMAIL` (default `platform.admin@polar.local`) and the
password hash from `APP_PLATFORM_ADMIN_PASSWORD` on startup; V82 resets the
previously committed V71 credential to the placeholder. The password is optional
in dev/test but must be supplied for a production deployment that still has the
placeholder hash. The backend fails fast at startup if any required variable is
missing or empty; there are no credential fallbacks.

## Tenant Context Propagation

Three components manage tenant context end-to-end:

1. **`JwtAuthenticationFilter`** — Validates the bearer access token, builds an
   `AuthenticatedUser`, sets the Spring Security context, and opens
   `TenantContext` from the JWT `tenant_id` claim. A client header cannot
   override it.
2. **`TenantContextFilter`** — `OncePerRequestFilter` installed only outside
   `prod`. When no JWT context is already open and
   `app.tenant.test-header.enabled=true`, it accepts `X-Tenant-ID` (or legacy
   `X-Test-Tenant-Id`) for manual testing. In `prod` the filter is not
   installed; `TenantHeaderRejectionFilter` returns `400` if either header is
   present.
3. **`TenantAwareTransactionCallback`** — Executes a callback inside a
   transaction where `set_config('app.tenant_id', ?, true)` is called with the
   tenant ID from `TenantContext`. This sets the RLS context
   **transaction-locally** (the `true` flag means `is_local = true`), so it
   never leaks across transactions or connections.

## Attendance Flow

Phase 6 attendance is built around one live `att_records` row per employee per
attendance date. The attendance date is the date the shift starts (D-33): an
overnight shift that starts on 2026-01-01 and ends on 2026-01-02 is stored with
`attendance_date = 2026-01-01`, and a 00:30 check-in during the tail of
yesterday's overnight shift is attributed to yesterday. The derivation reads the
shift assignment in force on the *previous* calendar day (not the current day),
so a night-to-day shift switch or a check-in immediately after a weekly off is
attributed correctly.

1. **Check-in** resolves the employee from the JWT email, derives the attendance
   date, rejects a locked period or an existing live record, snapshots the
   expected shift window and break minutes, and records the server time with
   source `SELF`. A second check-in with an open record returns `409
   ATTENDANCE_ALREADY_CHECKED_IN`; a completed record for the date returns `409
   ATTENDANCE_ALREADY_EXISTS`.
2. **Check-out** finds the employee's open check-in, recomputes worked minutes as
   elapsed minutes minus the snapshotted break, and derives `PRESENT` /
   `WORK_FROM_HOME` at or above the policy full-day threshold or `HALF_DAY`
   below it. Late and early-departure minutes use the shift/policy grace
   thresholds.
3. **HR entry and correction** accept an explicit status and optional local
   timestamps. The status matrix requires a check-in for presence statuses and
   forbids timestamps for `ABSENT`, `WEEKLY_OFF`, `HOLIDAY`, `ON_LEAVE`, and
   `NOT_MARKED` (D-34/D-35). `NOT_MARKED` cannot be set manually and a conflict
   with an existing non-placeholder record directs the caller to correction.
4. **Regularization** lets an employee request a missing/incorrect stamp within
   the policy look-back window and cancel their own pending request. HR or an
   authorized manager reviews it; approval updates or creates the record and
   writes history in the same transaction, while rejection and cancellation
   leave attendance untouched (D-38).
5. **Period locks** are manual month-level episodes (D-36). An active lock blocks
   employee self check-in/check-out, self-service regularization creation, and
   cancellation, and blocks regularization approval. HR `ATTENDANCE_WRITE` may
   still enter or correct records in a locked month, with history.
6. **History** is append-only (D-37). `att_attendance_history` stores JSONB
   old/new snapshots, `effective_from`, `changed_by`, and an optional reason; a
   trigger rejects `UPDATE` and `DELETE`, and the repository exposes insert/read
   only.

## Leave Flow

Phase 7 leave builds on the attendance calendar without duplicating it. The
attendance module remains the owner of holidays, and the leave module consumes
them through the shared `HolidayProvider` contract (D-43).

1. **Configuration.** A tenant defines leave types and one or more effective
   dated policies per type. A policy with a null location applies tenant-wide; a
   non-null location narrows it to that work location. Only one active policy
   may cover the same type, location scope, and date range. Accrual frequency,
   carry-forward, and negative-balance flags are stored configuration only;
   Phase 7 does not run an accrual or carry-forward batch (D-44).
2. **Application.** An employee applies for a type and inclusive date range.
   Working dates exclude holidays from `HolidayProvider` and non-working days
   from the active shift assignment, falling back to the attendance policy
   weekly offs (or Monday-Friday when neither exists). Full-day `totalDays` is
   the count of working dates; a half-day request is a single working date worth
   0.5. A request may span at most `app.leave.max-request-days` calendar days
   (default 30) and may not start more than
   `app.leave.max-lookback-days` days in the past (default 90). A request must
   start and end in the same calendar year; a range crossing 31 December / 1
   January is rejected with `400 LEAVE_CROSS_YEAR_NOT_ALLOWED` because yearly
   balances are keyed per (employee, type, year) and Phase 7 does not split one
   request across two balance rows (D-46). The preview endpoint performs the
   same calculation without writing or checking locks.
3. **Validation.** The application is rejected when the range has no working
   days, exceeds the policy maximum consecutive days, overlaps another pending
   or approved request (database GiST exclusion constraint), conflicts with an
   existing attendance stamp, or would exceed a non-negative balance. The
   database remains authoritative for overlap and duplicate-deduction guards.
4. **Approval.** Phase 7 ships one approval stage (D-40). A reviewer needs
   `LEAVE_REQUEST_APPROVE` plus an assigned manager relationship in the
   reporting chain, or tenant-wide request read for HR. Self-approval is blocked
   by default (`app.leave.allow-self-approval=false`) and returns `403
   LEAVE_SELF_APPROVAL_FORBIDDEN`. `app.leave.allow-self-approval=true` exists
   only for tenants whose HR team is a single person; it is not the default and
   is not recommended. Approval resolves the working dates again, so a shift or
   holiday change between apply and approve is settled in favor of the
   approval-time calendar: the request's `totalDays`, ledger deduction, and
   `ON_LEAVE` rows use the recomputed value, and the delta is recorded in the
   approval row (D-39 extension). Approval also re-verifies that the current
   balance can cover that value; a concurrent approval that consumed it fails
   the whole transaction with `409 LEAVE_INSUFFICIENT_BALANCE` (D-41 extension).
5. **Atomic approval write.** Approval checks period locks and attendance
   conflicts before writing, then in one tenant transaction writes the negative
   ledger `DEDUCTION`, updates the balance cache, converts or creates one
   `ON_LEAVE` attendance row per approved working date, writes a `LEAVE_APPROVED`
   history row for each attendance change, marks the request `APPROVED`, and
   appends the approval row (D-41). A locked month returns `409
   ATTENDANCE_PERIOD_LOCKED` and rolls the whole approval back. `ON_LEAVE` rows
   never carry check-in or check-out stamps, and an existing presence stamp is
   rejected with `409 LEAVE_ATTENDANCE_CONFLICT` instead of being overwritten.
6. **Rejection and cancellation.** Rejection records the reviewer, timestamp,
   remarks, and an append-only approval row without touching balances or
   attendance. Cancellation is an employee-owned, `PENDING`-only withdrawal; an
   approved request cannot be cancelled because that would require a refund and
   attendance reversal (D-45).
7. **Balances and ledger.** `lev_leave_balances` is a cache of
   `lev_leave_ledger` (D-42). The balance formula is enforced by a database check
   and recomputed from the ledger after every opening, adjustment, or deduction.
   Initialization creates a yearly opening entry for each active employee and
   type with an applicable policy; it is not an accrual run. A balance row can
   also be created implicitly by the first approval in a year (entitlement as
   the opening entry), so initialization skips that row instead of double
   counting it. Initialization always recomputes `balance_days` from the ledger
   sum, never from the opening amount alone (D-42 extension). Manual adjustments
   are effective-dated within the balance year and require a non-zero amount and
   a reason.


## Audit Module

Every state-changing backend action writes exactly one append-only row to
`polar_audit.audit_events` (D-54).

- **Transactional.** `AuditService.record*` is called inside the same tenant
  transaction as the business write. A failed business write rolls back its
  audit row and a failed audit insert fails the business operation.
- **Append-only.** The table has no `updated_*`, `deleted_*`, or `is_active`
  columns and a database trigger rejects `UPDATE` and `DELETE` for every role.
  `AuditEventRepository` exposes insert/read only.
- **Actor types.** `USER` (tenant user), `PLATFORM_ADMIN`, and `SYSTEM`
  (scheduled jobs and system bootstrap such as tenant registration).
- **Action catalogue.** The `ck_audit_events_action` CHECK is the single
  reviewable list: tenant lifecycle (`TENANT_CREATED`, `TENANT_SUSPENDED`,
  `TENANT_ACTIVATED`, `TENANT_DELETED`), employee
  (`EMPLOYEE_CREATED/UPDATED/DEACTIVATED`, `EMPLOYEE_USER_PROVISIONED`,
  `EMPLOYEE_USER_DEPROVISIONED`), attendance
  (`ATTENDANCE_MANUAL_ENTRY`, `ATTENDANCE_CORRECTED`,
  `ATTENDANCE_REGULARIZATION_APPROVED/REJECTED`,
  `ATTENDANCE_PERIOD_LOCKED/REOPENED`, `PERIOD_ABSENT_JOB_RUN`), leave
  (`LEAVE_TYPE_*`, `LEAVE_POLICY_*`, `LEAVE_APPLIED/APPROVED/REJECTED/CANCELLED`,
  `LEAVE_BALANCE_ADJUSTED`, `LEAVE_ACCRUAL_JOB_RUN`), shift (`SHIFT_*`,
  `SHIFT_ASSIGNED`, `SHIFT_ASSIGNMENT_ENDED`), organization
  (`ORG_SETTINGS_CHANGED`, `ORG_*_CREATED/UPDATED/DELETED`, `HOLIDAY_*`),
  `ROLE_CHANGED`, and `SCHEDULER_JOB_TRIGGERED`.
- **`safe_metadata`.** A JSONB snapshot filtered by
  `AuditService.sanitizeMetadata`. Keys that match credential, token, secret,
  cookie, email, phone, contact, address, birth-date, salary, Aadhaar, or PAN
  patterns are silently dropped, including inside nested maps. Values are
  truncated to 500 characters; a null map becomes `{}`. Filtering is
  intentionally permissive: an unrecognised key that merely contains one of
  those words is also dropped rather than risking a leak.
- **RLS boundary.** Tenant rows require the transaction-local `app.tenant_id`.
  Platform rows (`tenant_id IS NULL`) require `app.is_platform_admin = 'true'`,
  set only by `PlatformAdminTransactionCallback` in the platform audit read
  path (V27). The tenant endpoint requires `AUDIT_LOG_READ` and additionally
  filters its tenant in the query; the platform endpoint requires
  `PLATFORM_ADMIN` and filters `tenant_id IS NULL`. A tenant session sees zero
  platform rows even with a raw `SELECT`, and a platform read never returns
  tenant rows.
- **Wiring.** Employee, attendance (records, regularization, holidays, period
  locks), leave (types, policies, requests, balances), shift and assignment,
  organization profile and catalogs, tenant registration, employee
  provisioning/deprovisioning, platform tenant status changes, and the manual
  scheduler trigger all call `AuditService.record`/`recordSystem`/
  `recordPlatformTenantEvent` in their existing transaction. The admin
  dashboard's `recentActivity` reads this table instead of the Phase 8
  history union.

## Scheduled Jobs

The `scheduler` module runs tenant-scoped background jobs (D-56/D-57/D-58).

- **Per-tenant isolation.** `TenantJobRunner` creates the `sys_job_runs` row in
  one committed tenant transaction, executes the job in a second tenant
  transaction, and records `FAILED` in a third if the work throws. Each tenant
  gets its own `app.tenant_id`, so a job for tenant A cannot read tenant B and
  a failure in A does not stop B.
- **Configuration.** `ScheduledJobsProperties` maps `app.scheduler.enabled`,
  `app.scheduler.auto-absent-cron`, and `app.scheduler.leave-accrual-cron`.
  Cron dispatch is disabled by default (`SCHEDULER_ENABLED=false`) and must be
  opted into after backups are verified.
- **`AutoAbsentJob`.** Marks unmarked working days strictly older than
  `att_policies.auto_absent_window_hours` (1–168, default 48). It skips locked
  periods, weekly offs, holidays, approved leave, existing records, and records
  that are already `ABSENT`. Synthetic absences carry no check-in/check-out
  stamps or sources.
- **`LeaveAccrualJob`.** Posts one `ACCRUAL` ledger entry per applicable
  MONTHLY/QUARTERLY/YEARLY policy period and recomputes the balance cache. It is
  idempotent per period through `lev_leave_policies.last_accrual_run_at`; a
  second run in the same period is a no-op. Accrual policies open at zero and
  no zero-amount ledger row is written.
- **`sys_job_runs`.** One row per tenant per run with `RUNNING` →
  `COMPLETED`, `FAILED`, or `SKIPPED`. A trigger permits exactly that one
  transition, rejects `DELETE`, and rejects changes to identity columns.
- **Manual trigger.** `POST /api/v1/scheduler/jobs/{jobName}/run` requires
  `SCHEDULER_JOB_RUN` for non-destructive jobs and `AUDIT_RETENTION_RUN`
  (`TENANT_ADMIN` only, V98) for `AUDIT_RETENTION` (GAP-M10-08), accepts
  `AUTO_ABSENT_MARKER`, `LEAVE_ACCRUAL` or `AUDIT_RETENTION`, runs only for the
  caller's tenant, and writes `SCHEDULER_JOB_TRIGGERED` to the audit log.
- **Audit retention (GAP-012).** `AUDIT_RETENTION` deletes the tenant's audit
  events older than `app.audit.retention-days` (default 365) in 5,000-row
  batches. It is the only delete path: the append-only trigger permits `DELETE`
  only inside the job's transaction-local `app.audit_purge` flag, and the run is
  audited as `AUDIT_RETENTION_PURGE`. Platform events are not purged by a tenant
  job, and security/workflow actions (`AuditRetentionJob.EXEMPT_ACTIONS`) are
  excluded from the short purge (GAP-M10-07).

## Employee Provisioning

Phase 9 links an employee to an optional tenant user (D-59).

- **Link.** `emp_employees.tenant_user_id` is a nullable UUID with a
  tenant-leading composite FK to `polar_tenant.tenant_users
  (tenant_id, tenant_user_id)`. A partial unique index allows at most one
  active employee per tenant user.
- **Provisioning.** `EmployeeUserProvisioningService` requires
  `EMPLOYEE_PROVISION_USER`. In one tenant transaction it creates the
  `tenant_user`, assigns the global `EMPLOYEE` role, links the employee, and
  writes `EMPLOYEE_USER_PROVISIONED`. The placeholder password is random and
  never returned. The onboarding email is sent after commit, so an SMTP failure
  does not roll back a valid account; the response reports
  `onboardingEmailSent`.
- **Deprovisioning.** Soft-deletes the user, revokes all refresh tokens, clears
  the employee link, and writes `EMPLOYEE_USER_DEPROVISIONED` in one
  transaction.
- **Identity resolution precedence.** Self-service guards resolve
  `tenant_user_id` first. Only an unprovisioned employee falls back to
  `official_email`. Once linked, changing `official_email` no longer changes
  which employee the account resolves to (D-59).
- **Onboarding.** `POST /api/v1/auth/onboarding` is public. It consumes the
  single-use provisioning token, sets the employee's password, marks the email
  verified, and revokes existing refresh tokens in one tenant transaction
  (D-60). Reuse or expiry returns `400 INVALID_TOKEN`.

## Authentication and Authorization

- **Access tokens:** HS256 JWT, 15-minute lifetime, issuer `polar-hrms`.
  Claims include `sub`, `email`, `roles`, `permissions`, and `tenant_id` for
  tenant users. The frontend holds the token in memory only.
- **Refresh tokens:** opaque 48-byte random values in an `HttpOnly`,
  `SameSite=Strict` cookie scoped to `/api/v1/auth`, with `Secure` in `prod`.
  Stored as SHA-256 hashes, rotated on every refresh, 7-day lifetime. Reuse of
  a revoked or rotated token revokes the whole family (theft detection).
- **Public paths:** registration, login, refresh, forgot-password,
  reset-password, verify-email, `/api/v1/health`, `/actuator/health`, and
  dev-only API docs/email capture. Everything else requires a valid token.
- **RBAC:** `@EnableMethodSecurity` and `@PreAuthorize` guard
  `/api/v1/platform/**` with `hasRole('PLATFORM_ADMIN')`. JWT roles become
  `ROLE_<name>` authorities; permissions become authorities of the same code.
- **Platform administrators:** checked against `sys_platform_users` before
  tenant users; they have `tenantId=null`, no refresh token, and a 15-minute
  access token that requires re-login.
- **Login protection:** five failures in 15 minutes lock the email for 30
  minutes and return `423 ACCOUNT_LOCKED`.
- **Email verification / reset:** single-use tokens, 24-hour and 60-minute TTLs
  respectively. Reset revokes all refresh tokens; forgot-password always
  returns `202` to prevent account enumeration.
- **Permission codes:** tenant business endpoints are authorized with
  `@PreAuthorize("hasAuthority('...')")`; role names are not used. Phase 4
  separates read/write permissions per organization resource and separates
  employee read, write, self, team, and status permissions. Phase 5 adds
  `SHIFT_READ`, `SHIFT_WRITE`, `SHIFT_ASSIGNMENT_READ`,
  `SHIFT_ASSIGNMENT_WRITE`, and `SHIFT_SELF_READ`; employee-scoped assignment
  reads allow `SHIFT_ASSIGNMENT_READ` or self access through `SHIFT_SELF_READ`.
  Phase 6 adds 13 attendance codes covering self read/check-in/check-out,
  tenant and team reads, HR writes, self-service and reviewed regularization,
  policy/holiday configuration, and period locks. Attendance detail, summary,
  and regularization reads run an object-level self/team check in
  `AttendanceAccessGuard`, and platform administrators are rejected by the
  tenant check even if a code is granted. Phase 7 adds 13 new leave codes for
  type and policy read/write, self and reviewed requests, tenant and team
  reads, approval, and self/tenant/team balance reads plus adjustment and
  initialization; approval reuses the Phase 2 `LEAVE_REQUEST_APPROVE` code.
  `LeaveAccessGuard` enforces self, reporting-chain, and tenant-wide object
  scopes, approval additionally blocks self-approval by default, and the legacy
  `LEAVE_POLICY_MANAGE`, `LEAVE_REQUEST_APPLY`, and `OWN_LEAVE_BALANCE_VIEW`
  codes remain unused. Phase 8 adds no permission seeds; the four dashboard
  endpoints authorize with existing read codes, and each service returns only
  the sections whose read code the caller holds. A role mismatch returns 403
  from the endpoint rather than a partial response (D-49).
- **Field-level visibility:** employee list and team responses omit
  `personal_email`, `contact_number`, `date_of_birth`, and emergency contacts.
  The full detail shape is returned only to `EMPLOYEE_READ`,
  `EMPLOYEE_READ_SELF`, or `EMPLOYEE_READ_TEAM` after an object-level self/team
  check. Platform administrators have no tenant context and are rejected with
  `403` from `/api/v1/employees/**` (D-22, D-24).

### Security headers

`SecurityHeadersFilter` runs first on every response and sets
`X-Content-Type-Options: nosniff`, `X-Frame-Options: DENY`,
`Referrer-Policy: strict-origin-when-cross-origin`, and
`Permissions-Policy: geolocation=(), microphone=(), camera=()`. In the `prod`
profile it additionally sets HSTS (`max-age=31536000; includeSubDomains`) and a
CSP that keeps `default-src 'self'`, `frame-ancestors 'none'` and `object-src
'none'` while allowing Razorpay Checkout (`checkout.razorpay.com` script,
`api.razorpay.com` frame, `api.razorpay.com`/`lumberjack.razorpay.com`
connections, `*.razorpay.com` images) and Google Fonts. The built frontend also
injects the same production CSP as a meta tag at build time; dev has no meta
CSP because Vite serves HMR over HTTP and needs inline/eval allowances. Sending
HSTS over plain HTTP would be wrong and the production CSP would break the dev
server.

### Rate limiting

`RateLimitFilter` applies per-IP fixed windows to every authentication POST
endpoint: login 10 requests per 60 seconds, forgot-password 5 per 300 seconds,
register 3 per 3600 seconds, reset-password 5 per 900 seconds, verify-email 10
per 60 seconds, resend-verification 2 per 300 seconds, unlock 10 per 60 seconds,
refresh 60 per 60 seconds, onboarding 10 per 60 seconds, change-password 5 per
900 seconds, and logout 30 per 60 seconds (GAP-M1-06). A blocked request returns `429` with a
`Retry-After` header and a `RATE_LIMITED` error body. The client key is the
socket peer address. `X-Forwarded-For` is parsed only when the peer is listed in
`RATE_LIMIT_TRUSTED_PROXIES`, and then the right-most untrusted hop is used
(PA-03). The window map is in-memory, so limits are per instance: a
multi-instance deployment must enforce equivalent limits at the proxy or shared
edge (D-61).

### Observability

- `CorrelationIdFilter` accepts `X-Request-Id` or generates one, puts it in the
  MDC, echoes it in the response header, and the audit service copies it into
  `audit_events.request_id`.
- Logging is human-readable in dev and structured JSON in `prod`
  (`logback-spring.xml`); log lines carry the correlation id.
- Actuator exposes `/actuator/health` and the authenticated Prometheus endpoint
  `/actuator/prometheus` with JVM, HTTP, and business meters.
- `HrmsMetrics` adds counters for check-in, check-out, leave approved, leave
  rejected, and scheduler runs tagged by job name and status.
- `ScheduledJobsHealthIndicator` contributes a `scheduledJobs` health component.
  It is `DOWN` when an active tenant has no successful run of a job inside
  roughly twice its cron window, which surfaces a stalled dispatcher or a
  tenant whose jobs keep failing.

## API Conventions

- Base path: `/api/v1`.
- The servlet context path is not changed, so operational endpoints remain at
  `/actuator/health` and documentation at `/v3/api-docs` and `/swagger-ui`.
- Errors use a stable JSON shape: `code`, `message`, `correlationId`.
- JSON over HTTP; HTTPS is required in production.
- India defaults: INR, `Asia/Kolkata`, `DD-MM-YYYY`, Monday week start, English.

## Commands to Reproduce

Local development, from the repository root:

1. Start PostgreSQL 17:

   ```powershell
   cd database
   Copy-Item .env.example .env
   # Set DB_PASSWORD in database/.env
   docker compose up -d
   docker compose ps
   ```

2. Configure the backend from `backend/.env.example`:

   ```text
   DB_URL=jdbc:postgresql://localhost:5440/polar_hrms?stringtype=unspecified&TimeZone=Asia%2FKolkata
   DB_USERNAME=polar_app
   DB_PASSWORD=change-me
   APP_DB_RUNTIME_USERNAME=polar_runtime
   APP_DB_RUNTIME_PASSWORD=change-me-runtime
   JWT_SECRET=change-me-at-least-32-bytes-long-please
   APP_ENCRYPTION_MASTER_KEY=<base64-encoded-32-byte-key>
   APP_PLATFORM_ADMIN_PASSWORD=change-me-platform-admin
   FRONTEND_BASE_URL=http://localhost:15173
   CORS_ALLOWED_ORIGINS=http://localhost:15173
   SPRING_PROFILES_ACTIVE=dev
   ```

   Seven variables (`DB_URL`, `DB_USERNAME`, `DB_PASSWORD`,
   `APP_DB_RUNTIME_USERNAME`, `APP_DB_RUNTIME_PASSWORD`, `JWT_SECRET`,
   `APP_ENCRYPTION_MASTER_KEY`) are required. Shared database values come from
   root `.env`, so `DB_PASSWORD` must match the value there;
   `JWT_SECRET` must be at least 32 bytes, and `APP_ENCRYPTION_MASTER_KEY` must
   decode to exactly 32 bytes and must not be the compromised key previously
   committed to source control. `APP_PLATFORM_ADMIN_PASSWORD` is
   optional in dev but must be set for a production deployment that still has
   the placeholder platform-admin hash. The backend fails fast at startup with
   a message listing every missing required variable; there are no credential
   fallbacks.

   ```powershell
   cd backend
   # Export the variables above or load backend/.env into the shell
   mvn spring-boot:run
   ```

   Windows note: the `windows-timezone` Maven profile (activated automatically
   on Windows) configures `spring-boot-maven-plugin` with
   `-Duser.timezone=Asia/Kolkata`. The pgjdbc URL retains `TimeZone=Asia/Kolkata`
   for production correctness on Linux hosts (CI, prod), which use UTC as the
   JVM default and require no flag.

3. Start the frontend:

   ```powershell
   cd frontend
   Copy-Item .env.example .env
   npm install
   npm run dev
   ```

The dev profile is the default when `SPRING_PROFILES_ACTIVE` is unset. Set
`SPRING_PROFILES_ACTIVE=prod` explicitly for production packaging and runs.

## Decisions

1. **PostgreSQL 17 is locked.** The image is `postgres:17`. The previous
   PostgreSQL 14 workaround is removed. Flyway compatibility is handled with
   `flyway-database-postgresql`; a database downgrade is explicitly forbidden.
2. **Flyway is the only migration mechanism.** The manual `DatabaseInitializer`
   was deleted, Flyway auto-configuration is enabled, and `ddl-auto` is not used.
   No manual initializer is allowed.
3. **Schema-per-module, tenant-per-row.** Module schemas provide physical
   organization; tenant isolation remains `tenant_id` based inside the shared
   database.
4. **Shared schema over schema-per-tenant.** This matches the product requirement
   for a shared PostgreSQL database and keeps cross-tenant migrations and
   operations simple.
5. **RLS is mandatory for tenant tables.** Delivered in Phase 2: ENABLE + FORCE
   on all tenant-owned tables, `polar_runtime` role with NOBYPASSRLS, and
   transaction-local `set_config`.
6. **No servlet context path.** Mapping the health controller under `/api/v1`
   keeps Actuator and OpenAPI at the root paths required by the specification.
7. **CORS is restricted.** The development origin is `http://localhost:15173`,
   configurable through `CORS_ALLOWED_ORIGINS`; production origins must be
   explicitly configured.
8. **No business modules in Phase 1.** Only the foundation, health endpoint, and
   System Health screen are present.
9. **Application timezone is `Asia/Kolkata`, set per layer.** The JVM default
   timezone is never mutated. Jackson uses `spring.jackson.time-zone`,
   Hibernate uses `hibernate.jdbc.time_zone`, and the JDBC session timezone is
   set with the connection URL option `TimeZone=Asia/Kolkata` (pgjdbc property).
   This matches the India market requirement and avoids the legacy `Asia/Calcutta`
   alias, which PostgreSQL 17 rejects. Audit timestamps are `TIMESTAMPTZ`;
   `LocalDateTime` is not used for them.

10. **Windows-only JVM timezone workaround.** Windows JVMs report the legacy
    `Asia/Calcutta` timezone alias, which the PostgreSQL JDBC driver sends as a
    startup parameter before URL options apply, causing PostgreSQL 17 to reject
    the connection. The workaround is `-Duser.timezone=Asia/Kolkata`, provided
    automatically by the `spring-boot-maven-plugin` configuration and the
    `windows-timezone` Maven profile (activated on Windows OS). The pgjdbc URL
    property `TimeZone=Asia/Kolkata` is still set for production correctness.
    Linux hosts (CI, production) use UTC and require no flag.

11. **Credential split (`polar_app` vs `polar_runtime`).** `polar_app` owns
    migrations and schema objects; `polar_runtime` (NOSUPERUSER NOBYPASSRLS
    NOCREATEDB NOCREATEROLE) serves all application queries. Seven required env
    vars validated at startup, including `JWT_SECRET` and
    `APP_ENCRYPTION_MASTER_KEY` (no committed dev key fallback).
12. **Tenant context per transaction via `set_config`.** `TenantAwareTransactionCallback`
    calls `set_config('app.tenant_id', ?, true)` per transaction; context never
    leaks across connections.
13. **PlatformAdminSeedGuard blocks prod with placeholder password.** V82 resets
    the committed V71 credential to the placeholder. On `prod` profile, startup
    fails if the seeded platform admin still has
    `password_hash='CHANGE_ME_AT_RUNTIME'`; `PlatformAdminPasswordBootstrap`
    sets the email and BCrypt hash from `APP_PLATFORM_ADMIN_EMAIL` and
    `APP_PLATFORM_ADMIN_PASSWORD` on every startup.
14. **Phase 2 auth surface limited to `POST /api/v1/auth/register`.** All other
    `/api/v1/**` paths returned 401; login, JWT, refresh tokens, email
    verification, and platform administration were delivered in Phase 3.
15. **HS256 JWT access tokens with rotating refresh cookies.** Access tokens
    last 15 minutes and are held in memory by the frontend. Refresh tokens are
    48-byte opaque values, valid 7 days, stored SHA-256-hashed, rotated on every
    refresh, and sent only in an `HttpOnly; SameSite=Strict; Path=/api/v1/auth`
    cookie (`Secure` in `prod`).
16. **Refresh-token reuse revokes the whole family.** A revoked or already
    rotated refresh token is treated as theft: every refresh token for that
    user is revoked, including the replacement.
17. **Email-keyed login lockout.** Five failures in 15 minutes lock the email
    for 30 minutes and return `423 ACCOUNT_LOCKED`. IP addresses are recorded
    for audit but do not weaken the lock.
18. **JWT is the only production tenant source.** Tenant context comes from the
    `tenant_id` claim. `X-Tenant-ID`/`X-Test-Tenant-Id` are dev/test-only and
    production rejects them with `400 TENANT_HEADER_NOT_ALLOWED`. Platform
    endpoints use `@PreAuthorize("hasRole('PLATFORM_ADMIN')")`.
19. **Single-use email verification and password reset.** Verification tokens
    expire after 24 hours; reset tokens after 60 minutes. Reset revokes all
    refresh tokens. Forgot-password always returns `202` to avoid account
    enumeration.
20. **Narrow `SECURITY DEFINER` pre-auth lookups.** Four exact-match functions
    owned by `NOLOGIN ... BYPASSRLS` role `polar_auth_lookup` let login,
    refresh, verify, and reset find rows before tenant context exists.
    `polar_runtime` receives only `EXECUTE`; `PUBLIC` is revoked.
21. **Locked profile counter for employee codes.** `EmployeeCodeGenerator`
    locks the tenant organization profile with `SELECT ... FOR UPDATE` and
    formats `PREFIX-NNNN`. The partial unique index on
    `(tenant_id, employee_code) WHERE is_deleted = FALSE` is the authoritative
    duplicate guard.
22. **Field-level employee visibility.** List and team responses never include
    personal email, contact number, date of birth, or emergency contacts; the
    detail shape is permission-gated and self/team access is checked against
    the reporting-manager chain.
23. **Permission codes are authoritative.** Tenant business endpoints use
    `hasAuthority` checks only. Role names remain grouping metadata and are
    used solely by the pre-existing platform-admin endpoint.
24. **Platform administrators are outside tenant employee APIs.** Their JWT has
    no `tenant_id`; `AuditActor.requireTenantId` rejects them with `403`. This
    is intentional isolation rather than a missing grant.
25. **Self-service maps JWT email to `official_email`.** Employees are not
    tenant users, so `/employees/me`, `/shifts/me`, and self object access
    resolve the employee row by the authenticated email. Tenant-user
    provisioning for employees is deferred.
26. **Employee history is append-only and transactional (D-26).** `PUT
    /employees/{id}` and `PATCH /employees/{id}/status` write one
    `emp_employee_history` row per changed employment field inside the same
    transaction as the employee update. Each row stores JSONB old/new snapshots
    with display names, `effective_from`, `changed_by`, and an optional reason.
    A database trigger rejects `UPDATE` and `DELETE`, RLS is ENABLE + FORCE, and
    `GET /employees/{id}/history` uses the same read authorities and
    self/team object check as employee detail. This closes the Phase 4
    "employee history is retained" acceptance gap without changing V1-V12.
27. **Every shift has at least one working day (D-27).** The request DTO
    requires a non-empty `workingDays` list and the service rejects duplicate
    or out-of-range days. Accepted days are stored as `1` (Monday) through `7`
    (Sunday) in ascending order.
28. **Shift edits never rewrite assignment history (D-28).** Updating a shift
    changes only the shift definition and its working-day rows. Existing
    `shift_assignments` rows are not rewritten or re-dated. A shift with any
    assignment history cannot be deleted; it is deactivated instead.
29. **Shift times use the tenant timezone only (D-29).** `start_time` and
    `end_time` are wall-clock `TIME` values interpreted in the
    organization-profile timezone. There is no per-shift timezone. The
    generated `is_overnight` flag and the current-shift `endsAtLocal` /
    `endsAtNextDay` fields make the next-day end explicit without normalizing
    the stored times.
30. **A shift may target one work location (D-30).** `shift_shifts`.
    `applicable_work_location_id` is nullable and references
    `polar_org.org_work_locations` through a tenant-leading composite foreign
    key. `NULL` means the shift applies to every location in the tenant. The
    list endpoint accepts an exact-match `applicableWorkLocationId` filter.
    There is no `branch_id` scope and shift definitions are not snapshotted
    into assignments; the work location belongs to the shift definition.
31. **An assignment must match the shift's work location (D-31).** When the
    shift names a location, the employee's `work_location_id` must equal it.
    A different or missing employee location returns `400
    WORK_LOCATION_MISMATCH`; an unscoped shift accepts any employee. The check
    runs inside the tenant transaction before the insert.
32. **Reassignment auto-closes the previous open range (D-32).** When an
    employee already has an open assignment and the new `effectiveFrom` is
    later, the previous range is closed on `effectiveFrom - 1 day` before the
    new row is inserted. Reusing the same start date remains `409
    SHIFT_ASSIGNMENT_OVERLAP` because it would create an empty previous range.
    The GiST exclusion constraint stays authoritative, and the behaviour is
    controlled by `app.shift.auto-close-previous-on-reassign` (default `true`).

33. **Attendance date is the shift start date (D-33).** One live record exists
    per employee per attendance date. A check-in during the early-morning tail
    of yesterday's overnight shift is attributed to yesterday; otherwise it is
    attributed to the current tenant date. The shift assignment effective on
    the attendance date supplies the expected window, and the policy standard
    window is the fallback. Each record snapshots the shift window and metrics
    so later shift edits never rewrite history.

    Each attendance record snapshots the shift id, code, name, wall-clock
    window, overnight flag, expected start/end instants, break minutes, and
    calculated metrics at check-in time. The shift's live definition is used
    only to populate the snapshot at the moment of first check-in (or HR
    entry). Later shift edits do not rewrite the snapshot. This is the Phase 6
    equivalent of D-28 for assignments: history is preserved by what was
    applied, not by what the shift definition says today.

34. **Holiday and weekly-off statuses never overwrite presence (D-34).**
    `HOLIDAY` and `WEEKLY_OFF` are explicit non-presence statuses only when the
    employee has no check-in. A manual presence record always wins, and the
    monthly summary unions explicit records with derived calendar days without
    losing either.

35. **`ON_LEAVE` is an HR-managed status in Phase 6 (D-35).** HR may set
    `ON_LEAVE` through manual entry or correction. Phase 6 does not create
    leave integration, leave balances, or automatic leave status; Phase 7 wires
    approved leave to attendance.

36. **Period locks are manual month-level episodes (D-36).** HR locks or
    reopens a year/month explicitly; there is no automatic month-end lock and no
    scheduled batch. One active lock exists per tenant per month, reopened
    episodes remain as history, and employee self-service writes and
    regularization approval are blocked while the month is locked.

    Locked periods block self-service check-in/check-out and self-service
    regularization creation, and block regularization approval. HR holders of
    ATTENDANCE_WRITE may still enter or correct records in a locked period;
    every such change is written to att_attendance_history. This reading of
    README §8.7 keeps HR operations smooth without exposing locked data to
    employee edits, and the append-only history makes every HR override
    auditable.

37. **Attendance history is append-only (D-37).** `att_attendance_history`
    stores JSONB old/new snapshots, `effective_from`, `changed_by`, and an
    optional reason. The repository exposes insert/read only and a database
    trigger rejects `UPDATE` and `DELETE`, matching the Phase 4 employee-history
    pattern.
38. **Regularization cancellation is pending-only (D-38).** An employee may
    withdraw only their own `PENDING` request. Cancellation sets `CANCELLED`,
    writes no attendance history, and is blocked while the attendance period is
    locked.
39. **Leave days exclude holidays and non-working days (D-39).** The working
    dates of a leave request are resolved from the holiday contract, the active
    shift assignment's working days, and the attendance policy weekly offs as a
    fallback. Full-day `totalDays` is the working-date count and a half-day is a
    single working date worth 0.5. The request record stores the apply-time
    count, but the balance deduction and `ON_LEAVE` attendance writes use the
    working dates resolved again at approval time. A discrepancy (for example a
    shift change between apply and approve) is resolved in favor of
    approval-time truth; the request's `total_days` is updated to that value and
    the delta is recorded in the approval row.
40. **One leave approval stage with HR fallback (D-40).** A reviewer is an
    assigned manager in the reporting chain or an HR user holding tenant-wide
    leave read. Self-approval is disabled by default through
    `app.leave.allow-self-approval`; multi-stage approval is deferred.
41. **Leave approval and attendance sync are atomic (D-41).** The ledger
    deduction, balance update, `ON_LEAVE` attendance rows, `LEAVE_APPROVED`
    history rows, request status, and approval row commit in one tenant
    transaction. Locked periods are rejected before any write with `409
    ATTENDANCE_PERIOD_LOCKED`, and `ON_LEAVE` never carries check-in/check-out
    stamps. Approval re-verifies balance sufficiency at write time: if another
    request was approved first and the balance no longer covers the
    recomputed total, the approval fails with `409 LEAVE_INSUFFICIENT_BALANCE`
    and rolls back cleanly.
42. **The balance row is a ledger cache (D-42).** `balance_days` is recomputed
    from the sum of ledger amounts after every write, and a database check
    enforces the formula. The ledger is append-only and a partial unique index
    prevents a second `DEDUCTION` for the same request. Ordering is explicit:
    apply does not create a balance row, the first approval in an uninitialized
    year creates it with the policy entitlement as the opening entry and then
    deducts, and a later `initialize` run skips the existing row. Initialization
    also recomputes the cache from the ledger, so an opening entitlement can
    never overwrite existing deductions.
43. **Leave consumes holidays through `HolidayProvider` (D-43).** The attendance
    module remains the holiday-calendar owner. The leave module never queries
    `att_holidays` directly and receives only the holiday dates for an
    employee's work location.
44. **Accrual and carry-forward are configured, not executed (D-44).** Policies
    store accrual frequency, carry-forward limits, and negative-balance flags,
    but Phase 7 runs no accrual batch, carry-forward, expiry, encashment, or
    loss-of-pay calculation. Yearly initialization writes an opening entitlement
    only.
45. **Leave cancellation is pending-only (D-45).** Employees withdraw their own
    `PENDING` requests. Approving then cancelling would require a ledger refund
    and attendance reversal, so approved cancellation is deliberately rejected
    and remains deferred.
46. **Leave requests are single-calendar-year (D-46).** A request whose start
    and end dates fall in different years is rejected with `400
    LEAVE_CROSS_YEAR_NOT_ALLOWED`. Yearly balances are keyed per (employee,
    type, year); splitting a range into a December deduction and a January
    deduction would require cross-year policy resolution and two balance
    writes, which is deferred. Until then, employees submit one request per
    year. This also keeps all working dates and the deduction on the start
    date's policy and balance row.
47. **Policy approval flags are decoration-only in Phase 7 (D-47).**
    `requires_manager_approval` and `requires_hr_final_approval` are stored and
    editable but do not change routing: Phase 7 always has exactly one approval
    stage (D-40). Setting `requires_manager_approval=false` does not auto-approve
    a request; setting `requires_hr_final_approval=true` does not add an HR final
    stage. Both are reserved for the multi-stage approval work deferred to Phase
    8, and tests pin the single-stage behavior.
48. **Dashboards are read-only aggregates (D-48).** Phase 8 adds no table,
    migration, RLS policy, trigger, business rule, or permission seed. Each
    dashboard endpoint runs aggregate repository queries inside one existing
    tenant transaction and returns DTOs; it never writes and never loops over
    employees. There is no caching, materialized view, or scheduled refresh.
    Each dashboard makes a constant number of queries regardless of tenant size;
    this is verified by an IT assertion on Hibernate statistics, not just by
    inspection.
49. **Role-to-endpoint mapping is intentional (D-49).** The four endpoints map
    to platform, tenant admin/HR, manager, and employee scopes. A caller outside
    an endpoint's scope receives `403`, so a manager cannot receive a filtered
    admin payload and HR without team codes cannot receive a manager payload.
    Inside an endpoint, only sections whose read code the caller holds are
    populated; unpermitted sections are `null` and are never inferred from a
    different permission.
50. **Recent activity is a history union until the audit log (D-50).** The admin
    dashboard unions employee history, attendance history, and leave decisions,
    newest first, capped at 20, and batch-loads actor names. Phase 9 delivers
    the dedicated append-only audit log (D-54/D-55) and switches this feed to
    `polar_audit.audit_events`; the Phase 8 history union is gone.
51. **Employee dashboard reuses attendance and leave rules (D-51).** Today's
    attendance uses the attendance module's tenant-local date derivation and
    status rules, including overnight-shift tails. All dashboard status counts
    use the same definition: `present` counts `PRESENT` plus `WORK_FROM_HOME`,
    `workFromHome` is exposed as its own subset, and `HALF_DAY` is reported as
    its own `halfDays` count and is not folded into `present`. Monthly
    `presentDays` includes `WORK_FROM_HOME`. The dashboard renders no separate
    calculation and does not duplicate policy logic.
52. **Platform dashboard shows tenant counts only (D-52).** The platform
    administrator sees registry totals and recently created tenants, with no
    employee, attendance, leave, or other tenant business data, consistent with
    the Phase 4 platform isolation rule (D-24). Counts follow the Phase 3 status
    mapping (`1` active, `2` suspended, everything else inactive), and
    `inactiveTenants` makes the residual explicit rather than silently dropping
    those rows.
53. **Employee dashboard uses the currently-active shift (D-53).** The employee
    dashboard's `todayShift` resolves the shift assignment active at the current
    instant, applying the same D-33 derivation as attendance: while the current
    tenant-local time is inside yesterday's overnight shift, that shift is
    returned with `endsAtLocal` on today's date and `endsAtNextDay=true`; once
    the shift ends, today's assignment applies. The lookup lives in the shared
    `EmployeeShiftLookup` helper used by both attendance and the dashboard.

63. **Audit retention is the only sanctioned delete path (D-63).**
    `AUDIT_RETENTION` (V30, Phase 10-G) is a per-tenant scheduled job that
    deletes tenant audit events older than `AUDIT_RETENTION_DAYS` (default 365).
    The append-only trigger still rejects `UPDATE` for every role and rejects
    `DELETE` unless the transaction-local `app.audit_purge` flag is `on`; only
    `AuditRetentionJob` sets that flag. Each run is audited as
    `AUDIT_RETENTION_PURGE`. Platform-level events (`tenant_id IS NULL`) are not
    purged by a tenant job, and security/workflow actions are exempt (GAP-M10-07).
64. **The 1.0.0 release ships with the scheduler disabled (D-64).**
    `SCHEDULER_ENABLED` defaults to `false` even after the executed backup →
    restore drill. Enabling it is an operator action with five preconditions
    documented in `OPERATIONS.md`, a manual pilot run per job, and monitoring of
    failed runs; no migration or data edit is required.

## Phase 10–16 — Consolidated Architecture Notes

The archived phase reports added the following flows and decisions. They are
consolidated here so the repository has one architecture record.

- **Error and security contract (Phase 10-A/F).** `JsonAuthenticationEntryPoint`
  emits the documented `{code, message, correlationId}` envelope on 401;
  `GlobalExceptionHandler` and the filters read `CorrelationIdFilter` so the body
  `correlationId` equals the `X-Request-Id` header. Unknown scheduled jobs return
  `400 VALIDATION_ERROR`. Login-attempt rows store `email_hash` (HMAC-SHA-256
  keyed from `JWT_SECRET`), purged after 90 days at most hourly. Production
  exposes metrics only on the loopback management listener
  `127.0.0.1:19090` with `app.security.metrics-public=true`; startup fails when
  prod-only flags are set under a non-prod profile (SEC-005).
- **API contract and limits (Phase 10-F).** `OpenApiContractIT` compares
  `/v3/api-docs` against `docs/audit/openapi.json`; `scripts/check-openapi-contract.sh`
  regenerates it and requires `API_DESIGN.md` in the same change. Attendance
  ranges are capped at 366 days (`400 ATTENDANCE_RANGE_TOO_LARGE`).
  `SchedulerController.run` commits the `RUNNING` `sys_job_runs` row and the
  `SCHEDULER_JOB_TRIGGERED` audit event in one tenant transaction before dispatch
  (DB-004). List endpoints resolve `sort`/`direction` against a per-controller
  allow-list (`AllowedSort`); unknown fields or directions return
  `400 VALIDATION_ERROR`.
- **Dashboards v2 (Phase 10-B/D).** The admin payload adds `setupProgress`,
  `attendanceTrend` (7 tenant-local days) and `leaveByType`; manager adds `today`;
  platform adds `suspendedTenants` (up to 5 newest). Approval counts are nullable
  per sub-field. Dashboard views use CSS-bar charts with text alternatives,
  `canLink:false` linking panel, `403` access denied, setup checklist with
  tenant-scoped `localStorage` dismissal, and `As of HH:mm` freshness.
- **Global masters and subscriptions (Phase 11).** Platform masters live in
  `polar_sys` with no `tenant_id` and no RLS; reads are open to tenants through
  read-only endpoints, writes require `PLATFORM_ADMIN`. `tenant_subscriptions`
  and `tenant_feature_usage` are RLS-protected. V40.1 adds SELECT-only policies
  keyed on the transaction-local `app.is_platform_admin` flag so the platform
  billing summary can run one cross-tenant query; tenant traffic still uses
  `app.tenant_id`. Registration creates the TRIAL subscription and usage meters
  in the same transaction. `MAX_EMPLOYEES`/`MAX_BRANCHES` are refreshed from live
  counts; other meters report stored values.
- **Org depth and encryption (Phase 12).** Organization modules add divisions,
  teams/members, grades, cost centers, positions, `org_org_chart_mv` (filtered
  explicitly by `tenant_id` because RLS does not apply to materialized views;
  `SECURITY DEFINER` refresh called after employee writes). Employee 360° records
  use envelope encryption (`APP_ENCRYPTION_MASTER_KEY`, per-tenant DEK, AES-GCM,
  AAD `tenantId|employeeId|fieldName`); responses are mask-only and eligible
  reads write `STATUTORY_ID_VIEWED`/`BANK_ACCOUNT_VIEWED` with masked metadata.
  `emp_employee_lifecycle_events` is append-only by trigger.
- **Advanced time and leave (Phase 13).** `LeaveWorkflowService` creates a
  one-stage manager workflow by default, or manager → HR when
  `requiresHrFinalApproval`. Stages with the same `stageOrder` run in parallel;
  all mandatory stages must approve before the next order opens. Escalation is
  evaluated lazily and `autoApproveOnEscalation` records a system approval.
  Ledger deduction and `ON_LEAVE` sync happen only after the final mandatory
  stage; early action returns `403 LEAVE_STAGE_NOT_ASSIGNED` or requires
  `LEAVE_REQUEST_OVERRIDE` (V83). Requests without a workflow keep the legacy
  single-stage path. New jobs `LEAVE_CARRY_FORWARD`, `OVERTIME_CALCULATION` and
  `MISSING_PUNCH_DETECTION` implement `TenantJob`, run per tenant, and record
  `sys_job_runs`. Shift resolution order is approved swap → rotation → plain
  effective-dated assignment. Carry-forward is idempotent via
  `last_carry_forward_run_at`; carry-forward expiry is yearly only.
- **Master synchronization (Phase 14).** Provisioning seeds platform employment
  types, leave types and starter policies for `seed_default_policy` categories
  inside the registration transaction; `app.master.seed.enabled=false` disables
  seeding (the shared test profile disables it; TC-GF-01 opts in). Pattern A
  rows keep provenance to the platform master and are copied additively on
  import/broadcast; Pattern B references (gender, marital status, document
  category, punch type, geography, currency, timezone, date format) are validated
  fail-closed against active platform rows. Broadcast processes tenants page by
  page in per-tenant transactions; failures are reported without aborting.
  `NotificationTemplateResolver` resolves `(templateCode, channel, locale)` with
  `en` fallback and `{{token}}` substitution.
- **Notification overrides, geography, code sets (Phase 15).** Tenant
  notification overrides are copy-on-write over platform templates; empty
  subject/body fields inherit the platform field and an inactive override falls
  back to the platform row. Branch/work-location geography adds nullable
  country/state/city ids with parent-chain validation; existing text fields
  remain. `GET /reference/code-sets/{codeSetCode}` is read-only and uncached;
  frontend label hooks fall back to local maps. Legacy `gender` and
  `document_type` columns remain for compatibility. `.github/workflows/e2e.yml`
  runs Playwright on pull requests and manual dispatch against a PostgreSQL 17
  service and packaged backend with `RATE_LIMIT_ENABLED=false`, uploading
  reports and failure logs.
- **Tenant admin provisioning and RBAC UI (Phase 16).**
  `TenantService.registerTenant` calls `EmployeeService.provisionAdminEmployee`
  inside the same tenant transaction after the role assignment: name split from
  `adminFullName`, lower-cased official email, joining date = registration date,
  `ACTIVE`, `tenant_user_id` linked, `VRE-0001`, system-actor `EMPLOYEE_CREATED`.
  It bypasses request-bound validation and links an existing employee with the
  same email instead of duplicating. `TenantRoleService` exposes the four global
  built-in roles read-only (fixed order, live permission and member counts,
  `404` for unknown/platform roles). V78 grants `TENANT_ADMIN` every active
  permission of `HR_ADMIN` (85 vs 80/41/23), making it the highest-privilege
  tenant role.

## Phase 9 - Security and Production Readiness

Phase 9 keeps the modular monolith and adds no new business module beyond
audit reads, employee account provisioning/deprovisioning, and the manual
scheduler trigger. It introduces the following decisions.

54. **Audit is append-only and transactional (D-54).** Every state-changing
    service writes `polar_audit.audit_events` inside its existing business
    transaction, so the business row and its audit row commit or roll back
    together. A database trigger rejects `UPDATE` and `DELETE` for every role.
    `safe_metadata` carries only the smallest useful snapshot; the audit
    service filters credential, token, contact, address, birth-date, salary,
    and government-identifier keys. The tenant feed and the platform feed share
    one table but not one audience.

55. **Audit RLS separates tenant and platform rows (D-55).** Tenant rows
    (`tenant_id IS NOT NULL`) require the transaction-local `app.tenant_id`.
    Platform rows (`tenant_id IS NULL`) require the transaction-local
    `app.is_platform_admin = 'true'` flag (V27), set only by
    `PlatformAdminTransactionCallback` in the platform read path. PostgreSQL
    ORs permissive policies, so the flag is what prevents a tenant session from
    seeing platform events at the database layer rather than relying on the
    application filter alone. The tenant endpoint requires `AUDIT_LOG_READ`
    and filters its tenant explicitly; the platform endpoint requires
    `PLATFORM_ADMIN` and filters `tenant_id IS NULL`. Tenant reads run inside
    `TenantAwareTransactionCallback`; writes inherit the business transaction.
    Cross-audience reads are rejected at both layers.

56. **Scheduled work is isolated per tenant (D-56).** `TenantJobRunner` creates
    the `sys_job_runs` row in one committed tenant transaction, executes the
    job in a second tenant transaction, and records `FAILED` in a third if the
    work throws. One tenant's failure cannot roll back another tenant's rows or
    stop the dispatcher loop. Cron dispatch is wired but disabled by default
    (`SCHEDULER_ENABLED=false`) until an operator verifies backups. Tenant
    administrators can trigger a job manually through
    `POST /api/v1/scheduler/jobs/{jobName}/run`, which is audited.

57. **Auto-absent uses the policy window and skips protected days (D-57).**
    `AutoAbsentJob` marks only unmarked working days strictly older than
    `att_policies.auto_absent_window_hours` (1-168, default 48). It skips locked
    periods, existing records, holidays, weekly offs, and approved leave. The
    synthetic record has no check-in/out stamps or sources and is written with
    the system actor; the database CHECK therefore remains satisfied.

58. **Leave accrual is a period post with a database idempotency marker
    (D-58).** `LeaveAccrualJob` posts one `ACCRUAL` ledger entry per applicable
    monthly/quarterly/yearly policy period, using
    `lev_leave_policies.last_accrual_run_at` to make a second run in the same
    period a no-op. Accrual policies open at zero; a zero-amount opening ledger
    row is not written because the ledger rejects zero amounts. The balance
    remains a cache of the append-only ledger (D-42).

59. **Provisioning links an employee to one tenant user (D-59).** HR with
    `EMPLOYEE_PROVISION_USER` creates the tenant user, assigns `EMPLOYEE`,
    links `emp_employees.tenant_user_id`, and writes
    `EMPLOYEE_USER_PROVISIONED` in one tenant transaction. The placeholder
    password is random and never returned. Email delivery happens after commit,
    so SMTP failure does not roll back a valid account; the response reports
    `onboardingEmailSent`. Deprovisioning soft-deletes the user, revokes all
    refresh tokens, clears the link, and audits the change. Existing
    unprovisioned employees still resolve self-service identity by
    `official_email`; guards try `tenant_user_id` first, then that fallback.

60. **Onboarding reuses the one-time email token (D-60).**
    `POST /api/v1/auth/onboarding` accepts the provisioning token plus a new
    password, marks the email verified, sets the password, and revokes existing
    refresh tokens in one tenant transaction. The token is single-use and
    expiry-checked; reuse returns `400 INVALID_TOKEN`.

61. **HTTP hardening is layered, with TLS at the edge or in Spring (D-61).**
    `SecurityHeadersFilter` adds CSP, frame, referrer, content-type, and
    permissions headers; HSTS is added only in the `prod` profile.
    `RateLimitFilter` applies per-IP fixed windows to login (10/60s),
    forgot-password (5/300s), and register (3/3600s), while tests disable it.
    The prod profile rejects both tenant headers, disables API docs, sets
    secure refresh cookies, and requires SMTP/TLS settings. CI adds dependency
    review, secret-pattern scanning, and Dependabot updates.

62. **Observability and recovery are first-class (D-62).**
    `CorrelationIdFilter` puts a request id in MDC, responses, and audit rows;
    `logback-spring.xml` emits structured logs and JSON in prod. Micrometer
    exposes check-in, check-out, leave-approved, leave-rejected, and tagged
    scheduler counters; `ScheduledJobsHealthIndicator` reports `DOWN` when an
    active tenant has no successful run inside roughly twice the cron window.
    `database/backup.sh` writes a verified compressed custom-format dump and
    `database/restore.sh` restores into a fresh database and runs a smoke
    query. `docs/DEPLOYMENT.md` and `docs/OPERATIONS.md` document the release,
    backup, restore, and incident procedures.
