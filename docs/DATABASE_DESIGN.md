# Database Design

## Phase 1: Foundation

Phase 1 creates **no business tables**. Migration
`V1__create_foundation_schema.sql` creates only the module schemas:

```text
polar_sys
polar_tenant
polar_auth
polar_iam
polar_org
polar_emp
polar_att
polar_lev
polar_shift
polar_audit
polar_notif
```

PostgreSQL folds unquoted identifiers to lowercase, so the logical schema name
`POLAR_<MODULE>` is stored as `polar_<module>`.

No employee, attendance, leave, shift, or other HR business table exists in
Phase 1. Flyway records applied migrations in its own `flyway_schema_history`
table. A separate `schema_meta` table is not used because Flyway already provides
migration tracking.

## Time Handling

- Audit timestamps (`created_at`, `updated_at`, `deleted_at`) use `TIMESTAMPTZ`
  and remain timezone-aware.
- Application code uses `OffsetDateTime` or `Instant` for these values, never
  `LocalDateTime`.
- The JVM default timezone is not changed.
- Jackson renders timestamps in `Asia/Kolkata` through
  `spring.jackson.time-zone`.
- Hibernate binds JDBC timestamps in `Asia/Kolkata` through
  `hibernate.jdbc.time_zone`.
- The PostgreSQL session timezone is set per connection with the JDBC URL
  option:
  `jdbc:postgresql://localhost:5440/polar_hrms?stringtype=unspecified&TimeZone=Asia%2FKolkata`
- PostgreSQL 17 rejects the legacy `Asia/Calcutta` alias. The pgjdbc driver
  sends the JVM default timezone as a startup parameter before URL options are
  applied, so a Windows host whose JVM reports `Asia/Calcutta` must start the
  backend with the launch flag `-Duser.timezone=Asia/Kolkata`. This is a host
  launch workaround for the driver, not an application-level default; Linux
  hosts (CI and production) use `UTC` as the JVM default and rely on the URL
  option alone.
- **Windows dev hosts require `-Duser.timezone=Asia/Kolkata` via the pom
  `windows-timezone` profile; Linux hosts need no flag.**
- Shift start and end times are `TIME` wall-clock values, not `TIMESTAMPTZ`.
  They are interpreted in the organization-profile timezone only; a shift never
  carries its own timezone (D-29).
- `shift_shifts.is_overnight` is generated from the wall-clock values as
  `end_time <= start_time`. Overnight shifts are stored unchanged
  (`22:00`-`06:00`) and are never normalized to a next-day instant.
- Current-shift responses resolve `endsAtLocal` from `asOfDate` plus
  `is_overnight`, so consumers receive the concrete next-day end instant without
  the database rewriting shift history.
- Attendance calendar fields (`att_records.attendance_date`,
  `att_regularization_requests.attendance_date`, `att_holidays.holiday_date`)
  are `DATE` values in the tenant timezone. Attendance check-in/check-out and
  expected-window columns are `TIMESTAMPTZ`; the API renders them as instants.
- `att_records.attendance_date` is the date the shift starts (D-33). An
  overnight shift that starts on 2026-01-01 and ends on 2026-01-02 is stored on
  2026-01-01, and the early-morning check-in tail belongs to that row.
- `att_records` snapshots the shift wall-clock times, expected instants, break
  minutes, and calculated metrics, so editing a shift definition never rewrites
  historical attendance.

## Naming Conventions

### Schemas

Logical schema name: `POLAR_<MODULE>`.

Examples: `POLAR_SYS`, `POLAR_TENANT`, `POLAR_AUTH`, `POLAR_IAM`, `POLAR_ORG`,
`POLAR_EMP`, `POLAR_ATT`, `POLAR_LEV`, `POLAR_SHIFT`, `POLAR_AUDIT`,
`POLAR_NOTIF`.

### Tables

Table name: `<MODULE>_<ENTITY_PLURAL>`.

Examples:

- `POLAR_TENANT.TENANT_USERS`
- `POLAR_SYS.SYS_APP_SETTINGS`
- `POLAR_ORG.ORG_DEPARTMENTS`
- `POLAR_EMP.EMP_EMPLOYEES`
- `POLAR_ATT.ATT_RECORDS`
- `POLAR_LEV.LEV_REQUESTS`
- `POLAR_SHIFT.SHIFT_SHIFTS`
- `POLAR_AUDIT.AUDIT_EVENTS`
- `POLAR_NOTIF.NOTIF_NOTIFICATIONS`

### Primary Keys

Primary key column: `<ENTITY_SINGULAR>_ID`.

Examples: `TENANT_USER_ID`, `SETTING_ID`, `DEPARTMENT_ID`, `EMPLOYEE_ID`,
`ATTENDANCE_ID`, `LEAVE_REQUEST_ID`, `SHIFT_ID`, `AUDIT_ID`, `NOTIFICATION_ID`.

Primary keys are UUIDs. The database default is `gen_random_uuid()`.

## Mandatory Common Columns

Every ordinary, mutable, tenant-owned business master table must contain the
following columns, in addition to its business-specific columns:

| Column | Type | Null | Default |
| --- | --- | --- | --- |
| `<ENTITY>_ID` | `UUID` | NO | `gen_random_uuid()` |
| `tenant_id` | `UUID` | NO | None |
| `status` | `SMALLINT` | NO | `1` |
| `is_active` | `BOOLEAN` | NO | `TRUE` |
| `is_deleted` | `BOOLEAN` | NO | `FALSE` |
| `created_by` | `UUID` | NO | None |
| `created_at` | `TIMESTAMPTZ` | NO | `CURRENT_TIMESTAMP` |
| `updated_by` | `UUID` | NO | None |
| `updated_at` | `TIMESTAMPTZ` | NO | `CURRENT_TIMESTAMP` |
| `deleted_by` | `UUID` | YES | `NULL` |
| `deleted_at` | `TIMESTAMPTZ` | YES | `NULL` |
| `row_version` | `BIGINT` | NO | `1` |
| `remarks` | `TEXT` | YES | `NULL` |

Every table with these columns must enforce:

```sql
CHECK (status IN (0, 1, 2))
CHECK (is_active = (status = 1 AND is_deleted = FALSE))
CHECK (
    (is_deleted = FALSE AND deleted_by IS NULL AND deleted_at IS NULL)
    OR
    (is_deleted = TRUE AND deleted_by IS NOT NULL AND deleted_at IS NOT NULL)
)
CHECK (row_version >= 1)
```

## Tenant-Safe Constraints

- Unique indexes on tenant-scoped business keys must include `tenant_id`.
- Composite foreign keys must include `tenant_id` when the reference stays within
  the same tenant ownership boundary.
- Tenant-owned tables must have an index that starts with `tenant_id`.
- Application queries must be scoped to the authenticated tenant even when RLS is
  enabled.

## Flyway Migration Convention

- Location: `backend/src/main/resources/db/migration/`
- File name: `V{version}__{description}.sql`
- Examples: `V1__create_foundation_schema.sql`,
  `V2__create_tenant_module.sql`, `V7__create_auth_module.sql`,
  `V8__platform_admin_grants.sql`
- Versions are sequential and never edited after being applied.
- Flyway runs automatically at backend startup with `spring.flyway.enabled=true`.
- Hibernate does not create or update the schema; `ddl-auto` is not used.
- There is no Java `DatabaseInitializer` and no manual DDL bootstrap.
- If Flyway reports `Unsupported Database: PostgreSQL 17`, add or update
  `org.flywaydb:flyway-database-postgresql`. Never downgrade PostgreSQL.

## Row-Level Security

Phase 1 has no tenant-owned tables, so no RLS policy is installed yet. Every
tenant-owned table introduced from Phase 2 onward must have:

1. `ENABLE ROW LEVEL SECURITY`.
2. `FORCE ROW LEVEL SECURITY`.
3. A tenant policy based on
   `current_setting('app.tenant_id', true)`.
4. Tenant context set transaction-locally with
   `set_config('app.tenant_id', ?, true)`.
5. An application role with `NOSUPERUSER` and `NOBYPASSRLS`.
6. Cross-tenant isolation tests before the module is considered complete.

## Phase 2: SaaS Multi-Tenant Foundation (Delivered)

Phase 2 delivers the complete multi-tenant foundation via migrations V2–V6.

### Full Table Inventory (Phase 2)

| Schema | Table | Primary Key |
|--------|-------|-------------|
| `polar_tenant` | `tenant_tenants` | `tenant_id` |
| `polar_tenant` | `tenant_users` | `tenant_user_id` |
| `polar_tenant` | `tenant_status_history` | `status_change_id` |
| `polar_iam` | `iam_roles` | `role_id` |
| `polar_iam` | `iam_permissions` | `permission_id` |
| `polar_iam` | `iam_role_permissions` | `role_permission_id` |
| `polar_iam` | `iam_user_role_assignments` | `user_role_assignment_id` |
| `polar_sys` | `sys_platform_users` | `platform_user_id` |
| `polar_sys` | `sys_app_settings` | `setting_id` |

All tenant-owned tables include the mandatory common columns (see **Mandatory Common Columns** above). Global and platform tables omit `tenant_id`.

### RLS Classification

| Table | Classification | RLS | Notes |
|-------|----------------|-----|-------|
| `tenant_tenants` | registry | no | Platform-service-scoped; accessed only by platform services |
| `tenant_users` | tenant-owned | ENABLE + FORCE | Policy: `tenant_id = current_setting('app.tenant_id', true)::uuid` |
| `tenant_status_history` | tenant-owned | ENABLE + FORCE | Append-only; trigger prevents UPDATE/DELETE |
| `iam_user_role_assignments` | tenant-owned | ENABLE + FORCE | Policy: `tenant_id = current_setting('app.tenant_id', true)::uuid` |
| `iam_roles` | global | no | Seeded reference data, `tenant_id` is NULL |
| `iam_permissions` | global | no | Seeded reference data, `tenant_id` is NULL |
| `iam_role_permissions` | global | no | Seeded reference data, `tenant_id` is NULL |
| `sys_platform_users` | platform | no | Platform admin accounts only |
| `sys_app_settings` | platform | no | Global application settings |

### Append-Only Trigger on `tenant_status_history`

```sql
CREATE OR REPLACE FUNCTION polar_tenant.prevent_status_history_mutation()
RETURNS TRIGGER LANGUAGE plpgsql AS $$
BEGIN
  IF TG_OP IN ('UPDATE', 'DELETE') THEN
    RAISE EXCEPTION 'tenant_status_history is append-only; % not allowed', TG_OP;
  END IF;
  RETURN NEW;
END $$;

CREATE TRIGGER trg_tenant_status_history_append_only
BEFORE UPDATE OR DELETE ON polar_tenant.tenant_status_history
FOR EACH ROW EXECUTE FUNCTION polar_tenant.prevent_status_history_mutation();
```

**Rationale:** Tenant status changes are an immutable audit trail. Once recorded, a status change must never be modified or deleted, ensuring a complete history for compliance and debugging.

### Seeded Data (Migration V3 + V4)

**Global roles** (`iam_roles`, `tenant_id` = NULL):
1. `PLATFORM_ADMIN` — platform administration
2. `TENANT_ADMIN` — tenant administration
3. `HR_ADMIN` — HR module administration
4. `MANAGER` — team management
5. `EMPLOYEE` — self-service access

**Permission catalog** (`iam_permissions`) covers the four tenant roles (TENANT_ADMIN, HR_ADMIN, MANAGER, EMPLOYEE) with granular permissions per module. `iam_role_permissions` links each role to its permissions.

**Platform admin** (`sys_platform_users`):
- One placeholder record: `email='platform.admin@polar.local'`, `password_hash='CHANGE_ME_AT_RUNTIME'`. V71 had replaced it with a committed credential; V82 resets it back to the placeholder and the runtime bootstrap sets the email and hash from `APP_PLATFORM_ADMIN_EMAIL` / `APP_PLATFORM_ADMIN_PASSWORD`.
- `PlatformAdminSeedGuard` (see ARCHITECTURE.md Decision 13) refuses to start on `prod` profile if this hash is unchanged.

### Runtime Role: `polar_runtime`

Created by migration V6 (`create_runtime_role.sql`):

```sql
CREATE ROLE polar_runtime WITH
  NOSUPERUSER
  NOBYPASSRLS
  NOCREATEDB
  NOCREATEROLE
  LOGIN;

GRANT USAGE ON SCHEMA polar_tenant, polar_iam, polar_sys TO polar_runtime;
GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA polar_tenant, polar_iam, polar_sys TO polar_runtime;
ALTER DEFAULT PRIVILEGES IN SCHEMA polar_tenant, polar_iam, polar_sys
  GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO polar_runtime;
```

The role cannot bypass RLS, create databases, create roles, or become superuser. All application runtime queries execute as this role.

## Phase 3: Authentication and Authorization (Delivered)

Phase 3 delivers the authentication schema via migrations V7–V8.

### Auth Table Inventory (Phase 3)

| Schema | Table | Primary Key | RLS |
|--------|-------|-------------|-----|
| `polar_auth` | `auth_refresh_tokens` | `refresh_token_id` | ENABLE + FORCE |
| `polar_auth` | `auth_email_verifications` | `verification_id` | ENABLE + FORCE |
| `polar_auth` | `auth_password_resets` | `password_reset_id` | ENABLE + FORCE |
| `polar_auth` | `auth_login_attempts` | `login_attempt_id` | none (pre-auth; no email) |

The three tenant-owned auth tables include the mandatory common columns and a
composite foreign key `(tenant_id, tenant_user_id)` to
`polar_tenant.tenant_users`. Their token hashes are globally unique because
lookups happen before tenant context exists.

### Token Storage

- **Refresh tokens** (`auth_refresh_tokens`): `token_hash` (SHA-256 hex),
  `issued_at`, `expires_at`, `revoked_at`, `replaced_by` (self-referencing FK),
  `user_agent`, and `ip_address`. Rotation writes a new row and sets
  `replaced_by` on the old row. Reuse of a revoked/rotated token revokes the
  whole family.
- **Email verifications** (`auth_email_verifications`): `token_hash`,
  `expires_at`, `verified_at`. Single-use, 24-hour TTL.
- **Password resets** (`auth_password_resets`): `token_hash`, `expires_at`,
  `used_at`. Single-use, 60-minute TTL; a successful reset also revokes all
  refresh tokens for the user.
- Raw tokens are never stored. Only deterministic SHA-256 hex hashes are
  persisted. The tokens are high-entropy `SecureRandom` values, so a fast hash
  is appropriate and allows direct indexed lookup.

### Pre-Authentication Lookup Functions

Migration V7 creates four `SECURITY DEFINER` functions in `polar_auth`:

- `fn_lookup_login_user(email)`
- `fn_lookup_refresh_token(token_hash)`
- `fn_lookup_email_verification(token_hash)`
- `fn_lookup_password_reset(token_hash)`

They are owned by `polar_auth_lookup` (`NOLOGIN`, `NOSUPERUSER`,
`NOCREATEDB`, `NOCREATEROLE`, `BYPASSRLS`) and use a fixed
`search_path = pg_catalog, ...`. `polar_runtime` receives only `EXECUTE`;
`PUBLIC` privileges are revoked in V8. This is the only path that reads
tenant-owned auth rows without `app.tenant_id`, and it exposes only the
columns required by the pre-authentication flow.

### RLS Classification (Phase 3)

| Table | Classification | RLS | Notes |
|-------|----------------|-----|-------|
| `auth_refresh_tokens` | tenant-owned | ENABLE + FORCE | Policy: `tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid` |
| `auth_email_verifications` | tenant-owned | ENABLE + FORCE | Same tenant policy |
| `auth_password_resets` | tenant-owned | ENABLE + FORCE | Same tenant policy |
| `auth_login_attempts` | pre-auth audit | no | No `tenant_id`; written/read only by `AuthLoginAttemptService`; `email_hash` only (HMAC-SHA-256); contains no passwords or tokens |

`auth_login_attempts` is intentionally outside RLS because login is
pre-authentication and rate limiting is keyed by the hashed login identifier
(`email_hash`, added in V28). IP addresses are recorded for audit but do not
affect the lock. The table carries no credentials and no readable personal
data. Rows older than 90 days are purged by `AuthLoginAttemptService` on write
(at most once per hour).

### Runtime Grants (V8)

V8 grants `polar_runtime`:

- `USAGE` on schema `polar_auth`.
- `SELECT, INSERT, UPDATE, DELETE` on all tables in `polar_auth`.
- `USAGE` on all sequences in `polar_auth`.
- `EXECUTE` on the four pre-authentication lookup functions.
- Default privileges for future `polar_auth` tables, sequences, and functions.

The runtime role remains `NOBYPASSRLS`. The lookup functions remain the only
RLS-bypassing path.

### Auth Permission Seeds

V7 seeds five permissions: `AUTH_LOGIN`, `AUTH_LOGOUT`, `AUTH_REFRESH`,
`AUTH_VERIFY_EMAIL`, and `AUTH_RESET_PASSWORD`. They are assigned to the
global `TENANT_ADMIN`, `HR_ADMIN`, `MANAGER`, and `EMPLOYEE` roles.
`PLATFORM_ADMIN` deliberately receives none of them because platform
administrators do not use the tenant login flow.

## Phase 4: Organization and Core HR (Delivered)

Phase 4 delivers the organization and core-HR schema via migrations V9–V12.
All ten new tables are tenant-owned and receive the same RLS treatment as the
Phase 2 and Phase 3 tenant tables.

### Organization and Employee Table Inventory (Phase 4)

| Schema | Table | Primary Key | RLS |
|--------|-------|-------------|-----|
| `polar_org` | `org_organization_profiles` | `organization_profile_id` | ENABLE + FORCE |
| `polar_org` | `org_departments` | `department_id` | ENABLE + FORCE |
| `polar_org` | `org_designations` | `designation_id` | ENABLE + FORCE |
| `polar_org` | `org_branches` | `branch_id` | ENABLE + FORCE |
| `polar_org` | `org_work_locations` | `work_location_id` | ENABLE + FORCE |
| `polar_org` | `org_employment_types` | `employment_type_id` | ENABLE + FORCE |
| `polar_emp` | `emp_employees` | `employee_id` | ENABLE + FORCE |
| `polar_emp` | `emp_employee_addresses` | `employee_address_id` | ENABLE + FORCE |
| `polar_emp` | `emp_employee_contacts` | `employee_contact_id` | ENABLE + FORCE |
| `polar_emp` | `emp_employee_documents` | `employee_document_id` | ENABLE + FORCE |

Every table carries the mandatory common columns: surrogate UUID primary key,
`tenant_id`, `status`, `is_active`, `is_deleted`, `created_by`, `created_at`,
`updated_by`, `updated_at`, `deleted_by`, `deleted_at`, `row_version`, and
`remarks`. The active/deleted consistency checks are the same as Phase 2.

### Tenant-Safe Constraints (Phase 4)

- **Composite tenant foreign keys:** child tables reference parents through
  `(tenant_id, <parent_id>)`. Parents expose the required unique key, for
  example `UNIQUE (tenant_id, department_id)`. Cross-tenant references are
  rejected by the database.
- **Organization profile:** one row per tenant via `UNIQUE (tenant_id)`. The
  row also holds `employee_code_prefix` and `employee_code_next_number` for
  generated employee codes.
- **Department hierarchy:** `parent_department_id` is a composite self-FK;
  `CHECK (parent_department_id <> department_id)` blocks direct self-parenting
  and the service validates deeper cycles.
- **Employee references:** `department_id`, `designation_id`,
  `employment_type_id`, `work_location_id`, and `reporting_manager_id` are all
  composite tenant FKs. `CHECK (reporting_manager_id <> employee_id)` blocks
  direct self-management; the service rejects manager cycles.
- **Employment status:** `CHECK` restricts `employment_status` to `ACTIVE`,
  `INACTIVE`, `ON_NOTICE`, and `TERMINATED`. Gender is `MALE`, `FEMALE`,
  `OTHER`, or null. Work experience must be non-negative.
- **Address types:** `CURRENT` or `PERMANENT`; a partial unique index on
  `(tenant_id, employee_id, address_type) WHERE is_deleted = FALSE` allows at
  most one live address per type per employee.
- **Contact types:** `PERSONAL_EMAIL`, `PERSONAL_PHONE`, or `EMERGENCY`.
- **Documents:** `expiry_date >= issued_date` when both are present.
- **PIN codes:** Indian six-digit format `^[1-9][0-9]{5}$` when present;
  countries are two characters.
- **Tenant-scoped business keys:** partial unique indexes on non-deleted rows
  enforce `(tenant_id, department_code)`, `(tenant_id, designation_code)`,
  `(tenant_id, branch_code)`, `(tenant_id, work_location_code)`,
  `(tenant_id, employment_type_code)`, `(tenant_id, employee_code)`, and
  `(tenant_id, lower(official_email))`.
- **Tenant-leading indexes:** every table has a `tenant_id`-leading index, and
  relationship columns have composite indexes such as
  `(tenant_id, reporting_manager_id)`, `(tenant_id, department_id)`,
  `(tenant_id, designation_id)`, `(tenant_id, branch_id)`, and
  `(tenant_id, employee_id)`.

### RLS Classification (Phase 4)

| Table | Classification | RLS | Notes |
|-------|----------------|-----|-------|
| `org_organization_profiles` | tenant-owned | ENABLE + FORCE | Standard tenant policy |
| `org_departments` | tenant-owned | ENABLE + FORCE | Standard tenant policy |
| `org_designations` | tenant-owned | ENABLE + FORCE | Standard tenant policy |
| `org_branches` | tenant-owned | ENABLE + FORCE | Standard tenant policy |
| `org_work_locations` | tenant-owned | ENABLE + FORCE | Standard tenant policy |
| `org_employment_types` | tenant-owned | ENABLE + FORCE | Standard tenant policy |
| `emp_employees` | tenant-owned | ENABLE + FORCE | Standard tenant policy |
| `emp_employee_addresses` | tenant-owned | ENABLE + FORCE | Standard tenant policy |
| `emp_employee_contacts` | tenant-owned | ENABLE + FORCE | Standard tenant policy |
| `emp_employee_documents` | tenant-owned | ENABLE + FORCE | Standard tenant policy |

All policies use:

```sql
tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid
```

For `ALL` commands with the same `USING` and `WITH CHECK` expression. With no
tenant setting, the right-hand side is `NULL` and no rows are visible. FORCE
applies the policy to the table owner as well.

### Runtime Grants (V12)

V12 grants `polar_runtime`:

- `USAGE` on schemas `polar_org` and `polar_emp`.
- `SELECT, INSERT, UPDATE, DELETE` on all tables in both schemas.
- `USAGE` on all sequences in both schemas.
- Default privileges for future tables and sequences in both schemas.

The runtime role remains `NOBYPASSRLS`; the grants never bypass V11 policies.

### Organization Profile Backfill (V12)

V12 loops over non-deleted tenants and inserts a profile with the tenant's
legal name when one does not already exist
(`ON CONFLICT (tenant_id) DO NOTHING`). Because FORCE RLS also applies to the
migration owner, the loop sets `app.tenant_id` per tenant and clears it after
the loop. New tenants receive a profile during registration instead.

### Phase 4 Permission Seeds (V12)

V12 seeds 17 permissions (`...000223`–`...000239`):

| Code | Purpose |
|------|---------|
| `ORG_DEPARTMENT_READ` / `_WRITE` | Department master data |
| `ORG_DESIGNATION_READ` / `_WRITE` | Designation master data |
| `ORG_BRANCH_READ` / `_WRITE` | Branch master data |
| `ORG_WORK_LOCATION_READ` / `_WRITE` | Work-location master data |
| `ORG_EMPLOYMENT_TYPE_READ` / `_WRITE` | Employment-type master data |
| `ORG_PROFILE_READ` / `_WRITE` | Organization profile |
| `EMPLOYEE_READ` / `EMPLOYEE_WRITE` | Full employee directory and administration |
| `EMPLOYEE_READ_SELF` | Own employee record |
| `EMPLOYEE_READ_TEAM` | Direct and indirect reports |
| `EMPLOYEE_STATUS_WRITE` | Employment-status transitions |

Role mapping: `TENANT_ADMIN` and `HR_ADMIN` receive every `ORG_*` and
`EMPLOYEE_*` permission; `MANAGER` receives every `ORG_*_READ` plus
`EMPLOYEE_READ_TEAM` and `EMPLOYEE_READ_SELF`; `EMPLOYEE` receives only
`EMPLOYEE_READ_SELF`. `PLATFORM_ADMIN` receives none because it has no tenant
context.

## Phase 4.5: Core HR Hardening (Delivered)

Phase 4.5 closes the Phase 4 employee-history retention gap with migration
V13. It adds one append-only tenant-owned table and tightens employee contact
validation. V1–V12 are unchanged.

### Employee History Table (V13)

| Schema | Table | Primary Key | RLS |
|--------|-------|-------------|-----|
| `polar_emp` | `emp_employee_history` | `employee_history_id` | ENABLE + FORCE |

`emp_employee_history` stores `tenant_id`, `employee_id`, `change_type`,
`old_value` (JSONB), `new_value` (JSONB), `effective_from`, `changed_by`, and
`change_reason`. It also carries `created_by`, `created_at`, `row_version`, and
`remarks`.

Append-only exception: the table intentionally has no `updated_by`,
`updated_at`, `deleted_by`, `deleted_at`, `is_deleted`, or `is_active` columns,
matching `tenant_status_history`. A `BEFORE UPDATE OR DELETE` trigger
(`trg_emp_employee_history_append_only`) raises unconditionally, so history
rows cannot be rewritten even by the table owner.

`change_type` is restricted to `EMPLOYMENT_STATUS`, `DEPARTMENT`,
`DESIGNATION`, `REPORTING_MANAGER`, `WORK_LOCATION`, and `EMPLOYMENT_TYPE`.
One row is inserted per changed field. `old_value` and `new_value` are JSONB
snapshots that include the display name at the time of the change. The
`(tenant_id, employee_id)` foreign key is composite, so history cannot point at
another tenant's employee.

### History Indexes and RLS (V13)

- `ix_emp_employee_history_tenant_employee_effective` on
  `(tenant_id, employee_id, effective_from DESC, employee_history_id)`.
- `ix_emp_employee_history_tenant_change_type` on
  `(tenant_id, change_type, effective_from DESC)`.
- `ENABLE` + `FORCE ROW LEVEL SECURITY` with the standard policy:
  `tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid`,
  using the same `WITH CHECK` for `ALL` commands.

### Employee Contact Check (V13)

`ck_emp_employees_contact_number` requires `contact_number` to be `NULL` or an
Indian mobile number: optional `+91`, `0091`, or `0` prefix, then ten digits
starting with 6-9, with at most one space or hyphen after the prefix and between
the five-digit groups. Existing employee rows must satisfy the constraint when
the migration runs.

## Phase 5: Shift Management (Delivered)

Phase 5 adds shift master data and effective-dated employee assignments in
`polar_shift`. Migration V14 creates the tables, constraints, indexes, and the
`btree_gist` extension; V15 adds runtime grants, forced RLS, and the shift
permission seeds; V16 adds the nullable applicable work location and its
partial index. V1-V13 are unchanged; V14-V16 are the Phase 5 migrations.

### Shift Table Inventory (Phase 5)

| Table | Purpose | Key columns |
|-------|---------|-------------|
| `shift_shifts` | Tenant shift definitions | `shift_id`, `tenant_id`, `shift_code`, `shift_name`, `start_time`, `end_time`, `break_duration_minutes`, `grace_period_minutes`, `applicable_work_location_id`, generated `is_overnight`, `description`, common columns |
| `shift_working_days` | Weekly working-day pattern | `shift_working_day_id`, `tenant_id`, `shift_id`, `day_of_week` (1 Monday - 7 Sunday), common columns |
| `shift_assignments` | Effective-dated employee assignments | `shift_assignment_id`, `tenant_id`, `employee_id`, `shift_id`, `effective_from`, `effective_to`, `assigned_by`, `change_reason`, common columns |

All three tables use UUID primary keys, the mandatory common columns, and
tenant-leading indexes.

### Shift Constraints (V14)

- `shift_shifts.shift_code` is normalized to uppercase and constrained to
  `^[A-Z0-9-]{2,40}$`. A partial unique index
  `uq_shift_shifts_tenant_code` enforces uniqueness per tenant among
  non-deleted rows.
- `start_time <> end_time`. Times are `TIME` wall-clock values with no timezone
  column; the organization profile supplies the tenant timezone (D-29).
- `is_overnight` is `GENERATED ALWAYS AS (end_time <= start_time) STORED`.
  Overnight shifts keep their entered values (for example `22:00`-`06:00`) and
  are never normalized to `22:00`-`30:00`.
- `break_duration_minutes` is 0-240; `grace_period_minutes` is 0-120.
- `day_of_week` is 1-7 and unique per `(tenant_id, shift_id)`.
- `effective_to` is null or `>= effective_from`.
- `shift_shifts.applicable_work_location_id` is nullable. `NULL` means the
  shift applies to every work location in the tenant (D-30).
- Composite tenant foreign keys:
  - `shift_working_days (tenant_id, shift_id)` ->
    `shift_shifts (tenant_id, shift_id)`;
  - `shift_shifts (tenant_id, applicable_work_location_id)` ->
    `polar_org.org_work_locations (tenant_id, work_location_id)`;
  - `shift_assignments (tenant_id, employee_id)` ->
    `polar_emp.emp_employees (tenant_id, employee_id)`;
  - `shift_assignments (tenant_id, shift_id)` ->
    `shift_shifts (tenant_id, shift_id)`;
  - `shift_assignments (tenant_id, assigned_by)` ->
    `polar_tenant.tenant_users (tenant_id, tenant_user_id)`.
- `ex_shift_assignments_no_overlap` is a GiST exclusion constraint over
  `(tenant_id WITH =, employee_id WITH =, daterange(effective_from,
  effective_to, '[]') WITH &&) WHERE is_deleted = FALSE`. `btree_gist`
  supplies the equality operator classes for the UUID columns. The database
  constraint is the authoritative overlap guard; services map SQLState `23P01`
  to `SHIFT_ASSIGNMENT_OVERLAP`.

### Shift Indexes (V14)

- `uq_shift_shifts_tenant_code` - partial unique `(tenant_id, shift_code)
  WHERE is_deleted = FALSE`.
- `ix_shift_shifts_tenant_active` - `(tenant_id, is_active, is_deleted)`.
- `ix_shift_shifts_tenant_applicable_location` (V16) - partial
  `(tenant_id, applicable_work_location_id) WHERE
  applicable_work_location_id IS NOT NULL AND is_deleted = FALSE`.
- `ix_shift_working_days_tenant_shift` - `(tenant_id, shift_id)`.
- `ix_shift_assignments_tenant_employee_from` -
  `(tenant_id, employee_id, effective_from DESC)`.
- `ix_shift_assignments_tenant_shift_from` -
  `(tenant_id, shift_id, effective_from DESC)`.

### RLS Classification (Phase 5)

`shift_shifts`, `shift_working_days`, and `shift_assignments` use `ENABLE` +
`FORCE ROW LEVEL SECURITY` with the standard policy:

```sql
tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid
```

The same expression is used for `WITH CHECK`, so cross-tenant inserts and
updates fail even when the runtime role holds table DML grants.

### Runtime Grants (V15)

`polar_runtime` receives `USAGE` on `polar_shift`, `SELECT`, `INSERT`,
`UPDATE`, `DELETE` on all tables in the schema, and `USAGE` on sequences.
Default privileges repeat those grants for future tables and sequences.
`polar_runtime` remains `NOBYPASSRLS`; the grants do not weaken RLS.

### Phase 5 Permission Seeds (V15)

| Permission ID | Code | Assigned to |
|---------------|------|-------------|
| `...240` | `SHIFT_READ` | `TENANT_ADMIN`, `HR_ADMIN`, `MANAGER` |
| `...241` | `SHIFT_WRITE` | `TENANT_ADMIN`, `HR_ADMIN` |
| `...242` | `SHIFT_ASSIGNMENT_READ` | `TENANT_ADMIN`, `HR_ADMIN` |
| `...243` | `SHIFT_ASSIGNMENT_WRITE` | `TENANT_ADMIN`, `HR_ADMIN` |
| `...244` | `SHIFT_SELF_READ` | `TENANT_ADMIN`, `HR_ADMIN`, `MANAGER`, `EMPLOYEE` |

The legacy Phase 2 codes `SHIFT_MANAGE` and `OWN_SHIFT_VIEW` remain in the
catalog untouched; Phase 5 authorizes only the five codes above.

### Shift Design Rules (D-27 to D-32)

- **D-27:** every shift requires at least one working day. The API rejects an
  empty list, duplicate days, and days outside 1-7; the service normalizes the
  accepted list to ascending order.
- **D-28:** editing a shift updates only `shift_shifts` and
  `shift_working_days`. Existing `shift_assignments` rows are not rewritten or
  re-dated; the shift's current definition is used when an assignment is read.
  A shift with any assignment history cannot be deleted; it is deactivated
  instead.
- **D-29:** shift times are wall-clock values interpreted in the
  organization-profile timezone only. There is no per-shift timezone column and
  no timezone field in the API.
- **D-30:** a shift stores one optional applicable work location; `NULL` means
  all locations. The tenant-leading composite FK keeps the referenced location
  inside the tenant. `branch_id` is not used as a shift scope.
- **D-31:** the service rejects assigning a location-scoped shift to an
  employee whose `work_location_id` is null or different with `400
  WORK_LOCATION_MISMATCH`; the GiST constraint remains the overlap authority.
- **D-32:** reassignment with a later `effective_from` closes the previous open
  range on `new.effective_from - 1 day` in the same transaction. The GiST
  exclusion constraint is re-checked before commit and is never disabled or
  weakened.

## Phase 6: Attendance Management (Delivered)

Phase 6 adds daily attendance, configurable policy and holidays, employee
regularization requests, append-only attendance history, and manual period locks
in `polar_att`. Migration V17 creates the core tables and history trigger, V18
creates the workflow tables, V19 adds runtime grants, forced RLS, the
default-policy backfill, and 13 attendance permission seeds, and V20 extends the
regularization request-state constraints with `CANCELLED`. V1-V16 are unchanged.

### Attendance Table Inventory (Phase 6)

| Table | Purpose | Key columns |
|-------|---------|-------------|
| `att_policies` | One attendance policy per tenant | `attendance_policy_id`, `tenant_id`, `policy_name`, `standard_start_time`, `standard_end_time`, `grace_period_minutes`, `early_departure_grace_minutes`, `half_day_minimum_minutes`, `full_day_minimum_minutes`, `weekly_off_days` (`INT[]`), `max_regularization_days_back`, common columns |
| `att_holidays` | Tenant-wide or location-scoped holidays | `holiday_id`, `tenant_id`, `holiday_date`, `holiday_name`, nullable `applicable_work_location_id`, common columns |
| `att_records` | One live record per employee per attendance date | `attendance_id`, `tenant_id`, `employee_id`, `attendance_date`, `attendance_status`, shift snapshot, expected/check-in/check-out instants, sources, break/worked/late/early minutes, common columns |
| `att_attendance_history` | Append-only attendance audit trail | `attendance_history_id`, `tenant_id`, `attendance_id`, `change_type`, JSONB `old_value`/`new_value`, `effective_from`, `changed_by`, `change_reason`, `created_by`, `created_at`, `row_version`, `remarks` |
| `att_regularization_requests` | Employee correction workflow | `regularization_request_id`, `tenant_id`, `employee_id`, `attendance_date`, requested instants, `request_status`, `reason`, reviewer fields, `attendance_id`, common columns |
| `att_period_locks` | Manual month lock episodes | `period_lock_id`, `tenant_id`, `lock_year`, `lock_month`, `locked`, `locked_at`, `locked_by`, `reopened_at`, `reopened_by`, common columns |

All six tables use UUID primary keys and `polar_att`. The five ordinary mutable
tables carry the mandatory common columns and their standard checks;
`att_attendance_history` intentionally omits the update/delete/active columns
because it is append-only.

### Attendance Constraints (V17-V20)

- **Status vocabulary:** `attendance_status` is restricted to `PRESENT`,
  `ABSENT`, `HALF_DAY`, `WEEKLY_OFF`, `HOLIDAY`, `ON_LEAVE`,
  `WORK_FROM_HOME`, and `NOT_MARKED`.
- **Status matrix:** `ck_att_records_status_times` requires a check-in for
  `PRESENT`, `HALF_DAY`, and `WORK_FROM_HOME`, and forbids both timestamps for
  `ABSENT`, `WEEKLY_OFF`, `HOLIDAY`, `ON_LEAVE`, and `NOT_MARKED` (D-34/D-35).
  `ck_att_records_checkout_requires_checkin` and
  `ck_att_records_checkout_after_checkin` keep the pair ordered.
- **Sources:** `check_in_source`/`check_out_source` are `SELF` or `HR` and must
  be null exactly when the matching timestamp is null.
- **Numeric ranges:** break minutes 0-240; worked minutes null or non-negative;
  late and early-departure minutes non-negative.
- **One record per employee per date:** `UNIQUE (tenant_id, employee_id,
  attendance_date)` is the duplicate check-in guard and the parent key for
  history. Soft-deleted rows still occupy the key, so a record is corrected
  rather than re-created.
- **Policy:** one row per tenant via `UNIQUE (tenant_id)`, start and end times
  must differ, grace values 0-120, half/full-day thresholds 1-1440 with
  full-day at least half-day, `weekly_off_days` has 1-7 values in 1-7, and the
  regularization window is 0-365.
- **Holidays:** a partial unique index with `NULLS NOT DISTINCT` on
  `(tenant_id, holiday_date, applicable_work_location_id) WHERE is_deleted =
  FALSE` allows one tenant-wide holiday or one holiday per location for a date.
- **Regularization:** `request_status` is `PENDING`, `APPROVED`, `REJECTED`, or
  `CANCELLED`; at least one requested timestamp is required; when both exist
  checkout must be later; the reason is 5-2000 trimmed characters. Pending and
  cancelled requests have no review outcome and a null `attendance_id`;
  approved requests must point at the record they applied to; rejected requests
  never do. A partial unique index allows at most one pending request per
  employee per date. V20 replaces the V18 column checks to add `CANCELLED`
  without changing the other states; cancellation is a terminal withdrawal and
  writes no attendance history.
- **Period locks:** `lock_year` 2000-2100, `lock_month` 1-12, and the row must
  be either locked with no reopen fields or reopened with both reopen fields and
  `reopened_at >= locked_at`. A partial unique index allows at most one active
  lock per tenant per month; reopened episodes remain as history.
- **Composite tenant foreign keys:**
  - `att_holidays (tenant_id, applicable_work_location_id)` ->
    `polar_org.org_work_locations (tenant_id, work_location_id)`;
  - `att_records (tenant_id, employee_id)` ->
    `polar_emp.emp_employees (tenant_id, employee_id)`;
  - `att_records (tenant_id, shift_id)` ->
    `polar_shift.shift_shifts (tenant_id, shift_id)`;
  - `att_attendance_history (tenant_id, attendance_id)` ->
    `att_records (tenant_id, attendance_id)`;
  - `att_attendance_history (tenant_id, changed_by)`,
    `att_regularization_requests (tenant_id, reviewed_by)`, and
    `att_period_locks (tenant_id, locked_by/reopened_by)` ->
    `polar_tenant.tenant_users (tenant_id, tenant_user_id)`;
  - `att_regularization_requests (tenant_id, employee_id)` ->
    `emp_employees`, and `(tenant_id, attendance_id)` -> `att_records`.
- All tables reference `polar_tenant.tenant_tenants (tenant_id)`.

### Attendance Indexes (V17-V18)

- `ix_att_holidays_tenant_date` - partial `(tenant_id, holiday_date) WHERE
  is_deleted = FALSE`.
- `ix_att_holidays_tenant_location_date` - partial `(tenant_id,
  applicable_work_location_id, holiday_date) WHERE
  applicable_work_location_id IS NOT NULL AND is_deleted = FALSE`.
- `ix_att_records_tenant_date_status` - `(tenant_id, attendance_date,
  attendance_status)`.
- `ix_att_records_tenant_employee_date` - `(tenant_id, employee_id,
  attendance_date DESC)`.
- `ix_att_records_tenant_employee_open` - partial `(tenant_id, employee_id)
  WHERE check_in_at IS NOT NULL AND check_out_at IS NULL AND is_deleted =
  FALSE` for the open check-in lookup.
- `ix_att_attendance_history_tenant_record` - `(tenant_id, attendance_id,
  effective_from DESC, attendance_history_id)`.
- `ix_att_regularization_requests_tenant_status_date` - `(tenant_id,
  request_status, attendance_date DESC, created_at DESC)`.
- `ix_att_regularization_requests_tenant_employee_date` - `(tenant_id,
  employee_id, attendance_date DESC, created_at DESC)`.
- `ix_att_period_locks_tenant_month` - `(tenant_id, lock_year DESC, lock_month
  DESC, locked_at DESC)`.
- `uq_att_policies_tenant` is also the tenant-leading index for the policy
  lookup.

### Append-Only Attendance History (D-37)

`att_attendance_history` follows the Phase 4.5 employee-history pattern. It has
no `updated_by`, `updated_at`, `deleted_by`, `deleted_at`, `is_deleted`, or
`is_active` columns. The `BEFORE UPDATE OR DELETE` trigger
`trg_att_attendance_history_append_only` raises unconditionally, so rows cannot
be rewritten even by the table owner. The repository exposes insert/read only.
`change_type` is restricted to `CHECK_IN`, `CHECK_OUT`, `HR_ENTRY`,
`HR_CORRECTION`, and `REGULARIZATION_APPROVED`. V23 extends the check with
`LEAVE_APPROVED` (written by leave approval) and the reserved `LEAVE_CANCELLED`.
Self check-in/check-out, HR entry/correction, regularization approval, and leave
approval write history in the same transaction as the attendance record change.

### RLS Classification (Phase 6)

All six attendance tables use `ENABLE` + `FORCE ROW LEVEL SECURITY` with the
standard policy:

```sql
tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid
```

The same expression is used for `WITH CHECK`, so cross-tenant inserts and
updates fail even when the runtime role holds DML grants.

### Runtime Grants (V19)

`polar_runtime` receives `USAGE` on `polar_att`, `SELECT`, `INSERT`,
`UPDATE`, `DELETE` on all tables in the schema, `USAGE` on sequences, `EXECUTE`
on the append-only trigger function, and matching default privileges for future
tables and sequences. The runtime role remains `NOBYPASSRLS`; the grants do not
weaken RLS.

### Default Policy Backfill (V19)

V19 loops over non-deleted tenants and inserts `Default Attendance Policy` with
the column defaults when a policy does not already exist
(`ON CONFLICT (tenant_id) DO NOTHING`). FORCE RLS applies to the migration
owner, so the loop sets `app.tenant_id` per tenant and clears it afterwards.
`TenantService.registerTenant` creates the same default policy inside the new
tenant's provisioning transaction.

### Phase 6 Permission Seeds (V19)

| Permission ID | Code | Assigned to |
|---------------|------|-------------|
| `...245` | `ATTENDANCE_SELF_READ` | `TENANT_ADMIN`, `HR_ADMIN`, `MANAGER`, `EMPLOYEE` |
| `...246` | `ATTENDANCE_CHECK_IN` | `TENANT_ADMIN`, `HR_ADMIN`, `MANAGER`, `EMPLOYEE` |
| `...247` | `ATTENDANCE_CHECK_OUT` | `TENANT_ADMIN`, `HR_ADMIN`, `MANAGER`, `EMPLOYEE` |
| `...248` | `ATTENDANCE_READ` | `TENANT_ADMIN`, `HR_ADMIN` |
| `...249` | `ATTENDANCE_TEAM_READ` | `TENANT_ADMIN`, `HR_ADMIN`, `MANAGER` |
| `...250` | `ATTENDANCE_WRITE` | `TENANT_ADMIN`, `HR_ADMIN` |
| `...251` | `ATTENDANCE_REGULARIZATION_SELF_CREATE` | `TENANT_ADMIN`, `HR_ADMIN`, `MANAGER`, `EMPLOYEE` |
| `...252` | `ATTENDANCE_REGULARIZATION_READ` | `TENANT_ADMIN`, `HR_ADMIN`, `MANAGER` |
| `...253` | `ATTENDANCE_REGULARIZATION_REVIEW` | `TENANT_ADMIN`, `HR_ADMIN`, `MANAGER` |
| `...254` | `ATTENDANCE_POLICY_READ` | `TENANT_ADMIN`, `HR_ADMIN`, `MANAGER` |
| `...255` | `ATTENDANCE_POLICY_WRITE` | `TENANT_ADMIN`, `HR_ADMIN` |
| `...256` | `ATTENDANCE_HOLIDAY_WRITE` | `TENANT_ADMIN`, `HR_ADMIN` |
| `...257` | `ATTENDANCE_PERIOD_LOCK_WRITE` | `TENANT_ADMIN`, `HR_ADMIN` |

`TENANT_ADMIN` and `HR_ADMIN` receive 13 codes, `MANAGER` 8, and `EMPLOYEE` 4.
`PLATFORM_ADMIN` receives none because it has no tenant context. The legacy
Phase 2 codes `ATTENDANCE_MANAGE`, `TEAM_ATTENDANCE_VIEW`, and
`OWN_ATTENDANCE_VIEW` remain untouched and unused by Phase 6 endpoints. No
sample attendance records, holidays, or locks are seeded.

### Attendance Design Rules (D-33 to D-38)

- **D-33:** attendance date is the shift start date. Overnight-tail check-ins
  belong to the previous day's shift; the expected window and metrics are
  snapshotted into the record.
- **D-34:** `HOLIDAY` and `WEEKLY_OFF` are non-presence statuses only when no
  check-in exists; explicit presence records are never overwritten by derived
  calendar statuses.
- **D-35:** `ON_LEAVE` was manual in Phase 6; Phase 7 approval now writes it
  automatically from approved leave (D-41), while HR manual entry remains
  available.
- **D-36:** period locks are manual month-level episodes; there is no automatic
  lock or batch job, and reopen closes the episode without deleting it.
- **D-37:** attendance history is append-only with JSONB snapshots and a
  database trigger that rejects update and delete.
- **D-38:** cancellation is an employee-owned, `PENDING`-only withdrawal that
  sets `CANCELLED`, writes no attendance history, and is blocked while the
  period is locked.

## Phase 7: Leave Management (Delivered)

Phase 7 adds configurable leave types and policies, employee leave requests with
a single approval stage, yearly balances, an append-only transactional ledger,
and an append-only approval trail in `polar_lev`. Migration V21 creates types and
policies, V22 creates requests, balances, ledger, and approvals plus their
append-only triggers, and V23 adds runtime grants, forced RLS, 13 new permission
seeds, and the authorized `LEAVE_APPROVED`/`LEAVE_CANCELLED` extension of the
attendance history change-type domain. V1-V20 are unchanged except that V23
replaces the attendance history change-type check as explicitly authorized for
Phase 7.

### Leave Table Inventory (Phase 7)

| Table | Purpose | Key columns |
|-------|---------|-------------|
| `lev_leave_types` | Tenant leave categories | `leave_type_id`, `tenant_id`, `leave_type_code`, `leave_type_name`, `is_paid`, `description`, common columns |
| `lev_leave_policies` | Effective-dated entitlement and eligibility per type/location | `leave_policy_id`, `tenant_id`, `leave_type_id`, `annual_entitlement_days`, `accrual_frequency`, carry-forward fields, `max_consecutive_days`, `half_day_allowed`, `allows_negative_balance`, approval flags, nullable `applicable_work_location_id`, `effective_from`, `effective_to`, common columns |
| `lev_leave_requests` | Employee leave application | `leave_request_id`, `tenant_id`, `employee_id`, `leave_type_id`, `start_date`, `end_date`, `half_day`, `half_day_side`, `total_days`, `reason`, `request_status`, `applied_at`, reviewer/cancellation fields, common columns |
| `lev_leave_balances` | Yearly per-employee/type balance cache | `leave_balance_id`, `tenant_id`, `employee_id`, `leave_type_id`, `balance_year`, opening/accrued/used/adjusted/carried-forward and `balance_days`, common columns |
| `lev_leave_ledger` | Append-only leave movement trail | `leave_ledger_id`, `tenant_id`, `employee_id`, `leave_type_id`, `balance_year`, `entry_type`, `amount_days`, `reference_type`, `reference_id`, `effective_date`, `notes`, `created_by`, `created_at`, `row_version`, `remarks` |
| `lev_leave_approvals` | Append-only approval/rejection/cancellation trail | `leave_approval_id`, `tenant_id`, `leave_request_id`, `action`, `acted_by`, `acted_at`, `created_by`, `created_at`, `row_version`, `remarks` |

All six tables use UUID primary keys in `polar_lev`. The four ordinary mutable
tables carry the mandatory common columns and their standard status/active/
deleted/row-version checks. `lev_leave_ledger` and `lev_leave_approvals`
intentionally omit update/delete/active columns because they are append-only,
matching `emp_employee_history` and `att_attendance_history`.

### Leave Constraints (V21-V23)

- **Types:** `status` is 0/1/2, `is_active` matches `status = 1` with a
  non-deleted row, soft-delete columns are set together, and
  `row_version >= 1`. A partial unique index on `(tenant_id, leave_type_code)
  WHERE is_deleted = FALSE` is the duplicate-code guard.
- **Policies:** entitlement is greater than 0 and at most 365 days;
  `accrual_frequency` is `NONE`, `MONTHLY`, `QUARTERLY`, or `YEARLY`;
  carry-forward requires a maximum and the maximum is non-negative; maximum
  consecutive days is positive when present; `effective_to >= effective_from`.
  A partial unique index with `NULLS NOT DISTINCT` on `(tenant_id,
  leave_type_id, applicable_work_location_id) WHERE is_deleted = FALSE AND
  is_active = TRUE` allows one active policy per type and location scope, with
  NULL representing the tenant-wide scope. The service also rejects overlapping
  effective ranges.
- **Requests:** `start_date <= end_date`; half-day rows must be single-day with
  either `MORNING` or `AFTERNOON`, and full-day rows must not set a side;
  `total_days > 0`; the trimmed reason is 5-2000 characters. `request_status` is
  `PENDING`, `APPROVED`, `REJECTED`, or `CANCELLED`. Approved and rejected rows
  require `reviewed_by` and `reviewed_at`; cancelled rows require
  `cancelled_at` and `cancelled_by`.
- **Request overlap:** the GiST exclusion constraint
  `ex_lev_leave_requests_no_overlap` prevents two `PENDING` or `APPROVED`
  requests for the same employee whose inclusive date ranges overlap. The
  service translates SQLState `23P01` (and unique violations) to `409
  LEAVE_REQUEST_OVERLAP`. The exclusion constraint is intentionally
  year-agnostic; the single-calendar-year rule is a service check (D-46),
  because a range that crosses 31 December / 1 January is rejected with `400
  LEAVE_CROSS_YEAR_NOT_ALLOWED` before any balance or attendance write.
- **Balances:** `balance_year` is 2000-2100, `used_days >= 0`, and
  `balance_days = opening_days + accrued_days + carried_forward_days +
  adjusted_days - used_days`. Negative remaining balances are permitted only
  when the applicable policy allows them; the service enforces that rule and the
  database does not force `balance_days >= 0`. A unique key on `(tenant_id,
  employee_id, leave_type_id, balance_year)` allows one balance per
  employee/type/year.
- **Ledger:** `entry_type` is `OPENING`, `ACCRUAL`, `DEDUCTION`, `REFUND`,
  `ADJUSTMENT`, `CARRY_FORWARD_IN`, `CARRY_FORWARD_OUT`, or `EXPIRY`;
  `amount_days <> 0`; `reference_type` is `LEAVE_REQUEST`, `MANUAL`, or
  `SYSTEM`, and the reference type/id pair is both set or both null;
  `balance_year` is 2000-2100. A partial unique index on `(tenant_id,
  reference_id, entry_type) WHERE reference_type = 'LEAVE_REQUEST' AND
  entry_type = 'DEDUCTION' prevents a duplicate ledger deduction for one
  request.
- **Approvals:** `action` is `APPROVED`, `REJECTED`, or `CANCELLED`;
  `row_version >= 1`; `acted_by` references a tenant user.
- **Composite tenant foreign keys:**
  - `lev_leave_types (tenant_id)` and every leave table reference
    `polar_tenant.tenant_tenants (tenant_id)`;
  - `lev_leave_policies (tenant_id, leave_type_id)` and all request/balance/
    ledger type references point at `lev_leave_types (tenant_id,
    leave_type_id)`;
  - `lev_leave_policies (tenant_id, applicable_work_location_id)` ->
    `polar_org.org_work_locations (tenant_id, work_location_id)`;
  - request/balance/ledger `(tenant_id, employee_id)` ->
    `polar_emp.emp_employees (tenant_id, employee_id)`;
  - request `reviewed_by`/`cancelled_by` and approval `acted_by` ->
    `polar_tenant.tenant_users (tenant_id, tenant_user_id)`;
  - `lev_leave_approvals (tenant_id, leave_request_id)` ->
    `lev_leave_requests (tenant_id, leave_request_id)`.

### Leave Indexes (V21-V22)

- `uq_lev_leave_types_tenant_code` - partial `(tenant_id, leave_type_code)
  WHERE is_deleted = FALSE`.
- `ix_lev_leave_types_tenant_active` - `(tenant_id, is_active, is_deleted)`.
- `uq_lev_leave_policies_tenant_type_location_active` - partial unique with
  `NULLS NOT DISTINCT` for the active policy scope.
- `ix_lev_leave_policies_tenant_type` - `(tenant_id, leave_type_id, is_active,
  is_deleted)`.
- `ix_lev_leave_policies_tenant_location` - partial `(tenant_id,
  applicable_work_location_id, effective_from DESC)`.
- `ix_lev_leave_requests_tenant_employee_start` - `(tenant_id, employee_id,
  start_date DESC)`.
- `ix_lev_leave_requests_tenant_status_applied` - `(tenant_id, request_status,
  applied_at DESC)`.
- `ix_lev_leave_balances_tenant_employee_year` - `(tenant_id, employee_id,
  balance_year)`.
- `ix_lev_leave_balances_tenant_type_year` - `(tenant_id, leave_type_id,
  balance_year)`.
- `ix_lev_leave_ledger_tenant_employee_type_year_date` - `(tenant_id,
  employee_id, leave_type_id, balance_year, effective_date DESC)`.
- `ix_lev_leave_ledger_tenant_reference` - `(tenant_id, reference_type,
  reference_id)`.
- `uq_lev_leave_ledger_request_deduction` - partial duplicate-deduction guard.
- `ix_lev_leave_approvals_tenant_request_acted` - `(tenant_id,
  leave_request_id, acted_at DESC)`.

### Append-Only Leave Ledger and Approvals (D-42)

`lev_leave_ledger` and `lev_leave_approvals` follow the Phase 4.5/6 append-only
pattern. The `BEFORE UPDATE OR DELETE` triggers
`trg_lev_leave_ledger_append_only` and `trg_lev_leave_approvals_append_only`
raise unconditionally, so rows cannot be rewritten even by the table owner. The
repositories expose insert/read only. The balance row is a cache of the ledger:
`balance_days` is recomputed from the ledger sum after every opening,
adjustment, or deduction, and the `ck_lev_leave_balances_balance` check enforces
the same formula in the database.

### Attendance History Extension (V23)

V17 restricted `att_attendance_history.change_type` to five values. V23 replaces
that check with the original five plus `LEAVE_APPROVED` and `LEAVE_CANCELLED`.
`LEAVE_APPROVED` is written by leave approval for each converted or created
`ON_LEAVE` row. `LEAVE_CANCELLED` is reserved for the deferred HR revoke flow
and is not written by Phase 7 endpoints.

### RLS Classification (Phase 7)

All six leave tables use `ENABLE` + `FORCE ROW LEVEL SECURITY` with the standard
policy and `WITH CHECK`:

```sql
tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid
```

The runtime role stays `NOBYPASSRLS`, and composite tenant foreign keys prevent
cross-tenant references even when DML grants are present.

### Runtime Grants (V23)

`polar_runtime` receives `USAGE` on `polar_lev`, `SELECT`, `INSERT`, `UPDATE`,
`DELETE` on all tables in the schema, `USAGE` on sequences, `EXECUTE` on both
append-only trigger functions, and matching default privileges for future tables
and sequences. The grants do not weaken RLS.

### Phase 7 Permission Seeds (V23)

| Permission ID | Code | Assigned to |
|---------------|------|-------------|
| `...258` | `LEAVE_TYPE_READ` | `TENANT_ADMIN`, `HR_ADMIN`, `MANAGER`, `EMPLOYEE` |
| `...259` | `LEAVE_TYPE_WRITE` | `TENANT_ADMIN`, `HR_ADMIN` |
| `...260` | `LEAVE_POLICY_READ` | `TENANT_ADMIN`, `HR_ADMIN`, `MANAGER`, `EMPLOYEE` |
| `...261` | `LEAVE_POLICY_WRITE` | `TENANT_ADMIN`, `HR_ADMIN` |
| `...262` | `LEAVE_REQUEST_SELF_CREATE` | `TENANT_ADMIN`, `HR_ADMIN`, `MANAGER`, `EMPLOYEE` |
| `...263` | `LEAVE_REQUEST_SELF_READ` | `TENANT_ADMIN`, `HR_ADMIN`, `MANAGER`, `EMPLOYEE` |
| `...264` | `LEAVE_REQUEST_READ` | `TENANT_ADMIN`, `HR_ADMIN` |
| `...265` | `LEAVE_REQUEST_READ_TEAM` | `TENANT_ADMIN`, `HR_ADMIN`, `MANAGER` |
| `...266` | `LEAVE_BALANCE_SELF_READ` | `TENANT_ADMIN`, `HR_ADMIN`, `MANAGER`, `EMPLOYEE` |
| `...267` | `LEAVE_BALANCE_READ` | `TENANT_ADMIN`, `HR_ADMIN` |
| `...268` | `LEAVE_BALANCE_READ_TEAM` | `TENANT_ADMIN`, `HR_ADMIN`, `MANAGER` |
| `...269` | `LEAVE_BALANCE_ADJUST` | `TENANT_ADMIN`, `HR_ADMIN` |
| `...270` | `LEAVE_BALANCE_INITIALIZE` | `TENANT_ADMIN`, `HR_ADMIN` |
| `...211` | `LEAVE_REQUEST_APPROVE` | Reused from the Phase 2 catalog; `TENANT_ADMIN`, `HR_ADMIN`, `MANAGER` |
| V83 | `LEAVE_REQUEST_OVERRIDE` | Explicit stage-override permission; `TENANT_ADMIN`, `HR_ADMIN` |

`TENANT_ADMIN` and `HR_ADMIN` receive all 14 codes above, `MANAGER` receives 8
(type read, policy read, self create/read, team request read, approve, self
balance read, team balance read), and `EMPLOYEE` receives 5 (type read, policy
read, self create/read, self balance read). `PLATFORM_ADMIN` receives none
because it has no tenant context. The legacy `LEAVE_POLICY_MANAGE`,
`LEAVE_REQUEST_APPLY`, and `OWN_LEAVE_BALANCE_VIEW` codes remain untouched and
unused. No sample leave types, policies, requests, or balances are seeded.

### Leave Design Rules (D-39 to D-47)

- **D-39:** leave days exclude holidays and non-working days resolved from the
  holiday contract, the active shift assignment, and policy weekly offs.
- **D-40:** one approval stage with an assigned manager or tenant-wide HR
  fallback; self-approval is disabled by default and multi-stage approval is
  deferred.
- **D-41:** approval deducts the ledger, updates the balance cache, writes
  `ON_LEAVE` attendance and `LEAVE_APPROVED` history, and appends the approval
  row atomically; locked periods reject the whole approval.
- **D-42:** the yearly balance row is a cache of the append-only ledger, and a
  partial unique index prevents a second deduction for the same request.
- **D-43:** the attendance module owns the holiday calendar; leave consumes it
  only through `HolidayProvider`.
- **D-44:** accrual, carry-forward, expiry, encashment, and loss-of-pay
  execution are out of scope; initialization writes an opening entitlement only.
- **D-45:** cancellation is an employee-owned `PENDING`-only withdrawal; approved
  cancellation is deferred because it would require a refund and attendance
  reversal.
- **D-46:** leave requests are single-calendar-year. A range crossing 31
  December / 1 January is rejected with `400 LEAVE_CROSS_YEAR_NOT_ALLOWED`
  because balances are keyed per (employee, type, year) and Phase 7 does not
  split one request across two balance rows.
- **D-47:** `requires_manager_approval` and `requires_hr_final_approval` are
  decoration-only in Phase 7; the single approval stage of D-40 is always
  enforced, and the flags are reserved for deferred multi-stage approval.

### Dashboard Design Rules (D-48 to D-53)

Phase 8 adds **no migration, table, column, index, constraint, trigger, or RLS
policy**. The dashboards are read-only aggregate queries over the Phase 4-7
tables:

- Employee totals group `emp_employees` by employment status, excluding
  soft-deleted rows; the tenant boundary comes from the existing forced RLS and
  the transaction-local `app.tenant_id`.
- Attendance-today and monthly counts group `att_records`. Every dashboard
  reports the same split: `present` includes `PRESENT` and `WORK_FROM_HOME`,
  `WORK_FROM_HOME` is also exposed as its own subset, and `HALF_DAY` is its own
  `halfDays` count rather than being folded into `present`.
- Leave counts and the team calendar read `lev_leave_requests`; pending
  regularization counts read `att_regularization_requests`.
- The manager reporting chain is one recursive CTE over
  `emp_employees.reporting_manager_id` with a depth cap of 50. There is no
  per-employee query loop.
- Recent activity reads the dedicated `polar_audit.audit_events` log newest
  first, capped at 20 (D-50, delivered in Phase 9). The Phase 8 history union
  is no longer used.
- The platform dashboard reads only `tenant_tenants` counts and recent rows; it
  never queries tenant business tables (D-52). The `inactiveTenants` count uses
  the same grouped `status` read as the active/suspended counts and reuses the
  existing `tenant_tenants` status path; no new index is added.

Because no schema object changed, V1-V23 remain unchanged and
`polar_runtime` stays `NOBYPASSRLS`. If a dashboard query is later measured
slow at scale, a Phase 9 V24+ migration can add a covering index or a
materialized view; Phase 8 deliberately ships neither.

## Phase 9: Audit, Provisioning, and Scheduled Jobs

Phase 9 adds three migrations. V1-V23 remain unchanged, PostgreSQL stays at 17,
Flyway remains the only migration mechanism, and `polar_runtime` remains
`NOBYPASSRLS`. Every new tenant-owned table uses `ENABLE` + `FORCE` RLS,
tenant-leading indexes, and composite tenant foreign keys where a parent row
exists.

### V24 - `polar_audit.audit_events`

`audit_events` is the dedicated append-only audit log. It uses the reduced
common-column set (`created_by`, `created_at`, `row_version`, `remarks`) and
deliberately has no `updated_*`, `deleted_*`, or `is_active` columns.

| Column | Type | Notes |
|--------|------|-------|
| `audit_id` | UUID PK | `gen_random_uuid()` |
| `tenant_id` | UUID, nullable | `NULL` only for platform events; FK to `tenant_tenants` |
| `actor_user_id` | UUID, nullable | Tenant user or platform user; `NULL` for system actors |
| `actor_type` | VARCHAR(20) | `USER`, `SYSTEM`, `PLATFORM_ADMIN` |
| `action` | VARCHAR(80) | Explicit CHECK catalogue of Phase 9 actions |
| `entity_type` | VARCHAR(60), nullable | For example `EMPLOYEE`, `LEAVE_REQUEST`, `JOB_RUN` |
| `entity_id` | UUID, nullable | Target row |
| `request_id` | VARCHAR(100), nullable | Correlation id from the request/filter |
| `ip_address` | VARCHAR(45), nullable | IPv4/IPv6 text |
| `user_agent` | VARCHAR(500), nullable | Truncated client user agent |
| `safe_metadata` | JSONB, nullable | Sanitised snapshot; no PII or secrets |
| `occurred_at` | TIMESTAMPTZ | Business event time |

Constraints: `pk_audit_events`, `ck_audit_events_actor_type`,
`ck_audit_events_action`, `ck_audit_events_row_version`, and
`fk_audit_events_tenant`. The action CHECK keeps every wired action string in
one reviewable catalogue; adding an action requires a migration.

`trg_audit_events_append_only` calls
`polar_audit.fn_audit_events_append_only()` and rejects `UPDATE` for every role,
including the owner. `DELETE` is rejected too unless the transaction-local
`app.audit_purge` flag is `on` (V30); only `AuditRetentionJob` sets it, and
PostgreSQL clears it at commit. Writes happen in the business transaction, so a
failed business write also discards its audit row.

Indexes:

- `ix_audit_events_tenant_occurred (tenant_id, occurred_at DESC)`
- `ix_audit_events_tenant_action_occurred (tenant_id, action, occurred_at DESC)`
- `ix_audit_events_tenant_entity (tenant_id, entity_type, entity_id)`
- `ix_audit_events_platform_occurred (occurred_at DESC) WHERE tenant_id IS NULL`

RLS has two policies. Tenant rows require `app.tenant_id` to match. Platform
rows (`tenant_id IS NULL`) require the transaction-local
`app.is_platform_admin = 'true'` flag introduced by V27; without it a tenant
session sees zero platform rows even in a raw `SELECT`. The application also
enforces the audience split: the tenant endpoint filters the tenant and
requires `AUDIT_LOG_READ`; the platform endpoint requires `PLATFORM_ADMIN`,
filters `tenant_id IS NULL`, and reads through
`PlatformAdminTransactionCallback` so the flag is set for the transaction.
Tenant reads run inside `TenantAwareTransactionCallback`, because the reading
connection needs the transaction-local tenant setting for forced RLS.

Runtime grants are `SELECT, INSERT, DELETE` on the table plus execute on the
trigger function (V30 adds `DELETE` for the retention job). There is no
`UPDATE` grant, and the trigger — not the privilege — is what blocks an
unflagged delete.

### V25 - Employee account link

`polar_emp.emp_employees` gains `tenant_user_id UUID` and
`fk_emp_employees_tenant_user (tenant_id, tenant_user_id)` referencing
`polar_tenant.tenant_users (tenant_id, tenant_user_id)`.

`uq_emp_employees_tenant_user` is a partial unique index on
`(tenant_id, tenant_user_id)` where `tenant_user_id IS NOT NULL AND
is_deleted = FALSE`, so one tenant user backs at most one active employee.
`ix_emp_employees_tenant_user` is the tenant-leading lookup index. Existing
rows keep `tenant_user_id = NULL` and continue to resolve self-service
identity by `official_email` until HR provisions an account.

V25 seeds `EMPLOYEE_PROVISION_USER` (TENANT_ADMIN, HR_ADMIN) and
`EMPLOYEE_SELF_PROFILE_WRITE` (EMPLOYEE). `EMPLOYEE_READ_SELF` remains the
Phase 4 self-read permission; no duplicate code is created.

### V26 - Scheduled jobs and policy columns

`polar_sys.sys_job_runs` records one row per tenant per job execution.

| Column | Type | Notes |
|--------|------|-------|
| `job_run_id` | UUID PK | |
| `tenant_id` | UUID, nullable | FK to `tenant_tenants`; both Phase 9 jobs are tenant jobs |
| `job_name` | VARCHAR(80) | CHECK `AUTO_ABSENT_MARKER`, `LEAVE_ACCRUAL`, `AUDIT_RETENTION`, `LEAVE_CARRY_FORWARD`, `OVERTIME_CALCULATION`, `MISSING_PUNCH_DETECTION` (V30, extended by V67) |
| `started_at` / `finished_at` | TIMESTAMPTZ | `finished_at` is null only while RUNNING |
| `status` | VARCHAR(20) | `RUNNING`, `COMPLETED`, `FAILED`, `SKIPPED` |
| `processed_count` | INT | CHECK `>= 0` |
| `error_message` | TEXT | Bounded by the entity before write |
| `created_by`, `created_at`, `row_version`, `remarks` | | Reduced common set |

`trg_sys_job_runs_transition_only` permits exactly one transition out of
`RUNNING` to `COMPLETED`, `FAILED`, or `SKIPPED`; it rejects `DELETE`, any
second transition, and changes to identity columns. The runner inserts the
`RUNNING` row in its own committed tenant transaction, then executes the work
in a second tenant transaction so a failure can still be recorded as `FAILED`.

Indexes: `ix_sys_job_runs_tenant_started (tenant_id, started_at DESC)` and
`ix_sys_job_runs_job_started (job_name, started_at DESC)`. RLS mirrors the
audit split: tenant rows require `app.tenant_id`; platform rows
(`tenant_id IS NULL`) are visible without one. Runtime grants are `SELECT,
INSERT, UPDATE` because the row transitions once, plus execute on the trigger.

`polar_att.att_policies` gains `auto_absent_window_hours INT NOT NULL DEFAULT
48` with `ck_att_policies_auto_absent_window` (1-168). `polar_lev.lev_leave_policies`
gains `last_accrual_run_at TIMESTAMPTZ`, the idempotency marker used by the
monthly/quarterly/yearly accrual job. V26 seeds `SCHEDULER_JOB_RUN`
(TENANT_ADMIN, HR_ADMIN); V98 adds `AUDIT_RETENTION_RUN` (TENANT_ADMIN only)
for the destructive manual audit-retention trigger (GAP-M10-08).

### V27 - Platform audit RLS hardening

### V99 - MFA credentials and recovery codes (GAP-M1-01)

`polar_auth.auth_mfa_credentials` stores one active TOTP credential per owner
(`owner_type` `TENANT_USER` or `PLATFORM_USER`, `owner_id`), with the secret
encrypted as text, `confirmed_at`, and `last_used_step` for replay prevention.
`polar_auth.auth_mfa_recovery_codes` stores SHA-256 hashes with `used_at`.
Both tables enable and force RLS: tenant rows require `app.tenant_id`; platform
rows (`tenant_id IS NULL`) require the transaction-local
`app.is_platform_admin = 'true'` flag (V27 pattern). V99 also seeds
`MFA_MANAGE` for `TENANT_ADMIN` and `HR_ADMIN`, and appends
`AUTH_MFA_ENROLLED`, `AUTH_MFA_VERIFIED`, `AUTH_MFA_DISABLED` and
`AUTH_MFA_RESET` to the audit action whitelist.

V24's platform policy made `tenant_id IS NULL` rows visible to any session;
PostgreSQL ORs permissive policies, so a tenant session could read platform
events at the database layer even though the tenant endpoint filtered them out.
V27 drops and recreates `audit_events_platform_policy` with an additional
`current_setting('app.is_platform_admin', true) = 'true'` condition in both
`USING` and `WITH CHECK`. The flag is set transaction-locally only by
`PlatformAdminTransactionCallback` in the platform audit read and platform
event write paths. It is cleared at transaction end and can never leak through
a pooled connection. The tenant policy is unchanged.

### V30 - Audit retention and job registration

V30 (Phase 10-G) makes a bounded, auditable retention path possible without
weakening append-only for request traffic:

- `ck_audit_events_action` gains `AUDIT_RETENTION_PURGE`.
- `trg_audit_events_append_only` returns `OLD` for `DELETE` only while
  `current_setting('app.audit_purge', true) = 'on'`; all other deletes and every
  update still raise `restrict_violation`.
- `polar_runtime` gains `DELETE` on `polar_audit.audit_events`; the trigger
  remains the enforcement point.
- `ck_sys_job_runs_job_name` gains `AUDIT_RETENTION`, so the job is registered
  like every other runnable job.

`AuditRetentionJob` sets the flag with `set_config(..., true)` inside the
runner's tenant transaction, deletes expired rows in 5,000-row batches, and
writes the `AUDIT_RETENTION_PURGE` event in the same transaction. The existing
`ix_audit_events_tenant_occurred` index serves the `tenant_id` + `occurred_at`
range, so no new index is needed. Platform events are not deleted by this job.

### V29 - Leave-type start index (Phase 10-F)

`V29__add_leave_type_start_index_to_leave_requests.sql` adds the additive index
`ix_lev_leave_requests_tenant_type_start` on
`polar_lev.lev_leave_requests (tenant_id, leave_type_id, start_date DESC)`.
It serves the HR leave-list filter by leave type within a date range; on a
seeded 200,000-row scratch database it reduced buffers from 3,183 to 296 and
execution time from 2.73 ms to 0.62 ms (`Bitmap Index Scan`). The migration uses
a plain `CREATE INDEX` because Flyway runs in a transaction; `OPERATIONS.md`
documents the `CREATE INDEX CONCURRENTLY` escalation for a large production
table. No column, constraint or data changed.

### Backup and restore

`database/backup.sh` writes a compressed custom-format `pg_dump` and verifies
that it can be listed; `database/restore.sh` restores into a fresh database and
runs a smoke query. `DatabaseRecoveryIT` proves the procedure by dumping a
running PostgreSQL 17 Testcontainer, restoring into a second container, and
comparing row counts. Retention, encryption, and off-host storage are
operator-managed and are documented in OPERATIONS.md.

### Dashboard read rule update

The Phase 8 admin dashboard recent-activity union is gone. `recentActivity`
now reads `polar_audit.audit_events` newest first, capped at 20, with the
tenant filter explicit in the query in addition to RLS. Actor display names
are batch-loaded once. No legacy history table is queried for the feed.
## Phase 11: Global Foundation (Delivered)

Phase 11 adds platform-owned reference data to `polar_sys`, tenant-owned
subscription state to `polar_tenant`, and a default currency inherited by the
organization profile.

### Global master table inventory (V31–V39)

| Migration | Table | Key columns |
|-----------|-------|-------------|
| V31 | `polar_sys.sys_countries` | `iso_code CHAR(2)` unique, `iso3_code`, `name`, `is_default` (at most one) |
| V31 | `polar_sys.sys_states` | `country_id` FK, unique `(country_id, code)`, `state_type` |
| V31 | `polar_sys.sys_cities` | `state_id` FK, unique `(state_id, lower(name))`, optional `pin_code` |
| V32 | `polar_sys.sys_currencies` | `iso_code CHAR(3)` unique, `decimal_digits`, `is_default` |
| V32 | `polar_sys.sys_languages` | `iso_code` unique, `native_name`, `is_default` |
| V32 | `polar_sys.sys_timezones` | `zone_name` unique, `utc_offset`, `dst_flag`, `is_default` |
| V32 | `polar_sys.sys_date_formats` | `code` unique, `pattern`, `example`, `is_default` |
| V32 | `polar_sys.sys_number_formats` | `number_format_id` (`IN`/`US`/`EU`), separators, `is_default` |
| V33 | `polar_sys.sys_code_sets` | `code` unique (`GENDER`, `ATTENDANCE_STATUS`, …) |
| V33 | `polar_sys.sys_codes` | `code_set_id` FK, unique `(code_set_id, code)`, `parent_code_id` for nesting |
| V34 | `polar_sys.sys_employment_types` | `code` unique, `name`, `sort_order` |
| V34 | `polar_sys.sys_genders` | `code` unique |
| V34 | `polar_sys.sys_marital_statuses` | `code` unique |
| V35 | `polar_sys.sys_leave_categories` | `code` unique, `is_paid`, `is_statutory` |
| V35 | `polar_sys.sys_punch_types` | `code` unique (`SELF_MOBILE`, `SELF_WEB`, `KIOSK`, …) |
| V35 | `polar_sys.sys_attendance_statuses` | `code` unique, `counts_as_present` |
| V36 | `polar_sys.sys_features` | `feature_code` unique, `default_limit`, `is_metered` |
| V36 | `polar_sys.sys_subscription_plans` | `code` unique, prices in `currency_code`, `trial_days` |
| V36 | `polar_sys.sys_plan_features` | PK `(plan_id, feature_id)`, `limit_value` NULL = unlimited |
| V38 | `polar_sys.sys_notification_templates` | unique `(template_code, channel, locale)` |
| V38 | `polar_sys.sys_notification_channels` | unique `channel`, provider config JSONB, credential env-var name |
| V39 | `polar_sys.sys_workflow_templates` | unique `(template_code, version)`, `entity_type` |
| V39 | `polar_sys.sys_workflow_steps` | `template_id` FK, unique `(template_id, step_order)`, `approver_type` |

Every global master carries the standard audit columns (`status`, `is_active`,
`is_deleted`, `created_by/at`, `updated_by/at`, `deleted_by/at`, `row_version`,
`remarks`) but **no `tenant_id`**. All tables in this section are
**PLATFORM-owned and have no RLS**, by design: tenants read the same rows through
the read-only endpoints and can never write them (`PLATFORM_ADMIN` only).

### Tenant-owned subscription tables (V37)

| Table | Columns |
|-------|---------|
| `polar_tenant.tenant_subscriptions` | `subscription_id` PK, `tenant_id` FK → `tenant_tenants`, `plan_id` FK → `sys_subscription_plans`, `subscription_status` (`TRIAL`/`ACTIVE`/`PAST_DUE`/`CANCELLED`), `current_period_start/end`, `trial_ends_at`, `payment_ref`, `cancelled_at` + common columns |
| `polar_tenant.tenant_feature_usage` | `usage_id` PK, `tenant_id` FK, `feature_code`, `current_value`, `limit_value`, `period_start/end` + common columns |

Constraints:

- `uq_tenant_subscriptions_live` (partial unique on `tenant_id`) allows at most
  one `TRIAL`/`ACTIVE`/`PAST_DUE` subscription per tenant. History rows with
  other statuses remain.
- `uq_tenant_feature_usage_period` is unique on
  `(tenant_id, feature_code, period_start)`.
- `ck_tenant_subscriptions_lifecycle`, `ck_tenant_feature_usage_values` and the
  period checks keep status, counters and date ranges valid.
- `subscription_status` is the business lifecycle; the common `status` column
  remains the active/inactive flag required by the platform conventions.

**RLS classification (Phase 11):**

> Added in the re-enhancement pass: V40.1 appends SELECT-only policies
> (`tenant_subscriptions_platform_read`, `tenant_feature_usage_platform_read`)
> that admit rows when `current_setting('app.is_platform_admin', true) = 'true'`.
> `PlatformAdminTransactionCallback` sets that flag transaction-locally, so the
> platform billing summary is one cross-tenant read instead of one tenant
> transaction per tenant. Permissive policies are OR-ed, so the tenant policy
> below still governs every tenant request.

| Table | RLS | Policy |
|-------|-----|--------|
| `tenant_subscriptions` | ENABLED + FORCED | `tenant_id = current_setting('app.tenant_id')` |
| `tenant_feature_usage` | ENABLED + FORCED | `tenant_id = current_setting('app.tenant_id')` |
| every `polar_sys` Phase 11 table | none | platform-owned reference data |

The tenant tables force RLS. V40.1 (Phase 11 re-enhancement) adds SELECT-only
platform-read policies on `tenant_subscriptions` and `tenant_feature_usage`,
keyed on the transaction-local `app.is_platform_admin = 'true'` flag set by
`PlatformAdminTransactionCallback`. The platform billing summary therefore runs
one cross-tenant SELECT; tenant traffic is unaffected because its existing
`app.tenant_id` policy is OR-ed with the new policy. Tenant subscription
assignment still runs inside the tenant transaction. (This corrects the earlier
statement that billing iterated tenants; the code and `API_DESIGN.md` follow
V40.1.)

### V40.1 - Platform-admin subscription read (Phase 11 re-enhancement)

`V40.1__platform_admin_subscription_read.sql` adds two additive, SELECT-only
policies:

* `tenant_subscriptions_platform_read` on `polar_tenant.tenant_subscriptions`;
* `tenant_feature_usage_platform_read` on `polar_tenant.tenant_feature_usage`.

Both `USING (current_setting('app.is_platform_admin', true) = 'true')`. The flag
is set only inside `PlatformAdminTransactionCallback` and is transaction-local.
`GET /api/v1/platform/dashboard/billing` aggregates every tenant's subscription
in one query through this path.

### V40 - Tenant onboarding defaults

V40 adds no tables. It:

1. Seeds `sys_app_settings`: `org.default.country`, `org.default.timezone`,
   `org.default.date_format`, `org.default.currency`, `org.default.week_start`,
   `org.default.financial_year_start_month`,
   `org.default.default_working_days`, `subscription.default_plan_code` and
   `subscription.trial_days`.
2. Adds `org_organization_profiles.currency CHAR(3) NOT NULL DEFAULT 'INR'`
   with `ck_org_organization_profiles_currency` and backfills it from
   `org.default.currency`.
3. Backfills a `TRIAL` subscription on the `FREE` plan, plus one
   `tenant_feature_usage` row per plan feature for the current month, for every
   existing tenant without a live subscription. The backfill switches
   `app.tenant_id` per tenant because the tables force RLS, and every insert is
   idempotent.
4. Re-applies the platform defaults to organization profiles that still carry
   only the legacy hardcoded values (`IN`, `Asia/Kolkata`); tenant-customised
   values are never overwritten.

Application-side, `TenantService.registerTenant` now reads the defaults through
`PlatformDefaultsService` and calls `TenantSubscriptionService.provisionTrial`
inside the same provisioning transaction, so a new tenant can never exist
without a subscription.

### Seeded data (Phase 11)

- 249 ISO 3166-1 countries (India is the platform default).
- 36 Indian states and union territories.
- 67 Indian cities with representative PIN codes.
- 10 currencies (INR default), 10 languages, 12 timezones, 4 date formats,
  3 number formats.
- Code sets and codes: `GENDER`, `ATTENDANCE_STATUS`, `LEAVE_REQUEST_STATUS`,
  `EMPLOYMENT_STATUS`, `MARITAL_STATUS`.
- Employment types, genders, marital statuses, 10 leave categories, 6 punch
  types, 8 attendance statuses.
- 4 subscription plans (FREE, STARTER, PROFESSIONAL, ENTERPRISE) and 5 features
  with their per-plan limits, including unlimited (`NULL`) enterprise limits.
- 5 notification templates, 4 notification channels, 3 workflow templates with
  their steps.

### Runtime grants

No new GRANT statements are required: V6 already grants
`SELECT, INSERT, UPDATE, DELETE` on all current and future tables in
`polar_sys` and `polar_tenant` to `polar_runtime` through `ALTER DEFAULT
PRIVILEGES`. RLS, not privileges, keeps tenant rows isolated.

## Phase 12: Org Depth and Core HR (Delivered)

Phase 12 adds seven `polar_org` tables, six `polar_emp` tables, one encrypted key
table and one materialized view. Every tenant table has `ENABLE ROW LEVEL SECURITY`
and `FORCE ROW LEVEL SECURITY`, the `tenant_isolation_*` policy with
`current_setting('app.tenant_id')::uuid`, and the standard `status`/`is_deleted`
pair.

### V41–V42 - Organization depth

| Table | Key columns | Constraints |
| --- | --- | --- |
| `polar_org.org_divisions` | `division_id`, `division_code`, `head_employee_id` | Unique active code per tenant; head FK is tenant-scoped |
| `polar_org.org_teams` | `team_id`, `team_code`, `parent_team_id`, `division_id`, `department_id`, `lead_employee_id` | No self-parent; parent/division/department must be same tenant |
| `polar_org.org_team_members` | `team_member_id`, `team_id`, `employee_id`, `role`, `effective_from/to` | `role IN ('LEAD','MEMBER')`; one active membership per employee/team |
| `polar_org.org_job_grades` | `job_grade_id`, `grade_code`, `level`, salary band | `level` 1–20; band min ≤ max |
| `polar_org.org_cost_centers` | `cost_center_id`, `cost_center_code`, `parent_cost_center_id`, `manager_employee_id` | Parent cycle prevented in the service |
| `polar_org.org_positions` | `position_id`, `position_code`, `job_grade_id`, `department_id`, `status`, `incumbent_employee_id` | `status IN ('OPEN','FILLED','ON_HOLD')`; `FILLED` ⇔ incumbent not null; unique incumbent per tenant |

`positions` keeps a `VARCHAR` status rather than the shared `SMALLINT` because its
lifecycle (open/filled/on hold) is domain state, not activation state. Activation
still uses `is_active`/`is_deleted`.

### V43–V48 - Employee 360°

| Table | Key columns | Constraints |
| --- | --- | --- |
| `polar_emp.emp_employee_education` | `education_id`, `degree`, `institution`, `highest` | Partial unique index: one `highest = TRUE` per employee |
| `polar_emp.emp_employee_family` | `family_member_id`, `relation`, `nominee`, `dependent`, `nomination_details` | `nomination_details` must be a JSON object; shares are validated by the service |
| `polar_emp.emp_employee_bank_accounts` | `bank_account_id`, `account_number_encrypted` (BYTEA), `ifsc`, `primary` | Partial unique index: one primary account per employee |
| `polar_emp.emp_employee_statutory_ids` | `statutory_id_id`, `id_type`, `id_value_encrypted` (BYTEA), `masked_value` | One active row per employee/type; masked value is not sensitive |
| `polar_emp.emp_employee_lifecycle_events` | `lifecycle_event_id`, `event_type`, `effective_date`, `old_values`, `new_values` | Append-only trigger; unique employee/type/date |
| `polar_emp.emp_exit_process` | `exit_process_id`, dates, `clearance_status` | One open process per employee |
| `polar_emp.emp_exit_clearance_items` | `clearance_item_id`, `category`, `status` | `status IN ('PENDING','CLEARED','WAIVED')`; cleared rows must carry actor/time |

`emp_employee_lifecycle_events` uses `fn_employee_lifecycle_events_append_only()`
to reject `UPDATE` and `DELETE`, mirroring the audit and leave-ledger pattern.

### V45–V46 - Envelope encryption

`polar_emp.emp_tenant_data_keys` stores one wrapped data-encryption key (DEK) per
tenant:

* `wrapped_key` is the tenant DEK encrypted with the application master key.
* The master key comes from `app.encryption.master-key` (`APP_ENCRYPTION_MASTER_KEY`).
  Startup fails when it is blank or not a 32-byte base64 value.
* Ciphertext payload layout: `[1-byte version = 1][12-byte IV][ciphertext + 16-byte tag]`.
* AAD is `tenantId|employeeId|fieldName`, so a ciphertext cannot be moved between
  employees or fields.
* The table is tenant-scoped and RLS-protected like every other `polar_emp` table.
* Rotation: inserting a new DEK row and re-encrypting on write is supported; the
  service always reads the newest active key and falls back only for old payloads.

### V49–V54 - Probation, chart, extensions

* `polar_org.org_employment_types` gains `probation_period_months`,
  `confirmation_review_before_days` and `auto_confirm_enabled`, used by the
  probation review endpoint and the Phase 13 confirmation scheduler.
* `polar_org.org_org_chart_mv` is a materialized view of active employees plus
  `level` and `child_count`. PostgreSQL does not apply RLS to materialized views,
  so every query filters `WHERE tenant_id = ?` explicitly.
* `polar_org.refresh_org_chart()` is `SECURITY DEFINER` and refreshes the view in
  the caller's transaction. `EmployeeService` calls it after employee create,
  update, status change and delete.
* `polar_emp.emp_employees` gains `cost_center_id` and `job_grade_id`, each with a
  composite tenant FK.
* `emp_employee_family.nomination_details` is JSONB with a per-scheme percentage
  check.
* `polar_sys.sys_document_categories` seeds the document taxonomy used by the
  employee document tab.

### V55 - Backfill

The backfill is idempotent:

* Non-empty `emp_employees.qualification` strings become
  `emp_employee_education` rows (`degree = qualification`, `highest = TRUE`), only
  when the employee has no education rows yet.
* Every non-deleted designation without a position creates an `OPEN`
  `org_positions` row using the designation code as the position code.
* Explicitly graded positions copy their `job_grade_id` back to the matching
  designation, never inventing a grade.

### V55.1 - Audit actions

`ck_audit_events_action` is extended with the Phase 12 actions. The
append-only trigger and retention purge behaviour are unchanged.

| Group | Actions |
| --- | --- |
| Organization depth | `ORG_DIVISION_CREATED/UPDATED/DELETED`, `ORG_TEAM_CREATED/UPDATED/DELETED`, `ORG_TEAM_MEMBER_ADDED`, `ORG_TEAM_MEMBER_REMOVED`, `ORG_JOB_GRADE_CREATED/UPDATED/DELETED`, `ORG_COST_CENTER_CREATED/UPDATED/DELETED`, `ORG_POSITION_CREATED/UPDATED/FILLED/VACATED/DELETED` |
| Employee 360° | `EMPLOYEE_EDUCATION_CREATED/UPDATED/DELETED`, `EMPLOYEE_FAMILY_CREATED/UPDATED/DELETED`, `EMPLOYEE_LIFECYCLE_EVENT_RECORDED`, `EMPLOYEE_PROBATION_REVIEWED` |
| Bank accounts | `BANK_ACCOUNT_CREATED`, `BANK_ACCOUNT_UPDATED`, `BANK_ACCOUNT_VERIFIED`, `BANK_ACCOUNT_DELETED`, `BANK_ACCOUNT_VIEWED` |
| Statutory IDs | `STATUTORY_ID_CREATED`, `STATUTORY_ID_UPDATED`, `STATUTORY_ID_VERIFIED`, `STATUTORY_ID_DELETED`, `STATUTORY_ID_VIEWED` |
| Exit process | `EMPLOYEE_EXIT_INITIATED`, `EMPLOYEE_EXIT_CLEARANCE_UPDATED` |

`BANK_ACCOUNT_VIEWED` and `STATUTORY_ID_VIEWED` are written when a caller with
`EMPLOYEE_BANK_READ` / `EMPLOYEE_STATUTORY_READ` lists the records. Their
`safe_metadata` contains only `employeeId` and the masked value (statutory rows
also record `idType`); plaintext is never written to the audit log.

### Phase 12 permission grants (V41)

`EMPLOYEE_BANK_READ` (`…312`) and `EMPLOYEE_STATUTORY_READ` (`…313`) are inserted
for every tenant (`tenant_id IS NULL`) and granted only to the `TENANT_ADMIN` and
`HR_ADMIN` roles. `MANAGER` receives `ORG_DIVISION_READ`, `ORG_TEAM_READ`,
`ORG_JOB_GRADE_READ`, `ORG_COST_CENTER_READ`, `ORG_POSITION_READ` and
`ORG_CHART_READ`; `EMPLOYEE` receives none of the Phase 12 set. Bank and
statutory read/write endpoints therefore remain unavailable to managers and
employees.

### Runtime grants

`polar_app` receives `SELECT, INSERT, UPDATE` on the new tenant tables and
`SELECT` on `org_org_chart_mv`; `EXECUTE` is granted on
`refresh_org_chart()`. `DELETE` is not granted on the business tables: the API soft-deletes. The
encryption key table grants `SELECT, INSERT, UPDATE, DELETE` to the runtime role
so keys can be rotated, and remains RLS-protected.

## Phase 13: Advanced Time & Leave (Delivered)

Migrations `V56`–`V70` add the following tenant-owned tables. Every table has
`ENABLE` and `FORCE ROW LEVEL SECURITY` with the standard
`tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid` policy,
and the runtime role receives no `DELETE` grant.

| Table | Key columns |
| --- | --- |
| `polar_att.att_overtime_policies` | `eligibility_employment_type_ids`, daily/weekly/monthly caps, minimum minutes, weekday/weekend/holiday multipliers, `approval_required`, effective dates |
| `polar_att.att_overtime_entries` | employee, attendance date, attendance id, policy id, `ot_minutes`, `ot_type`, multiplier, `approval_status`, approver, rejection reason |
| `polar_att.att_missing_punches` | employee, attendance date, expected/actual check-in and check-out, gap minutes, `punch_status`, `regularization_request_id`, resolver |
| `polar_lev.lev_leave_encashment_policies` | leave type, max percent, eligibility months, rate (`BASIC`/`GROSS`/`CUSTOM`), custom amount, financial-year applicability |
| `polar_lev.lev_leave_encashment_requests` | employee, leave type, balance year, days, value, status, reviewer |
| `polar_lev.lev_leave_approval_workflows` | policy, `sys_workflow_templates` id, version |
| `polar_lev.lev_leave_approval_stages` | workflow, `stage_order`, stage name, approver type/config, mandatory flag, escalation hours, auto-approve |
| `polar_shift.shift_rotation_patterns` | code, name, `cycle_days`, `shift_sequence` JSON (`shiftId`, `daysCount`) |
| `polar_shift.shift_rotation_assignments` | employee, pattern, offset, effective from/to |
| `polar_shift.shift_swap_requests` | requester, target employee, both assignment ids, swap date, reason, status, reviewer |
| `polar_lev.lev_maternity_paternity_policies` | leave type, max weeks, eligibility months, salary percent, certificate flag, pre/post delivery weeks |

Schema extensions:

* `att_records.check_in_source` / `check_out_source` now accept `SELF_WEB`,
  `SELF_MOBILE`, `KIOSK`, `BIOMETRIC`, `API`, `HR_MANUAL`; existing `SELF` and
  `HR` rows are backfilled. Device/IP/geo columns are nullable.
* `att_policies` gains comp-off configuration (`comp_off_enabled`,
  `comp_off_expiry_days`, `comp_off_requires_approval`,
  `comp_off_min_worked_minutes`) and swap limits (`swap_max_per_month`,
  `swap_min_notice_hours`).
* `lev_leave_policies` gains `leave_category_id` linked to
  `sys_leave_categories`, with a category backfill in `V70`.
* `shift_shifts` gains `applicable_department_id`; assignment validates that the
  employee's department matches when set, in addition to work location.
* `lev_leave_requests` gains `workflow_id` and `current_stage_order`;
  `lev_leave_approvals` gains `stage_id` and `stage_order`.
* `lev_leave_policies.last_carry_forward_run_at` makes the yearly carry-forward
  job idempotent per policy.
* `lev_leave_ledger.entry_type` adds `CARRY_FORWARD_IN`, `CARRY_FORWARD_OUT`,
  `EXPIRY`, and `ENCASHMENT`.

Scheduler registrations: `LEAVE_CARRY_FORWARD` (1 January, default
`0 45 2 1 1 *`), `OVERTIME_CALCULATION` (daily `0 10 1 * * *`), and
`MISSING_PUNCH_DETECTION` (daily `0 5 1 * * *`). All are disabled by default via
`SCHEDULER_ENABLED=false` and can be triggered per tenant through
`POST /api/v1/scheduler/jobs/{jobName}/run`.

`V70` seeds the Indian leave-category defaults (including compensatory and
maternity), maps existing policies to categories, seeds the
`STANDARD_SINGLE_STAGE` and `MULTI_STAGE_MANAGER_HR` workflow templates, creates
a default workflow for existing policies, and adds the Phase 13 audit actions
and `SHIFT_SWAP_CREATE` / `SHIFT_SWAP_REVIEW` permissions. The script is
idempotent.

## Phase 14: Global Master Synchronization (Delivered)

Migrations `V72`–`V74` bridge the platform masters and tenant provisioning.

### V72 - Global master links

Pattern A (tenant copies keep provenance):

* `polar_org.org_employment_types.sys_employment_type_id` ->
  `polar_sys.sys_employment_types`, with a partial unique index on
  `(tenant_id, sys_employment_type_id)` for non-deleted rows.
* `polar_lev.lev_leave_types.sys_leave_category_id` ->
  `polar_sys.sys_leave_categories`, with the same partial unique rule.

Pattern B (live platform references):

* `polar_emp.emp_employees.gender_id` -> `sys_genders`; the legacy `gender`
  string is retained and derived from the master (`MALE`/`FEMALE`/`OTHER`).
  `marital_status_id` already existed from V52.
* `polar_att.att_records.check_in_punch_type_id` and
  `check_out_punch_type_id` -> `sys_punch_types`. The legacy source columns
  widen to `VARCHAR(40)`; the hardcoded value CHECKs become null-pair CHECKs so
  the FK is authoritative and a status/timestamp mismatch is still rejected.
* `polar_org.org_organization_profiles.country_id`, `state_id` and `city_id` ->
  `sys_countries`, `sys_states`, `sys_cities`. The text columns remain for
  reporting.
* `sys_genders` gains `OTHER` (sort order 45) so every legacy value has a row.
* `sys_leave_categories` gains `default_entitlement_days` and
  `seed_default_policy`; the CHECK allows a seeded policy only with a positive
  entitlement up to 365 days. Starter values: earned 18, sick 12, casual 12,
  maternity 182, paternity 15, bereavement 5, marriage 5, study 10. Compensatory
  and unpaid stay type-only.

### V73 - Backfill and existing-tenant seeding

Because tenant tables use `FORCE ROW LEVEL SECURITY`, the migration loops every
non-deleted tenant and sets `app.tenant_id` transaction-locally before each
backfill. All statements are idempotent.

* Employment-type and leave-type provenance is linked by matching code (leave
  types also match by name). Only the oldest unlinked duplicate is linked, and a
  row is never linked when another row already claims that platform id.
* `gender_id` is linked by exact legacy code; unknown values stay `NULL`.
* Punch-type ids are linked from the normalized source codes.
* Document categories normalize free text (`ID Proof`, `id-proof`, `ID_PROOF`)
  and leave unmatched rows `NULL` for review.
* Profile geography links only exact ISO/name matches inside the parent scope.
* A tenant master table is seeded only when it has zero rows including
  soft-deleted rows. Empty tenants receive the active employment types, leave
  types, and starter policies for categories with `seed_default_policy = TRUE`.

### V74 - Audit actions

`ck_audit_events_action` adds `TENANT_MASTERS_SEEDED`,
`PLATFORM_MASTER_BROADCAST`, `ORG_EMPLOYMENT_TYPES_IMPORTED` and
`LEAVE_TYPES_IMPORTED`.

## Phase 15: Global Foundation Finalization (Delivered)

Migrations `V75`–`V77` close the deferred notification, geography and auth-copy
gaps. Legacy `emp_employees.gender` and
`emp_employee_documents.document_type` columns remain for one more release.

### V75 - Tenant notification overrides

`polar_sys.tenant_notification_templates` is the copy-on-write table:

| Column group | Columns |
| --- | --- |
| Identity | `template_id` PK, `tenant_id` FK → `tenant_tenants`, `sys_template_id` FK → `sys_notification_templates` |
| Copy | `subject_template`, `body_template` (both nullable; null inherits the platform value) |
| Lifecycle | `status`, `is_active`, `is_deleted`, `deleted_by/at`, `row_version`, `remarks` |
| Audit | `created_by/at`, `updated_by/at` |

A partial unique index on `(tenant_id, sys_template_id)` keeps one live override
per platform row. Empty bodies are rejected by a CHECK. The table has both
`ENABLE ROW LEVEL SECURITY` and `FORCE ROW LEVEL SECURITY`; the
`tenant_notification_templates_tenant_policy` uses the standard
`current_setting('app.tenant_id', true)` expression. The runtime role receives
DML grants. `TENANT_NOTIFICATION_READ` and `TENANT_NOTIFICATION_WRITE` are
granted to the platform `TENANT_ADMIN` role.

### V76 - Branch and work-location geography

* `org_branches` and `org_work_locations` gain nullable `country_id`, `state_id`,
  `city_id` FKs to `sys_countries`, `sys_states` and `sys_cities`.
* Each table gets supporting `(tenant_id, <fk>)` indexes.
* The backfill loops tenants with `app.tenant_id` set, matches country ISO codes
  and exact state/city names inside the parent scope, and copies a branch's
  country to its work locations. Unmatched text stays NULL rather than being
  guessed. All statements are idempotent.

### V77 - Auth notification template seeds

Seeds `EMAIL_VERIFICATION`, `PASSWORD_RESET` and `EMPLOYEE_ONBOARDING` into
`sys_notification_templates` so tenant overrides have a platform row to point
at. Existing platform rows are not overwritten.

### V78 - Tenant admin permission parity

Grants `TENANT_ADMIN` every active permission already held by `HR_ADMIN`.
The migration is additive and idempotent (`NOT EXISTS` guard); no grant is
removed. After it, `TENANT_ADMIN` is the highest-privilege tenant role.

Phase 16 does not change the employee schema. `date_of_birth` and
`contact_number` were already nullable (V10), so the auto-provisioned
administrator employee needs no placeholder values. `tenant_user_id` (V25) is
populated for the new administrator, and the partial unique index
`uq_emp_employees_tenant_user` keeps one live employee per tenant user.
`polar_iam.iam_roles`, `iam_permissions` and `iam_role_permissions` remain
global reference data without RLS; `iam_user_role_assignments` keeps
`ENABLE` + `FORCE ROW LEVEL SECURITY`, and the role member counts are also
filtered by `tenant_id` in the query.

### Statutory leave provisioning

No schema change was needed. `TenantMasterSeedService` already copies the
`sys_leave_categories` starter policies, including `MATERNITY` (182 days) and
`PATERNITY` (15 days), with `accrual_frequency = 'NONE'`. The Phase 15 check
confirms the existing path remains idempotent.

### V79–V83 - Stabilization

- **V79:** global unique index `uq_tenant_users_email_global_active` on
  `lower(email)` for active tenant users (`is_deleted = FALSE`). The
  `beforeMigrate.sql` callback checks for duplicate active emails first and
  raises an actionable error before V79 runs (PA-18).
- **V80:** widens `ck_lev_leave_approvals_action` to allow `OVERRIDE`.
- **V81:** extends `ck_audit_events_action` with the override audit action and
  the other actions already emitted by the code; no new table or RLS policy.
- **V82:** resets `sys_platform_users` row `...301` (committed by V71) to the
  non-credential placeholder; startup bootstrap supplies the real credential
  from the environment (PA-01).
- **V83:** adds `LEAVE_REQUEST_OVERRIDE` to `iam_permissions` and grants it to
  the global `TENANT_ADMIN` and `HR_ADMIN` roles; no new tenant table or RLS
  policy (PA-09).

### V100 - Privacy notices and consent records (GAP-M10-01)

`polar_priv.priv_privacy_notices` stores versioned notices with nullable
`tenant_id` (NULL = platform default) and unique version per scope. RLS allows
reading the platform default or own-tenant rows; tenant writes require
`app.tenant_id`, platform writes require the `app.is_platform_admin = 'true'`
flag. `polar_priv.priv_consent_records` stores tenant-scoped append-only consent
evidence (user, optional employee link, notice version, purpose, action, IP,
user agent); a trigger rejects UPDATE and DELETE and runtime has only SELECT and
INSERT grants. V100 seeds the `2026-01` placeholder notice and appends
`PRIVACY_NOTICE_ACCEPTED`, `PRIVACY_NOTICE_WITHDRAWN` and
`PRIVACY_NOTICE_PUBLISHED` to the audit action whitelist.

### V101 - Personal-data export artefacts (GAP-M10-02)

`polar_priv.priv_data_exports` stores generated export packages as JSON text
with `employee_id`, `requested_by`, `requested_for_self`, `format` (`JSON` or
`CSV`), `status`, `row_cap`, `expires_at`, `downloaded_at` and
`download_count`. Tenant-scoped RLS uses `app.tenant_id`; runtime has `SELECT`,
`INSERT` and `UPDATE` grants (download counters only). V101 appends
`PERSONAL_DATA_EXPORT_REQUESTED`, `PERSONAL_DATA_EXPORT_COMPLETED` and
`PERSONAL_DATA_EXPORT_DOWNLOADED` to the audit action whitelist.

### V102 - Privacy erasure requests and decisions (GAP-M10-03)

`polar_priv.priv_erasure_requests` stores tenant-scoped erasure requests
(employee, requester, self flag, reason, status `REQUESTED`/`APPROVED`/
`REJECTED`/`COMPLETED`, legal hold fields, reviewer, executor and completion
report) with a partial unique index preventing duplicate open requests per
employee. `polar_priv.priv_erasure_decisions` records every approve/reject
decision. Both tables enable and force tenant-scoped RLS; requests allow
`SELECT, INSERT, UPDATE` and decisions are append-only with `SELECT, INSERT`
grants. V102 seeds `PRIVACY_ERASURE_MANAGE` for `TENANT_ADMIN` and `HR_ADMIN`
and appends `ERASURE_REQUESTED`, `ERASURE_APPROVED`, `ERASURE_REJECTED` and
`ERASURE_COMPLETED` to the audit action whitelist.

### V103 - Retention policies per data category (GAP-M10-04)

`polar_priv.priv_retention_policies` stores platform rows (`tenant_id IS NULL`)
as defaults/floors and tenant override rows, one per category
(`EMPLOYEES`, `ATTENDANCE`, `LEAVE_REQUESTS`, `EMPLOYEE_DOCUMENTS`,
`NOTIFICATIONS`, `DATA_EXPORTS`). Columns: `category`, `retention_days`,
`action` (`DELETE`/`ANONYMIZE`), `legal_hold`, common lifecycle columns; a
partial unique index enforces one active row per scope/category. RLS allows
reading platform and own-tenant rows; tenant writes require `app.tenant_id`,
platform writes require `app.is_platform_admin = 'true'`. V103 seeds the
platform defaults (365 days for employees/attendance/leave/documents, 90 for
notifications, 30 for exports), grants runtime `DELETE` on
`polar_priv.priv_data_exports`, extends the `sys_job_runs` job-name constraint
with `DATA_RETENTION`, and appends `RETENTION_CONFIG_UPDATED` and
`RETENTION_PURGE_COMPLETED` to the audit action whitelist.

### V104 - Personal-data breach incidents (GAP-M10-05)

`polar_priv.priv_breach_incidents` stores tenant incidents (`tenant_id` set)
and platform incidents (`tenant_id` null). Columns cover reference number,
title, description, category (`CONFIDENTIALITY`/`INTEGRITY`/`AVAILABILITY`),
severity (`LOW`/`MEDIUM`/`HIGH`/`CRITICAL`), status
(`DETECTED`/`ASSESSED`/`CONTAINED`/`NOTIFIED`/`CLOSED`), detection and
notification timestamps, `board_notification_deadline`,
`detailed_report_deadline`, `last_reminder_sent_at`, root cause, remediation
and common lifecycle columns. A unique constraint covers `reference_number`.
RLS allows a tenant to read/write its own rows; the platform-admin setting
allows platform-scope rows and platform oversight reads. V104 seeds
`BREACH_REGISTER_MANAGE` for `TENANT_ADMIN` and `HR_ADMIN`, grants runtime
`SELECT/INSERT/UPDATE`, extends the `sys_job_runs` job-name constraint with
`BREACH_DEADLINE_REMINDER`, and appends `BREACH_INCIDENT_RECORDED`,
`BREACH_INCIDENT_UPDATED`, `BREACH_INCIDENT_NOTIFIED`,
`BREACH_INCIDENT_CLOSED` and `BREACH_DEADLINE_REMINDER_SENT` to the audit
action whitelist.

### V105 - Labour-code configuration and policy scope (GAP-M6-10, GAP-M6-01)

`polar_org.org_employee_categories` and
`polar_org.org_establishment_types` are tenant-owned masters with RLS,
unique active codes per tenant and common lifecycle columns. V105 seeds
`PERMANENT`/`PROBATION`/`CONTRACT` categories and
`FACTORY`/`SHOP`/`OFFICE` establishment types for existing tenants; new tenants
receive the same defaults from `TenantMasterSeedService`. `org_branches` adds
nullable `establishment_type_id` (composite FK), `working_conditions` and
`exemption_flags`; `emp_employees` adds nullable `employee_category_id`;
`lev_leave_policies` adds nullable `applicable_employee_category_id`,
`applicable_establishment_type_id` and `applicable_state`. The old unique
index on `(tenant_id, leave_type_id, applicable_work_location_id)` is replaced
by `uq_lev_leave_policies_scope_active` covering location, category,
establishment type, state and effective-from (NULLS NOT DISTINCT). V105
appends `EMPLOYEE_CATEGORY_CREATED/UPDATED` and
`ESTABLISHMENT_TYPE_CREATED/UPDATED` to the audit whitelist.


### V106 - Holiday calendar scope (GAP-M3-04)

`polar_att.att_holidays` adds nullable `applicable_branch_id` (composite FK
to `org_branches`), `applicable_state_id`, `applicable_state` and
`applicable_establishment_type_id` (composite FK to
`org_establishment_types`). The old unique index
`uq_att_holidays_tenant_date_location` is replaced by
`uq_att_holidays_tenant_date_scope` covering date and all four scope columns
plus work location with `NULLS NOT DISTINCT`, so exact-scope duplicates are
still rejected while distinct scopes may share a date. Branch/state date
indexes are added; existing rows remain tenant-wide because the new columns
are NULL.


### V107 - Restore MFA audit actions (GAP-M1-01 follow-up)

V105 rebuilt `ck_audit_events_action` from a pre-MFA list and omitted
`AUTH_MFA_ENROLLED`, `AUTH_MFA_VERIFIED`, `AUTH_MFA_DISABLED` and
`AUTH_MFA_RESET`. V107 rebuilds the constraint with every V105 action plus
those four MFA actions; no table data changes.

### V108 - Employee bulk import (GAP-M4-01)

`polar_emp.emp_import_jobs` stores each import run with file name, format
(`CSV`/`XLSX`), mode (`VALIDATE_ONLY`/`COMMIT`), job status
(`PENDING`/`RUNNING`/`COMPLETED`/`FAILED`), row counts (`total_rows`,
`valid_rows`, `invalid_rows`, `imported_rows`), start/completion timestamps and
common lifecycle columns. `polar_emp.emp_import_row_errors` stores one row per
validation or commit failure with `row_number`, optional `column_name` and
`message`; a composite foreign key links errors to the job within the same
tenant. Both tables enable and force tenant-scoped RLS using `app.tenant_id`;
runtime grants are `SELECT, INSERT, UPDATE` on jobs and `SELECT, INSERT` on
row errors. V108 seeds the `EMPLOYEE_IMPORT_COMPLETED` in-app and email
notification templates and adds `EMPLOYEE_IMPORT_STARTED`,
`EMPLOYEE_IMPORT_COMPLETED` and `EMPLOYEE_BULK_UPDATED` to the audit action
whitelist.

### V109 - Workflow notification coverage (GAP-M8-01)

No tables, columns or constraints change. V109 seeds platform notification
templates (`locale = 'en'`, `IN_APP` and `EMAIL`) for overtime
(`OVERTIME_APPROVAL_PENDING`, `OVERTIME_APPROVED`, `OVERTIME_REJECTED`),
missing punch (`MISSING_PUNCH_DETECTED`, `MISSING_PUNCH_RESOLVED`), shift
assignments (`SHIFT_ASSIGNED` EMAIL counterpart, `SHIFT_ASSIGNMENT_ENDED`),
shift rotations (`SHIFT_ROTATION_ASSIGNED`, `SHIFT_ROTATION_ENDED`) and leave
encashment (`LEAVE_ENCASHMENT_REQUESTED`, `LEAVE_ENCASHMENT_APPROVED`,
`LEAVE_ENCASHMENT_REJECTED`). Existing platform rows are preserved; tenants
override through `polar_sys.tenant_notification_templates`.

### V110 - Reports, muster roll and export audit actions (GAP-M5-02 / M9-02 / M9-01)

Adds `ix_att_records_tenant_employee_date` on
`polar_att.att_records (tenant_id, employee_id, attendance_date)` for report
reads. Extends the audit action allowlist with `ATTENDANCE_MUSTER_EXPORTED`,
`REPORT_VIEWED`, `REPORT_EXPORTED` and `AUDIT_EXPORTED`. No tables, columns or
RLS policies change.

### V111 - Employee document files and expiry alerts (GAP-M4-02)

Creates `polar_sys.sys_files` for tenant-scoped files (`owner_type`
`EMPLOYEE_DOCUMENT` or `TENANT_EXPORT`, original file name, content type,
size, SHA-256, generated storage key, lifecycle columns) with forced
`app.tenant_id` RLS and runtime grants. Adds an expiry index on
`emp_employee_documents (tenant_id, expiry_date)`, the
`DOCUMENT_EXPIRY_ALERTS` job name, `DOCUMENT_EXPIRING`/`DOCUMENT_EXPIRED`
IN_APP/EMAIL templates and the `EMPLOYEE_DOCUMENT_FILE_UPLOADED` and
`EMPLOYEE_DOCUMENT_FILE_DELETED` audit actions.

### V112 - Subscription plan change history (GAP-M2-02)

Creates `polar_tenant.tenant_subscription_history` with from/to plan and status,
change type, reason, effective date, changed-by and forced tenant RLS; adds the
`SUBSCRIPTION_PLAN_CHANGED` audit action.

### V113 - Retired plan features (GAP-M2-03)

Deactivates `API_ACCESS`, `API_CALLS_PER_MONTH` and `ADVANCED_REPORTS` in
`sys_features` and deletes their `sys_plan_features` mappings so plans and
subscription responses stop advertising them.

### V114 - Tenant offboarding (GAP-M2-04)

Creates `polar_tenant.tenant_offboarding_requests` (grace days, close date,
scheduled archive time, status `SCHEDULED`/`ARCHIVED`/`PURGED`, archive file
reference, audit columns) with forced tenant RLS and one open request per
tenant; adds `TENANT_OFFBOARD_SCHEDULED`, `TENANT_OFFBOARD_ARCHIVED`,
`TENANT_OFFBOARD_PURGED`, `TENANT_EXPORT_REQUESTED` and
`TENANT_EXPORT_COMPLETED` audit actions.

### V115 - Leave sandwich rule, delegation, approved cancellation and escalation (GAP-M6-02, M6-04, M6-05, M6-06)

Adds `sandwich_rule_enabled` to `polar_lev.lev_leave_policies`; creates
`polar_lev.lev_approval_delegations` with forced tenant RLS, no-self and
start<=end checks, and active-window indexes. Extends approval actions with
`ESCALATED`, job names with `LEAVE_ESCALATION_SCAN`, and the audit allowlist
with `LEAVE_APPROVED_CANCELLED`, `LEAVE_ESCALATED`, `DELEGATION_CREATED` and
`DELEGATION_REVOKED`; seeds IN_APP+EMAIL templates for those events. Drops the
approval/reviewed-by/changed-by tenant-user foreign keys so the zero system
actor can record scheduled escalation approvals and attendance history.

### V116 - Change password, custom fields, shift roster and approval inbox (GAP-M1-03, M3-03, M7-01, M8-02)

Extends the audit action allowlist with `AUTH_PASSWORD_CHANGED`,
`CUSTOM_FIELD_CREATED`, `CUSTOM_FIELD_UPDATED` and
`CUSTOM_FIELD_DEACTIVATED`. Creates `polar_org.org_custom_field_definitions`
(tenant-unique active key, type, required/active flags, select options, display
order) and `polar_emp.emp_employee_custom_values` (unique employee+definition,
text value, auditing columns), both with forced tenant RLS and runtime grants.
Adds global permission `SHIFT_ROSTER_TEAM_READ` and grants it to `MANAGER` for
reporting-chain and led-team roster reads; no scheduler job or template is
added.

### V117 - Employee onboarding checklist (GAP-M4-04)

Creates `polar_emp.emp_onboarding_template_items` (tenant-scoped ordered
template tasks with category, optional owner/default role, due-day offset and
active flag) and `polar_emp.emp_onboarding_tasks` (per-employee checklist tasks
with status `PENDING`/`COMPLETED`/`WAIVED`, due date, owner user/name,
completion actor/time and remarks), both with forced tenant RLS and runtime
grants. Extends the audit allowlist with `ONBOARDING_TEMPLATE_ITEM_CREATED`,
`ONBOARDING_TEMPLATE_ITEM_UPDATED`, `ONBOARDING_TEMPLATE_ITEM_DELETED`,
`ONBOARDING_TASK_CREATED`, `ONBOARDING_TASK_COMPLETED` and
`ONBOARDING_TASK_REOPENED`, and seeds IN_APP+EMAIL notification templates
`ONBOARDING_TASKS_ASSIGNED` and `ONBOARDING_TASK_COMPLETED`. No scheduler job is
added.

### V118 - Employee profile change requests (GAP-M4-05)

Creates `polar_emp.emp_employee_change_requests` with forced tenant RLS and
runtime grants: request id, employee, requester, whitelisted field name,
old/new values, reason, optional supporting document, request status
(`PENDING`/`APPROVED`/`REJECTED`/`CANCELLED`), reviewer, review time and
remarks, with an index on `(tenant_id, request_status, created_at DESC)`.
Adds the global permission `EMPLOYEE_CHANGE_REQUEST_REVIEW` and grants it to
`TENANT_ADMIN`, `HR_ADMIN` and `MANAGER`. Seeds notification templates
`EMPLOYEE_CHANGE_REQUEST_SUBMITTED`, `EMPLOYEE_CHANGE_REQUEST_APPROVED` and
`EMPLOYEE_CHANGE_REQUEST_REJECTED`, adds lifecycle event type `PERSONAL_DETAILS`
and extends the audit allowlist with `EMPLOYEE_CHANGE_REQUEST_CREATED`,
`EMPLOYEE_CHANGE_REQUEST_APPROVED`, `EMPLOYEE_CHANGE_REQUEST_REJECTED` and
`EMPLOYEE_CHANGE_REQUEST_CANCELLED`.

### V119 - Letter templates and acknowledgement (GAP-M4-06)

Creates `polar_emp.emp_letter_templates` (tenant-unique active name, letter
type, subject, body template, active flag) and `polar_emp.emp_employee_letters`
(employee, optional template, title, letter type, rendered body, status
`GENERATED`/`SENT`/`ACKNOWLEDGED`, generated/sent/acknowledged actors and
times, linked `employee_document_id` and `file_id`), both with forced tenant RLS
and runtime grants. Extends the audit allowlist with `LETTER_TEMPLATE_CREATED`,
`LETTER_TEMPLATE_UPDATED`, `LETTER_TEMPLATE_DELETED`, `LETTER_GENERATED`,
`LETTER_SENT` and `LETTER_ACKNOWLEDGED`, and seeds IN_APP+EMAIL notification
templates `LETTER_SENT` and `LETTER_ACKNOWLEDGED`. No scheduler job is added.

### V120 - Notification preferences and audit actions (GAP-M8-03)

Creates `polar_notif.notif_preferences` with forced tenant RLS and runtime
grants: tenant id, nullable user id (null = tenant default), category
(`LEAVE`, `OVERTIME`, `ATTENDANCE`, `SHIFT`, `EMPLOYEE`, `ONBOARDING`,
`WORKFLOW`), channel (`IN_APP`, `EMAIL`), enabled flag and audit columns, with a
unique key for tenant/user/category/channel. Extends the audit allowlist with
`NOTIFICATION_PREFERENCES_UPDATED` and future role/session/logo actions
(`AUTH_SESSION_REVOKED`, `ROLE_CREATED`, `ROLE_UPDATED`,
`ROLE_PERMISSIONS_UPDATED`, `USER_ROLE_CHANGED`, `ORG_PROFILE_LOGO_UPDATED`).

### V121 - Custom tenant role codes (GAP-M1-05)

Adds a unique index `uq_iam_roles_tenant_code` on `polar_iam.iam_roles`
(`tenant_id`, upper(`role_code`)) for active roles so custom roles are unique
within a tenant; built-in roles remain global/system-owned.

### V122 - Organization logo file owner type (GAP-M3-01)

Extends the `ck_sys_files_owner_type` check constraint on `polar_sys.sys_files`
to allow `ORG_LOGO` alongside `EMPLOYEE_DOCUMENT` and `TENANT_EXPORT`. No new
table or scheduler job is added.

### V123 - Employee photo file owner type (GAP-M4-03)

Extends `ck_sys_files_owner_type` on `polar_sys.sys_files` with
`EMPLOYEE_PHOTO` and adds `EMPLOYEE_PHOTO_UPDATED` to
`ck_audit_events_action`. No new table or scheduler job is added.

### V124 - Work-location IP allow-list (GAP-M5-01)

Adds nullable `polar_org.org_work_locations.ip_allowlist VARCHAR(1000)`.
NULL allows self check-in/out from any network; otherwise it stores comma-
separated IP addresses or CIDR ranges. No new table or scheduler job is added.

### V125 - Optional and restricted holidays (GAP-M6-03)

Adds `polar_att.att_holidays.holiday_type VARCHAR(20)` (default `PUBLIC`,
check `PUBLIC`/`OPTIONAL`/`RESTRICTED`) and creates forced-RLS
`polar_att.att_optional_holiday_selections` with tenant, employee and holiday
columns, a unique key on `(tenant_id, employee_id, holiday_id)`,
`row_version >= 1`, tenant and holiday foreign keys, runtime grants, and the
tenant policy. Extends `ck_audit_events_action` with
`OPTIONAL_HOLIDAY_SELECTED` and `OPTIONAL_HOLIDAY_DESELECTED`. No scheduler job
is added.

### V126 - Manual comp-off adjustment (GAP-M6-08)

Seeds IN_APP and EMAIL notification templates for `COMP_OFF_ADJUSTED` and
extends `ck_audit_events_action` with `COMP_OFF_ADJUSTED`. No new table or
scheduler job is added.

### V127 - Scheduled reports (GAP-M9-03)

Creates forced-RLS `polar_sys.sys_report_schedules` (schedule id, tenant id,
report code, format `CSV`/`XLSX`, frequency `DAILY`/`WEEKLY`/`MONTHLY`,
recipients, filters, next/last run times, last status, active flag, audit
columns and row version) with a due-schedule index, the tenant policy and
runtime grants. Extends `ck_sys_job_runs_job_name` with `REPORT_SCHEDULE_RUN`,
seeds the `REPORT_SCHEDULE_DELIVERED` email template, and extends
`ck_audit_events_action` with `REPORT_SCHEDULE_CREATED`,
`REPORT_SCHEDULE_UPDATED`, `REPORT_SCHEDULE_DELETED` and `REPORT_SCHEDULE_RUN`.


### V132 platform settings, support and compliance

- Seeds allow-listed platform settings in `polar_sys.sys_app_settings`
  (registration, branding/support, maintenance, compliance clock defaults).
- Adds `platform_announcements`, `platform_announcement_deliveries`,
  `platform_tenant_contact_log`, `platform_support_requests` and
  `platform_support_request_notes` under `polar_sys`, with runtime grants.
- Adds `polar_priv.priv_breach_incidents.affected_tenant_id`.
- Rebuilds `ck_audit_events_action` as a superset of V131, adding
  `PLATFORM_SETTINGS_UPDATED`, announcement/contact/support actions,
  `COMPLIANCE_CLOCK_UPDATED` and `PLATFORM_BREACH_CONFIG_UPDATED`.


### V133 breach regulatory clocks and evidence

- `polar_priv.priv_breach_incidents` adds independent clock columns:
  `cert_in_due_at` (detected + 6 h default), `cert_in_reported_at`,
  `dpdp_initial_notified_at`, `dpdp_detailed_due_at` (detected + 72 h
  default), `dpdp_detailed_reported_at` and `last_reminder_level`.
  Existing rows are backfilled from `detected_at` and `notified_board_at`.
- Audit check constraint is rebuilt as a superset of V132 and adds
  `BREACH_EVIDENCE_EXPORTED`. Migration is forward-only.


### V134 platform IP allowlist settings

Seeds `security.ip_allowlist_enabled` (`false`) and `security.ip_allowlist`
(`""`) in `polar_sys.sys_app_settings`. Both are allow-listed in the platform
settings API; the platform authorization filter enforces the optional list
with lockout protection.

### V135 platform support RLS

Enables and forces row-level security on `platform_announcement_deliveries`,
`platform_tenant_contact_log`, `platform_support_requests` and
`platform_support_request_notes`. Platform operators access rows through the
transaction-local `app.is_platform_admin` flag; tenants can read only their
own delivery, request and note rows and can insert their own request rows.
The migration is forward-only.

### V136 platform optional MFA audit action

Rebuilds `ck_audit_events_action` as a superset of V133 and adds
`PLATFORM_MFA_OPTIONAL`. The application writes this platform event at startup
when `APP_PLATFORM_MFA_REQUIRED=false`, alongside a startup warning. No table
or row data is changed; the migration is forward-only.

### V137 subscription trial enforcement

Adds `trial_reminder_stage` (`0`–`3`) and `trial_expiry_recorded` to
`polar_tenant.tenant_subscriptions`. Existing expired `TRIAL` subscriptions
are moved to a 14-day notice window from the migration date in
`Asia/Kolkata`; the `polar-demo` tenant becomes a permanent `ACTIVE` Free
tenant. Creates `polar_tenant.tenant_subscription_requests` for tenant plan
requests with platform and tenant RLS policies and runtime grants. Rebuilds
`ck_sys_job_runs_job_name` to add `SUBSCRIPTION_TRIAL_REMINDER` and rebuilds
`ck_audit_events_action` as a superset of V136 with
`SUBSCRIPTION_REQUESTED`, `SUBSCRIPTION_REQUEST_APPROVED`,
`SUBSCRIPTION_REQUEST_REJECTED`, `SUBSCRIPTION_REQUEST_CANCELLED`,
`SUBSCRIPTION_ACTIVATED`, `SUBSCRIPTION_TRIAL_EXPIRED` and
`SUBSCRIPTION_TRIAL_REMINDER_SENT`. The migration is forward-only.

### V138 multi-tenant breach links

Creates `polar_priv.priv_breach_incident_affected_tenants` (`incident_id`,
`tenant_id`, `created_by`, `created_at`; primary key on incident + tenant) and
backfills existing `affected_tenant_id` values before dropping that column from
`priv_breach_incidents`. Row-level security lets platform operators manage all
links and lets tenants read or write links for their own tenant; runtime grants
cover select, insert, update and delete. The migration is forward-only.

### V139 tenant billing

Creates schema `polar_billing` with RLS on `billing_profiles`, `billing_orders`,
`billing_payments`, `billing_invoices` and `billing_credit_notes`
(platform_admin OR tenant scope), and `polar_sys.billing_document_sequences` and
`polar_sys.billing_webhook_events`. `billing_invoices` is unique per order and
number, limited to 16-character serials, and protected by an immutability
trigger; `billing_credit_notes` is immutable and unique per number; captured
payments are unique per order and gateway payment id. `tenant_subscriptions`
gains `billing_cycle`, scheduled downgrade columns, `past_due_recorded` and
`period_reminder_stage`. Seeds billing settings (`billing.gst_rate_percent`,
`billing.sac_code`, `billing.supplier_legal_name/address/state/gstin`,
`billing.invoice_prefix`, `billing.settings_confirmed=false`) and extends the
audit action CHECK with billing actions. Money is integer paise everywhere.
Forward-only.

### V140 compliance review sign-off

Creates `polar_sys.compliance_review_signoffs` (reviewer name, organisation,
review date, version reviewed, wording hash, document metadata, `BYTEA` signed
document, created_by/at) with an append-only trigger blocking UPDATE/DELETE.
Corrects the breach clock settings after the official-source re-check:
`compliance.breach_board_notification_hours=0` (without delay),
`compliance.breach_detailed_report_days=3` (72 hours) and
`compliance.clock_source=OFFICIAL_SOURCES_VERIFIED_2026-12-28_PENDING_COUNSEL`.
Adds audit action `COMPLIANCE_REVIEW_SIGNED`. Forward-only.

### V141 billing test mode

Adds `test_mode BOOLEAN NOT NULL DEFAULT FALSE` to
`polar_billing.billing_orders`, `billing_invoices`, `billing_credit_notes` and
`polar_tenant.tenant_subscriptions`. Extends `ck_billing_document_sequences_type`
with `TEST_INVOICE` and `TEST_CREDIT_NOTE` (all existing values kept) and
`ck_billing_invoices_title` with `TEST Tax Invoice` and `TEST Invoice` (all
existing values kept). Test documents use separate TEST serial sequences and
are excluded from MRR and the GST register. Forward-only.

### V142 billing accounting foundation

Adds DEMO/LIVE book marking (`book_mode`) on billing orders, payments,
invoices and credit notes; `polar_gl` accounts and append-only double-entry
journals with lines; deferred revenue schedules; settlement imports and
write-offs; period close; `polar_sys.billing_events`, `billing_alerts` and
`sys_plan_price_versions`; extends billing CHECK constraints and the audit
action allowlist (strict superset of V140). Forward-only.

### V143 billing reconcile job name

Rebuilds `ck_sys_job_runs_job_name` as a strict superset of V137 and adds
`BILLING_RECONCILE` for the 15-minute order expiry, event retry and payment
reconciliation job. Forward-only.

### V144 billing audit actions and gateway refund key

Adds `BILLING_PRICE_CHANGE_NOTICE` and `COMPLIANCE_REVIEW_SIGNED` to
`ck_audit_events_action` as a strict superset of the earlier V142 allowlist, so
a database that already applied the earlier V142 upgrades without editing an
applied migration. Adds the partial unique index
`uq_billing_credit_notes_gateway_refund` on
`polar_billing.billing_credit_notes (tenant_id, gateway_refund_id)` where
`gateway_refund_id IS NOT NULL`, making dashboard refund sync idempotent under
concurrent webhook events. Re-asserts the V143 job allowlist unchanged.
Forward-only.


### V145 billing auto-pay

Adds G-11 auto-pay schema: `polar_billing.billing_mandates` (consent text,
consenting actor and time, gateway customer and token IDs only, `CARD` or
`UPI`, monthly frequency, max amount capped at Rs 15,000, mandate states
`PENDING`, `CONFIRMED`, `REJECTED`, `PAUSED`, `CANCELLED`, `EXPIRED`) and
`polar_billing.billing_autopay_debits` (one non-cancelled debit per tenant and
period, 24-hour notice invariant `charge_not_before >= notice_sent_at + 24
hours`, amount at most Rs 15,000). Adds `AUTOPAY` to
`ck_billing_orders_kind`, the default-off platform setting
`billing.autopay_enabled`, RLS policies for both new tables, a strict superset
of `ck_audit_events_action` with the `AUTOPAY_*` actions, and re-asserts the
V144 job allowlist unchanged. Forward-only.

### V146 polar employee code prefix default

Changes the default value of `polar_org.org_organization_profiles.employee_code_prefix`
from `VRE` to `POL`. Existing rows keep their configured prefix. Forward-only.
