# API Design

## Base URL

```text
http://localhost:18080
```

Business endpoints are versioned under `/api/v1`. Actuator and OpenAPI remain at
their standard root paths.

## List Sorting (FE-007)

Paginated list endpoints accept `sort` and `direction` (`asc` / `desc`, default
`asc`). The server resolves the requested field against a per-endpoint
allow-list (`AllowedSort`); an unknown field, unknown direction, or a direction
without `sort` returns `400 VALIDATION_ERROR`. No raw client string reaches the
query. Accepted fields:

| Endpoint group | Accepted `sort` values |
|---|---|
| Employees | `name`, `code`, `department`, `designation`, `status`, `joiningDate` |
| Attendance records | `date`, `status`, `checkIn`, `checkOut`, `employee` |
| Leave requests | `startDate`, `endDate`, `status`, `days`, `appliedAt` |
| Shifts | `name`, `code`, `start`, `end`, `break` |
| Organization masters | `name`, `code` (plus `city` for branches/work locations, `level` for job grades, `title` for positions) |

## Phase 1 Endpoints

### System Health

**GET** `/api/v1/health`

Returns the application health status.

Response `200 OK`:

```json
{
  "status": "UP",
  "service": "polar-hrms"
}
```

### Actuator Health

**GET** `/actuator/health`

Spring Boot Actuator health endpoint. Database health is included. This is the
only Actuator endpoint exposed in production.

Response `200 OK`:

```json
{
  "status": "UP"
}
```

### Actuator Info

**GET** `/actuator/info`

Exposed in the `dev` profile only. The `prod` profile exposes only
`/actuator/health`.

### OpenAPI

**GET** `/v3/api-docs`

Returns the OpenAPI JSON document in the `dev` profile.

**GET** `/swagger-ui/index.html`

Serves the Swagger UI in the `dev` profile.

#### Contract snapshot (API-005)

`docs/audit/openapi.json` is the committed contract baseline (OpenAPI 3.1;
93 paths, 121 schemas at Phase 10-F). It is generated from this endpoint by
`OpenApiContractIT`, which normalises object-key order so diffs depend only on
the contract:

```bash
cd backend
mvn -Dopenapi.snapshot.write=true -Dtest=OpenApiContractIT test
```

A normal `mvn test` fails when the generated document differs from the
committed baseline. `scripts/check-openapi-contract.sh` regenerates it in CI
and fails when it changed without a `docs/API_DESIGN.md` update in the same
change. Update this document and the snapshot in the same commit as any
endpoint, field, or error-code change.

Spring Boot 4.2.1 / springdoc 3.3 changed schema rendering only (no endpoint,
field, or error-code change): `LocalTime` properties are emitted as
`type: string` with `format: time-local` instead of a `$ref` to the shared
`LocalTime` schema, and string length constraints also emit `minLength`. The
snapshot was regenerated for these rendering differences in GAP-M12-01.

The `prod` profile disables springdoc and Swagger UI. Requests to these paths
return `401` or `404`, never `200`.

## Phase 2 Endpoints

### Tenant Registration

**POST** `/api/v1/auth/register`

Registers a new tenant and creates the initial tenant administrator. This was
the **only public non-actuator endpoint** in Phase 2. Phase 3 adds the
authentication endpoints documented above.

Request body:

```json
{
  "organizationName": "string (required, 1-200 chars)",
  "slug": "string (required, lowercase alphanumeric + hyphen, 3-50 chars, unique)",
  "businessEmail": "string (required, valid email format)",
  "contactPerson": "string (required, 1-100 chars)",
  "contactNumber": "string (required, valid phone format, e.g., +91 90000 00000)",
  "adminFullName": "string (required, 1-150 chars)",
  "adminEmail": "string (required, valid email format)",
  "adminPassword": "string (required, min 12 chars, must contain letter + number + symbol)"
}
```

Constraints:
- `slug`: lowercase alphanumeric and hyphen only, 3–50 characters, globally unique
- `adminPassword`: minimum 12 characters, at least one letter, one number, one symbol
- All email fields must be valid email format
- `contactNumber`: E.164-like format expected (e.g., `+91 90000 00000`)

Response `201 Created`:

```json
{
  "tenantId": "uuid",
  "slug": "string",
  "tenantAdminEmail": "string",
  "verificationEmailStatus": "SENT"
}
```

`verificationEmailStatus` is `SENT` when a verification email was sent,
`FAILED` when sending it failed (registration still succeeds; the user can
call `POST /api/v1/auth/resend-verification`), or `NOT_REQUIRED` when the
environment does not require email verification.

Error responses:

| Code | HTTP Status | Error Code | Message |
|------|-------------|------------|---------|
| 400 | Bad Request | `VALIDATION_ERROR` | Field-level validation message (e.g., "adminPassword: Password must contain at least one letter, one number, and one symbol") |
| 409 | Conflict | `TENANT_SLUG_TAKEN` | "Tenant slug is already taken" |
| 409 | Conflict | `CONSTRAINT_VIOLATION` | Database constraint violation (e.g., duplicate email) |

Email verification behavior is controlled by `app.email.verification-required`
(`EMAIL_VERIFICATION_REQUIRED`). It defaults to `true` and is always forced
`true` in the `prod` profile (startup rejects `false`). In non-prod profiles it
defaults to `false` in `dev`: registration marks the tenant administrator
`emailVerified=true` and skips token generation and the verification email, so
the administrator can log in immediately. When `true`, registration creates an
unverified administrator, issues a 24-hour single-use token, and sends the
verification link (captured in dev by `GET /api/v1/auth/dev/email-links`).

In Phase 2, all other `/api/v1/**` endpoints returned `401 Unauthorized`.
Phase 3 adds login, JWT access/refresh tokens, email verification, password
reset, and platform tenant administration.

## Phase 3 Endpoints

Phase 3 delivers authentication, authorization, and platform tenant
administration. Access tokens are bearer JWTs. Refresh tokens are opaque
random values sent only in an httpOnly cookie and are never returned in a JSON
body.

Tenant access tokens carry a `session_epoch` claim from
`polar_tenant.tenant_tenants.session_epoch`. `JwtAuthenticationFilter` rejects
a tenant token with `401 TOKEN_REVOKED` when the tenant is not active or the
claim no longer matches the current epoch (GAP-M2-01). Suspending or
reactivating a tenant bumps the epoch, so tokens issued before the change fail
on their next request. Platform administrator tokens have no `tenant_id` claim
and are not epoch-checked.

### Authentication Endpoints

| Method | Path | Authentication | Success |
|--------|------|----------------|---------|
| POST | `/api/v1/auth/login` | Public | `200 OK` |
| POST | `/api/v1/auth/mfa/challenge` | Public (challenge token + code) | `200 OK` |
| POST | `/api/v1/auth/mfa/enroll` | Bearer token (`MFA_MANAGE`) or `PLATFORM_ADMIN` | `200 OK` |
| POST | `/api/v1/auth/mfa/verify` | Bearer token (`MFA_MANAGE`) or `PLATFORM_ADMIN` | `200 OK` |
| GET | `/api/v1/auth/mfa/status` | Bearer token (`MFA_MANAGE`) or `PLATFORM_ADMIN` | `200 OK` |
| POST | `/api/v1/auth/mfa/disable` | Bearer token (`MFA_MANAGE`) or `PLATFORM_ADMIN` | `204 No Content` |
| POST | `/api/v1/auth/mfa/admin-reset` | Bearer token (`TENANT_USER_MANAGE`) | `204 No Content` |
| POST | `/api/v1/auth/refresh` | Refresh cookie | `200 OK` |
| POST | `/api/v1/auth/logout` | Refresh cookie (optional) | `204 No Content` |
| GET | `/api/v1/auth/me` | Bearer token | `200 OK` |
| POST | `/api/v1/auth/verify-email` | Public (token in body) | `204 No Content` |
| POST | `/api/v1/auth/resend-verification` | Public | `202 Accepted` |
| POST | `/api/v1/auth/unlock` | Bearer token (`EMPLOYEE_PROVISION_USER`) | `204 No Content` |
| POST | `/api/v1/auth/forgot-password` | Public | `202 Accepted` |
| POST | `/api/v1/auth/reset-password` | Public (token in body) | `204 No Content` |

Authentication rate limits (GAP-M1-06) apply per client IP to every auth POST
path. A blocked request returns `429` with the `RATE_LIMITED` error envelope and
a `Retry-After` header in seconds: login 10/60 s, forgot-password 5/300 s,
register 3/3600 s, reset-password 5/900 s, verify-email 10/60 s,
resend-verification 2/300 s, unlock 10/60 s, refresh 60/60 s, onboarding
10/60 s, logout 30/60 s, MFA challenge 10/60 s. The existing per-address resend
cooldown still runs in `AuthService`. Clients show the retry hint from
`Retry-After`.

Public paths are limited to registration, login, refresh, MFA challenge,
forgot-password, reset-password, verify-email, resend-verification, `/api/v1/health`,
`/actuator/health`, and (dev
only) Actuator info, OpenAPI, Swagger UI, and the email-capture endpoint. All
other `/api/v1/**` paths require a valid access token.

#### Login

**POST** `/api/v1/auth/login`

```json
{
  "email": "admin@acme.example",
  "password": "StrongPass#2026"
}
```

Response `200 OK`:

```json
{
  "accessToken": "eyJhbGciOiJIUzI1NiJ9...",
  "tokenType": "Bearer",
  "expiresInSeconds": 900,
  "email": "admin@acme.example",
  "emailVerified": false,
  "tenantId": "uuid",
  "roles": ["TENANT_ADMIN"],
  "mfaRequired": false,
  "mfaChallengeToken": null
}
```

When the account has a confirmed second factor, login returns `200 OK` with
`mfaRequired: true`, `accessToken: null`, empty `roles`, no `Set-Cookie` header,
and a short-lived `mfaChallengeToken` (5 minutes). Complete sign-in with
`POST /api/v1/auth/mfa/challenge` (see Multi-factor authentication below).

The response also sets the refresh cookie:

```text
Set-Cookie: polar_refresh_token=<opaque>; HttpOnly; SameSite=Strict; Path=/api/v1/auth; Max-Age=604800
```

`Secure` is added in the `prod` profile. The access token is valid for 15
minutes. Refresh tokens are valid for 7 days and are rotated on every refresh.

Platform administrators use the same endpoint. Their login is checked against
`sys_platform_users` first, the response has `tenantId: null` and platform role
claims. Operators without confirmed MFA get a pending token and no refresh
cookie until enrollment; after completed MFA login the same rotating
`polar_refresh_token` HttpOnly SameSite=Strict cookie is issued and stored in
`polar_sys.sys_platform_refresh_tokens`. Access tokens stay short-lived
(15 minutes).

Login is locked after **5 failed attempts in 15 minutes**. The lock lasts 30
minutes and is keyed by normalized email; IP addresses are recorded for audit
only. A successful login resets the failure window.

Auth events are written to the audit log (V90): `AUTH_LOGIN_SUCCESS`,
`AUTH_LOGIN_FAILED`, `AUTH_LOCKED`, `AUTH_LOGOUT`, `AUTH_PASSWORD_RESET_REQUESTED`,
`AUTH_PASSWORD_RESET`, `AUTH_EMAIL_VERIFIED`,
`AUTH_EMAIL_VERIFICATION_RESENT`, and the MFA events `AUTH_MFA_ENROLLED`,
`AUTH_MFA_VERIFIED`, `AUTH_MFA_DISABLED`, `AUTH_MFA_RESET` (V99). Tenant-user events are tenant-scoped and
appear in `GET /audit/events`; events for unknown accounts and platform admins
are platform-scoped and appear in `GET /platform/audit/events`. Metadata holds
the reason and a keyed identifier hash, never the readable email address.

| Status | Error Code | Meaning |
|--------|------------|---------|
| 400 | `VALIDATION_ERROR` | Missing or malformed email/password |
| 401 | `INVALID_CREDENTIALS` | Unknown account, bad password, inactive user, or suspended tenant |
| 423 | `ACCOUNT_LOCKED` | Too many failed attempts; retry after the lock expires |

#### Multi-factor authentication (GAP-M1-01)

Optional TOTP (RFC 6238, SHA-1, 6 digits, 30-second period, ±1 step window)
for tenant administrators, HR administrators (`MFA_MANAGE`, V99) and platform
administrators (`PLATFORM_ADMIN` role). Secrets are stored encrypted (tenant
DEK for tenant users, master key for platform users) and recovery codes are
stored as SHA-256 hashes only. A TOTP time step cannot be replayed.

| Method | Path | Permission | Result |
|--------|------|------------|--------|
| POST | `/api/v1/auth/mfa/enroll` | `MFA_MANAGE` or `PLATFORM_ADMIN` | `200` `{secret, otpauthUri, issuer, account}`; `409 MFA_ALREADY_ENABLED` when already confirmed |
| POST | `/api/v1/auth/mfa/verify` | `MFA_MANAGE` or `PLATFORM_ADMIN` | `200` `{enabled: true, recoveryCodes: [8 single-use codes]}`; confirms enrolment and audits `AUTH_MFA_VERIFIED` |
| GET | `/api/v1/auth/mfa/status` | `MFA_MANAGE` or `PLATFORM_ADMIN` | `200` `{enabled, pendingEnrollment}` for the caller only |
| POST | `/api/v1/auth/mfa/disable` | `MFA_MANAGE` or `PLATFORM_ADMIN` | `204`; body `{code}` (TOTP or recovery code) proves possession; revokes credential and recovery codes |
| POST | `/api/v1/auth/mfa/challenge` | Public | Body `{challengeToken, code}`; returns the normal login response with tokens and sets the refresh cookie; wrong codes return `401 MFA_INVALID_CODE` and count toward lockout |
| POST | `/api/v1/auth/mfa/admin-reset` | `TENANT_USER_MANAGE` | `204`; body `{email}`; clears the target user's MFA inside the caller's tenant; unknown or cross-tenant users return `404 USER_NOT_FOUND` |

All credentials are scoped to the caller (`userId` from the token); there is no
target-user parameter on enrol/verify/disable/status. Enrol, verification,
disable and admin reset audit `AUTH_MFA_ENROLLED`, `AUTH_MFA_VERIFIED`,
`AUTH_MFA_DISABLED` and `AUTH_MFA_RESET`; a best-effort security email notice
is sent after enable, disable and reset. Admin reset is also covered by the
`TENANT_USER_MANAGE` permission and never crosses tenants.

| Status | Error Code | Meaning |
|--------|------------|---------|
| 400 | `INVALID_MFA_CODE` | Wrong TOTP or recovery code (enrolment/disable) |
| 400 | `MFA_ENROLLMENT_NOT_STARTED` | Verify called without a pending enrolment |
| 400 | `MFA_NOT_ENABLED` | Disable called when MFA is not enabled |
| 401 | `MFA_INVALID_CODE` | Wrong code on login challenge; counts toward lockout |
| 401 | `INVALID_MFA_CHALLENGE` | Challenge token invalid, tampered, or expired |
| 401 | `MFA_NOT_ENROLLED` | Challenge refers to an account whose MFA was disabled |
| 404 | `USER_NOT_FOUND` / `MFA_NOT_ENROLLED` | Admin reset target missing, other tenant, or no credential |
| 409 | `MFA_ALREADY_ENABLED` | Enrol / verify called when MFA is already confirmed |
| 423 | `ACCOUNT_LOCKED` | Five wrong second-factor codes trigger the shared login lockout |

#### Refresh

**POST** `/api/v1/auth/refresh`

No request body. The browser sends the `polar_refresh_token` cookie automatically.
Response `200 OK`:

```json
{
  "accessToken": "eyJhbGciOiJIUzI1NiJ9...",
  "expiresInSeconds": 900
}
```

The old refresh token is revoked and replaced by a new cookie on every
successful refresh. Reusing a rotated or revoked token is treated as theft:
**all** refresh tokens for that user are revoked and the request returns `401
INVALID_REFRESH_TOKEN`. A missing, expired, or malformed token returns the same
`401` response.

#### Logout

**POST** `/api/v1/auth/logout`

Revokes the presented refresh token when it exists and always returns `204 No
Content` with a cleared `polar_refresh_token` cookie (`Max-Age=0`). The endpoint is
idempotent and does not require an access token.

#### Current User

**GET** `/api/v1/auth/me`

Requires `Authorization: Bearer <accessToken>`. Response `200 OK`:

```json
{
  "userId": "uuid",
  "tenantId": "uuid",
  "tenantSlug": "acme",
  "tenantDisplayName": "Acme Pvt Ltd",
  "email": "admin@acme.example",
  "fullName": "Asha Rao",
  "roles": ["TENANT_ADMIN"],
  "permissions": ["AUTH_LOGIN", "..."],
  "emailVerified": true
}
```

For platform administrators, `tenantId`, `tenantSlug` and `tenantDisplayName` are `null`.

`tenantDisplayName` is `tenant_tenants.display_name`; the UI renders it as the
organisation context (the slug remains available for support and links).

#### Verify Email

**POST** `/api/v1/auth/verify-email`

```json
{
  "token": "opaque-token-from-email"
}
```

Returns `204 No Content` on success. Tokens are single-use and expire after 24
hours. Invalid, expired, or already-used tokens return `400 INVALID_TOKEN`.
When `app.email.verification-required=false` in dev, registration creates the
administrator already verified and no verification token is issued, so this
endpoint is not needed for the initial login.

#### Resend Verification

**POST** `/api/v1/auth/resend-verification`

```json
{
  "email": "admin@acme.example"
}
```

Always returns `202 Accepted`, whether or not the account exists or is already
verified, to prevent account enumeration. For an active, unverified tenant
user, a new single-use verification token is created (24-hour expiry) and a
fresh verification email is sent through the existing email abstraction. A
second request for the same address inside a 60-second cooldown is silently
ignored (still `202`). Email delivery failures do not change the response;
the tenant user can request again after the cooldown.

#### Unlock Account

**POST** `/api/v1/auth/unlock`

Requires a tenant bearer token with `EMPLOYEE_PROVISION_USER` (HR Admin or
Tenant Admin). Body:

```json
{
  "email": "admin@acme.example"
}
```

Always returns `204 No Content`. For a login in the caller's tenant, the stored
login attempts for that address are removed, which ends the 30-minute lockout
immediately, and the action is audited as `AUTH_UNLOCKED`. Unknown addresses
and addresses in other tenants are a silent no-op (no enumeration, no
cross-tenant effect).

#### Forgot Password

**POST** `/api/v1/auth/forgot-password`

```json
{
  "email": "admin@acme.example"
}
```

Always returns `202 Accepted`, whether or not the account exists, to prevent
account enumeration. If an active tenant user exists, a single-use reset link
is emailed and expires after 60 minutes.

#### Reset Password

**POST** `/api/v1/auth/reset-password`

```json
{
  "token": "opaque-token-from-email",
  "newPassword": "NewStrongPass#2027"
}
```

Returns `204 No Content` on success. The token is single-use, all refresh
tokens for the user are revoked, and the new password must be 12–72 characters
with at least one letter, one number, and one symbol. Invalid, expired, or
used tokens return `400 INVALID_TOKEN`; a weak password returns `400
WEAK_PASSWORD`.

#### Development Email Capture

**GET** `/api/v1/auth/dev/email-links?email=admin@acme.example`

Available only in non-`prod` profiles when `app.email.capture-enabled=true`
and only to loopback callers. Returns the captured verification/reset links for
local automated tests:

```json
[
  {
    "type": "EMAIL_VERIFICATION",
    "token": "opaque-token",
    "link": "http://localhost:15173/verify-email?token=opaque-token",
    "capturedAt": "2026-12-04T00:00:00Z"
  }
]
```

Returns `404` in every other environment.

### Platform Tenant Administration

Both endpoints require a valid `PLATFORM_ADMIN` access token
(`@PreAuthorize("hasRole('PLATFORM_ADMIN')")`). Tenant administrators receive
`403 FORBIDDEN`.

**GET** `/api/v1/platform/tenants?page=0&size=20`

`size` is clamped to 1–100. Response `200 OK`:

```json
{
  "content": [
    {
      "tenantId": "uuid",
      "slug": "acme",
      "displayName": "Acme Pvt Ltd",
      "businessEmail": "hello@acme.example",
      "status": 1,
      "createdAt": "2026-12-04T00:00:00Z"
    }
  ],
  "page": 0,
  "size": 20,
  "totalElements": 1,
  "totalPages": 1
}
```

**PATCH** `/api/v1/platform/tenants/{tenantId}/status`

```json
{
  "status": "SUSPENDED",
  "reason": "Payment overdue"
}
```

`status` must be `ACTIVE` or `SUSPENDED`; `reason` is optional and limited to
1000 characters. Response `200 OK` returns the updated tenant summary. Status
changes are written to the append-only `tenant_status_history` table. Unknown
tenants return `404 TENANT_NOT_FOUND`; invalid status values return `400
VALIDATION_ERROR`.

Suspending a tenant blocks new logins immediately. Existing access tokens
expire within 15 minutes; refresh attempts fail because the tenant status is
re-checked and the user's refresh tokens are revoked.

## Phase 4 Endpoints

Phase 4 adds organization masters and core HR. Every endpoint requires a tenant
access token; the tenant is taken from the JWT `tenant_id` claim only. Platform
administrators have no tenant claim and receive `403 FORBIDDEN` from every
`/api/v1/employees/**` endpoint (D-24). All list responses use the standard
`content`, `page`, `size`, `totalElements`, `totalPages` shape and clamp `size`
to 1–100.

Server-side sorting (FE-007) is opt-in per list endpoint with two query
parameters: `sort` and `direction` (`asc` or `desc`, default `asc`). Only the
documented field names are accepted; the server maps them to entity properties
and rejects anything else with `400 VALIDATION_ERROR` (raw strings never reach
`Sort.by`). Omitting `sort` preserves the endpoint's default order.

| Endpoint | Accepted `sort` values |
|---|---|
| `GET /api/v1/employees` | `name`, `code`, `department`, `designation`, `status`, `joiningDate` |
| `GET /api/v1/attendance` | `date`, `status`, `checkIn`, `checkOut`, `employee` |
| `GET /api/v1/leave/requests` | `startDate`, `endDate`, `status`, `days`, `appliedAt` |
| `GET /api/v1/shifts` | `name`, `code`, `start`, `end`, `break` |
| `GET /api/v1/org/{branches,departments,designations,employment-types,work-locations}` | `name`, `code`; plus `city` for branches and work locations |

### Organization Profile

**GET** `/api/v1/org/profile`

Requires `ORG_PROFILE_READ`. Returns the tenant's profile. New tenants receive a
profile during registration; V12 backfills existing tenants.

**PUT** `/api/v1/org/profile`

Requires `ORG_PROFILE_WRITE`.

```json
{
  "legalName": "Acme Pvt Ltd",
  "businessEmail": "hello@acme.example",
  "contactNumber": "+91 90000 00000",
  "addressLine1": "1 MG Road",
  "city": "Hyderabad",
  "state": "Telangana",
  "pinCode": "500001",
  "country": "IN",
  "timezone": "Asia/Kolkata",
  "dateFormat": "DD-MM-YYYY",
  "weekStart": 1,
  "financialYearStartMonth": 4,
  "defaultWorkingDays": 5,
  "employeeCodePrefix": "POL"
}
```

`timezone`, `dateFormat`, `weekStart` (1–7), `financialYearStartMonth` (1–12),
`defaultWorkingDays` (1–7), and `employeeCodePrefix` (letters, digits, hyphens)
are required. The prefix is used for generated employee codes.

### Organization Masters

The same resource pattern is used for:

| Resource | Base path | Read permission | Write permission |
|----------|-----------|-----------------|------------------|
| Departments | `/api/v1/org/departments` | `ORG_DEPARTMENT_READ` | `ORG_DEPARTMENT_WRITE` |
| Designations | `/api/v1/org/designations` | `ORG_DESIGNATION_READ` | `ORG_DESIGNATION_WRITE` |
| Branches | `/api/v1/org/branches` | `ORG_BRANCH_READ` | `ORG_BRANCH_WRITE` |
| Work locations | `/api/v1/org/work-locations` | `ORG_WORK_LOCATION_READ` | `ORG_WORK_LOCATION_WRITE` |
| Employment types | `/api/v1/org/employment-types` | `ORG_EMPLOYMENT_TYPE_READ` | `ORG_EMPLOYMENT_TYPE_WRITE` |

- **GET** `{base}?page=0&size=20&q=eng` — tenant-scoped list. Work locations
  additionally accept `branchId`.
- **GET** `{base}/{id}` — one record; unknown or cross-tenant IDs return
  `404 NOT_FOUND`.
- **POST** `{base}` — create. `201 Created`.
- **PUT** `{base}/{id}` — update. `200 OK`.
- **PATCH** `{base}/{id}/status` — body `{ "status": "ACTIVE" | "INACTIVE" }`.
- **DELETE** `{base}/{id}` — soft delete. `204 No Content`.

Department payload: `departmentCode`, `departmentName`, optional
`parentDepartmentId`, optional `description`. Parent chains are validated
against cycles up to 50 levels. Department deletion is rejected with
`400 VALIDATION_ERROR` while active children exist.

Designation payload: `designationCode`, `designationName`, optional
`description`. Employment type payload: `employmentTypeCode`,
`employmentTypeName`, optional `description`, optional `probationPeriodMonths`
(0–24, default 0), and optional `autoConfirmEnabled` (requires probation months
above 0). Employment type responses return `probationPeriodMonths` and
`autoConfirmEnabled`.

Branch payload: `branchCode`, `branchName`, address fields, optional `pinCode`
(six digits, cannot start with 0), two-letter `country`, and `timezone`.

Work location payload: required `branchId`, `workLocationCode`,
`workLocationName`, plus address fields.

Codes are unique per tenant among non-deleted rows; names may repeat. Duplicate codes
return `409 CODE_ALREADY_EXISTS`. A master row referenced by an active employee
cannot be deleted and returns `400 IN_USE_BY_EMPLOYEES`. Branches are considered
in use when an active employee references a work location under the branch.

### Employees

| Endpoint | Permission | Notes |
|----------|------------|-------|
| `GET /api/v1/employees` | `EMPLOYEE_READ` | List/search; summary shape |
| `GET /api/v1/employees/me` | `EMPLOYEE_READ_SELF` | Self record by JWT email |
| `GET /api/v1/employees/me/team` | `EMPLOYEE_READ_TEAM` | Direct reports only |
| `GET /api/v1/employees/{id}` | `EMPLOYEE_READ`, `EMPLOYEE_READ_SELF`, or `EMPLOYEE_READ_TEAM` | Object-level self/team check |
| `GET /api/v1/employees/{id}/history` | `EMPLOYEE_READ`, `EMPLOYEE_READ_SELF`, or `EMPLOYEE_READ_TEAM` | Read-only timeline; object-level self/team check |
| `POST /api/v1/employees` | `EMPLOYEE_WRITE` | `201 Created` |
| `PUT /api/v1/employees/{id}` | `EMPLOYEE_WRITE` | Full update |
| `PATCH /api/v1/employees/{id}/status` | `EMPLOYEE_STATUS_WRITE` | Employment status |
| `DELETE /api/v1/employees/{id}` | `EMPLOYEE_WRITE` | Soft delete, `204`; only INACTIVE or TERMINATED employees. ACTIVE/ON_NOTICE return `409 EMPLOYEE_STATUS_TRANSITION_INVALID` (GAP-M4-08) |
| `GET /api/v1/employees/import/template?format=csv\|xlsx` | `EMPLOYEE_WRITE` | Download CSV or XLSX import template |
| `POST /api/v1/employees/import?mode=VALIDATE_ONLY\|COMMIT` | `EMPLOYEE_WRITE` | Multipart `file`; returns import job with row errors; `201 Created` |
| `GET /api/v1/employees/import/{jobId}` | `EMPLOYEE_WRITE` | Import job status, counts and row errors |
| `GET /api/v1/employees/import/{jobId}/errors` | `EMPLOYEE_WRITE` | CSV error report with `rowNumber,column,message` |
| `POST /api/v1/employees/bulk-update` | `EMPLOYEE_WRITE` (plus `SHIFT_ASSIGNMENT_WRITE` when `shiftId` is set) | Bulk update department, reporting manager, work location, employee category or shift for up to 200 employees; returns per-employee failures |

List query parameters: `page`, `size`, `q` (name, code, or email),
`departmentId`, `designationId`, `branchId`, `employmentStatus`, and
`reportingManagerId`.

The list and team shapes deliberately omit `personalEmail`, `contactNumber`,
`dateOfBirth`, and emergency contacts (D-22). The detail/self shape includes
the personal profile fields; emergency contacts remain in the contacts
subresource. Team object-level access walks the reporting-manager chain up to
50 levels.

Create/update payload:

```json
{
  "employeeCode": "POL-0001",
  "firstName": "Asha",
  "middleName": null,
  "lastName": "Rao",
  "dateOfBirth": "1998-04-12",
  "gender": "FEMALE",
  "personalEmail": "asha.personal@example.com",
  "officialEmail": "asha@acme.example",
  "contactNumber": "+91 90000 11111",
  "dateOfJoining": "2026-01-05",
  "departmentId": "uuid",
  "designationId": "uuid",
  "reportingManagerId": "uuid",
  "employmentTypeId": "uuid",
  "workLocationId": "uuid",
  "qualification": "B.E. Computer Science",
  "workExperienceYears": 4.5,
  "profilePhotoUrl": null
}
```

`employeeCode` is optional. When omitted on create, the server generates
`<PREFIX>-0001` from the organization-profile counter under a row lock (D-21).
Official email is unique per tenant (`409 EMAIL_ALREADY_EXISTS`). Joining dates
may be at most 30 days in the future by default
(`EMPLOYEE_JOINING_LOOKAHEAD_DAYS`). `contactNumber`, when present, must be an
Indian mobile number: optional `+91`, `0091`, or `0` prefix, then ten digits
starting with 6–9, with at most one space or hyphen after the prefix and between
the five-digit groups. Referenced masters must exist in the same tenant.
Reporting-manager cycles and self-reporting are rejected.

Status transitions:

- `ACTIVE` → `INACTIVE` or `ON_NOTICE`
- `INACTIVE` → `ACTIVE`
- `ON_NOTICE` → `ACTIVE` or `TERMINATED`
- `TERMINATED` → none

Any other transition returns `400 INVALID_STATUS_TRANSITION`.

### Employee Bulk Import and Bulk Update (V108, GAP-M4-01)

The import template columns are `employeeCode`, `firstName`, `middleName`,
`lastName`, `dateOfBirth`, `gender`, `personalEmail`, `officialEmail`,
`contactNumber`, `dateOfJoining`, `departmentId`, `designationId`,
`reportingManagerId`, `employmentTypeId`, `workLocationId`, `qualification`,
`workExperienceYears` and `employeeCategoryId`. Required columns are
`firstName`, `lastName`, `officialEmail` and `dateOfJoining`; other columns
may be omitted. Files must be `.csv` or `.xlsx`, at most 5 MB and 2,000 data
rows.

`mode=VALIDATE_ONLY` validates every row and writes nothing to `emp_employees`.
`mode=COMMIT` imports valid rows and skips invalid rows. Each row is validated
for required fields, email shape, Indian mobile format, dates, UUID references,
duplicate official email or employee code inside the file and in the tenant,
and tenant-scoped master references. Invalid rows never create a partial
employee. Before any commit row is created, the tenant `MAX_EMPLOYEES` plan
limit is checked for the whole valid batch; when it would be exceeded, the
request returns `409 PLAN_LIMIT_REACHED`, the job is stored as `FAILED` and no
employee or row error is written. The job records `totalRows`, `validRows`,
`invalidRows`, `importedRows`, `status` and row errors. Fatal file/template
errors return `400 VALIDATION_ERROR`.

The import parser rejects files over 5 MB, XLSX archives with more than 64
entries, single entries over 6 MB or total uncompressed content over 10 MB,
more than 100 columns, more than 2,000 data rows, and malformed XML or ZIP
content. The multipart server limit is 6 MB so the parser returns the normal
`400 VALIDATION_ERROR` envelope; a larger upload is also rejected with `400
VALIDATION_ERROR`. The CSV error report prefixes cells that start with a
formula character (`=`, `+`, `-`, `@`) with an apostrophe to prevent CSV
formula injection when opened in spreadsheet software. Import operations write
`EMPLOYEE_IMPORT_STARTED` and `EMPLOYEE_IMPORT_COMPLETED` audit events and send
the HR/admin `EMPLOYEE_IMPORT_COMPLETED` notification.

Bulk update payload:

```json
{
  "employeeIds": ["uuid"],
  "departmentId": "uuid",
  "reportingManagerId": "uuid",
  "workLocationId": "uuid",
  "employeeCategoryId": "uuid",
  "shiftId": "uuid",
  "effectiveFrom": "2026-12-23",
  "changeReason": "Team transfer"
}
```

All fields except `employeeIds` are optional, but at least one update field is
required. Each employee update uses the normal employee validation, history and
audit rules; shift updates use the shift-assignment service and require
`SHIFT_ASSIGNMENT_WRITE`. Tenant isolation hides other tenants' employees, which
are returned as failed items. The batch writes `EMPLOYEE_BULK_UPDATED` with
requested/updated/failed counts.

### Employee History

**GET** `/api/v1/employees/{id}/history`

Returns the employee's append-only change timeline in ascending
`effectiveFrom` order. The endpoint uses the same read authorities and
object-level self/team check as employee detail, so cross-tenant or unreadable
employee IDs return `404 NOT_FOUND` / `403 FORBIDDEN` consistently.

```json
[
  {
    "employeeHistoryId": "uuid",
    "employeeId": "uuid",
    "changeType": "DEPARTMENT",
    "oldValue": {
      "departmentId": "uuid",
      "departmentName": "Engineering"
    },
    "newValue": {
      "departmentId": "uuid",
      "departmentName": "Product"
    },
    "effectiveFrom": "2026-02-01T10:00:00Z",
    "changedBy": "uuid",
    "changeReason": null
  }
]
```

`changeType` is one of `EMPLOYMENT_STATUS`, `DEPARTMENT`, `DESIGNATION`,
`REPORTING_MANAGER`, `WORK_LOCATION`, or `EMPLOYMENT_TYPE`. One row is written
per changed field inside the same transaction as `PUT /employees/{id}` or
`PATCH /employees/{id}/status`. `oldValue` and `newValue` are JSONB snapshots
that include the display name at the time of the change, so later master-data
renames do not rewrite history. History rows are append-only: the database
rejects `UPDATE` and `DELETE` (D-26).

### Employee Subresources

All are nested under `/api/v1/employees/{employeeId}`:

| Subresource | Path | Write permission |
|-------------|------|------------------|
| Addresses | `/addresses` | `EMPLOYEE_WRITE` |
| Contacts | `/contacts` | `EMPLOYEE_WRITE` |
| Documents | `/documents` | `EMPLOYEE_WRITE` |

Reads use the same any-of read authorities as employee detail and apply the
self/team object check. Only one active address per type (`CURRENT`,
`PERMANENT`) is allowed. Contact types are `PERSONAL_EMAIL`, `PERSONAL_PHONE`,
and `EMERGENCY`; an emergency contact requires a name. Documents store metadata
and an external URL only (no file upload); expiry cannot precede issue date.

Each subresource supports `GET` (list), `POST` (create, `201`), `PUT /{id}`
(update), and `DELETE /{id}` (soft delete, `204`).

### Phase 4 Permissions

| Code | Assigned to |
|------|-------------|
| `ORG_PROFILE_READ` / `ORG_PROFILE_WRITE` | `TENANT_ADMIN`, `HR_ADMIN` (read also to `MANAGER`) |
| `ORG_DEPARTMENT_READ` / `_WRITE` | `TENANT_ADMIN`, `HR_ADMIN` (read also to `MANAGER`) |
| `ORG_DESIGNATION_READ` / `_WRITE` | `TENANT_ADMIN`, `HR_ADMIN` (read also to `MANAGER`) |
| `ORG_BRANCH_READ` / `_WRITE` | `TENANT_ADMIN`, `HR_ADMIN` (read also to `MANAGER`) |
| `ORG_WORK_LOCATION_READ` / `_WRITE` | `TENANT_ADMIN`, `HR_ADMIN` (read also to `MANAGER`) |
| `ORG_EMPLOYMENT_TYPE_READ` / `_WRITE` | `TENANT_ADMIN`, `HR_ADMIN` (read also to `MANAGER`) |
| `EMPLOYEE_READ` / `EMPLOYEE_WRITE` | `TENANT_ADMIN`, `HR_ADMIN` |
| `EMPLOYEE_READ_SELF` | All tenant roles, including `EMPLOYEE` |
| `EMPLOYEE_READ_TEAM` | `TENANT_ADMIN`, `HR_ADMIN`, `MANAGER` |
| `EMPLOYEE_STATUS_WRITE` | `TENANT_ADMIN`, `HR_ADMIN` |

## Phase 5 Endpoints

Phase 5 adds shift master data, effective-dated assignments, and self-service.
Every endpoint requires a tenant access token; the tenant comes from the JWT
`tenant_id` claim only. Platform administrators have no tenant claim and receive
`403 FORBIDDEN`. Shift times are wall-clock `HH:mm:ss` values interpreted in the
organization-profile timezone; no endpoint accepts a per-shift timezone (D-29).
List responses use the standard `content`, `page`, `size`, `totalElements`,
`totalPages` shape and clamp `size` to 1-100.

### Shift Master

| Endpoint | Permission | Notes |
|----------|------------|-------|
| `GET /api/v1/shifts` | `SHIFT_READ` | List/search; `page`, `size`, `q`, `active`, `applicableWorkLocationId`; sorted by name |
| `GET /api/v1/shifts/{shiftId}` | `SHIFT_READ` | One shift with working days |
| `POST /api/v1/shifts` | `SHIFT_WRITE` | `201 Created` |
| `PUT /api/v1/shifts/{shiftId}` | `SHIFT_WRITE` | Full update |
| `PATCH /api/v1/shifts/{shiftId}/status` | `SHIFT_WRITE` | Body `status` is `ACTIVE` or `INACTIVE` |
| `DELETE /api/v1/shifts/{shiftId}` | `SHIFT_WRITE` | Soft delete, `204`; `409 SHIFT_IN_USE` when assignment history exists |
| `GET /api/v1/shifts/{shiftId}/assignments` | `SHIFT_ASSIGNMENT_READ` | Assignment history for the shift |

Create/update payload:

```json
{
  "shiftCode": "NIGHT",
  "shiftName": "Night Shift",
  "startTime": "22:00",
  "endTime": "06:00",
  "breakDurationMinutes": 45,
  "gracePeriodMinutes": 10,
  "workingDays": [1, 2, 3, 4, 5],
  "applicableWorkLocationId": null,
  "description": "Operations night coverage",
  "active": true
}
```

- `shiftCode` is trimmed, uppercased, and must match `^[A-Z0-9-]{2,40}$`;
  duplicates among non-deleted rows return `409 CODE_ALREADY_EXISTS`.
- `shiftName` is required and limited to 150 characters.
- `startTime` and `endTime` are required and must differ. `isOvernight` is
  derived as `endTime <= startTime`; clients cannot set it.
- `breakDurationMinutes` is 0-240 and `gracePeriodMinutes` is 0-120; both
  default to 0 when omitted.
- `workingDays` is required, may contain 1 (Monday) through 7 (Sunday), must
  not contain duplicates, and is returned sorted ascending (D-27).
- `applicableWorkLocationId` is optional. `null` or omission means the shift
  applies to every work location in the tenant. A supplied ID must belong to
  the tenant and be active; otherwise the API returns `404
  WORK_LOCATION_NOT_FOUND` or `400 WORK_LOCATION_INACTIVE` (D-30).
- `active` defaults to `true` on create; update applies it when present.

Response:

```json
{
  "shiftId": "uuid",
  "shiftCode": "NIGHT",
  "shiftName": "Night Shift",
  "startTime": "22:00:00",
  "endTime": "06:00:00",
  "isOvernight": true,
  "breakDurationMinutes": 45,
  "gracePeriodMinutes": 10,
  "workingDays": [1, 2, 3, 4, 5],
  "workingDaysSummary": "Mon, Tue, Wed, Thu, Fri",
  "weeklyOffSummary": "Sat, Sun",
  "applicableWorkLocationId": "uuid-or-null",
  "applicableWorkLocationName": "Hyderabad HQ or null",
  "description": "Operations night coverage",
  "active": true,
  "createdAt": "2026-02-01T10:00:00Z",
  "updatedAt": "2026-02-01T10:00:00Z"
}
```

Overnight shifts keep their entered wall-clock values (`22:00`-`06:00`) and are
never normalized to `22:00`-`30:00`. Editing a shift does not rewrite
assignment rows (D-28). A shift with any assignment history cannot be deleted;
deactivate it with the status endpoint instead. The list filter is an exact
match on the shift's own `applicableWorkLocationId`; shifts with no applicable
location are returned only when the filter is omitted.

### Employee Shift Assignments

| Endpoint | Permission | Notes |
|----------|------------|-------|
| `GET /api/v1/employees/{employeeId}/shift-assignments` | `SHIFT_ASSIGNMENT_READ`, or `SHIFT_SELF_READ` for own record | Full history |
| `GET /api/v1/employees/{employeeId}/shift-assignments/current?asOf=YYYY-MM-DD` | `SHIFT_ASSIGNMENT_READ`, or `SHIFT_SELF_READ` for own record | `200` with current shift, `204` when none is effective |
| `POST /api/v1/employees/{employeeId}/shift-assignments` | `SHIFT_ASSIGNMENT_WRITE` | `201 Created` |
| `PATCH /api/v1/employees/{employeeId}/shift-assignments/{assignmentId}/end` | `SHIFT_ASSIGNMENT_WRITE` | Sets `effectiveTo` |

`asOf` defaults to the current date in the organization-profile timezone. The
self-service path uses `SHIFT_SELF_READ` and an object-level check that the
`employeeId` belongs to the authenticated user's `official_email`; a mismatch
returns `403 FORBIDDEN`.

Assignment payload:

```json
{
  "shiftId": "uuid",
  "effectiveFrom": "2026-02-01",
  "effectiveTo": null,
  "changeReason": "Onboarding"
}
```

- The employee must exist in the tenant and not be deleted; the shift must
  exist and be active. Inactive shifts are rejected.
- When the shift has an `applicableWorkLocationId`, the employee's
  `workLocationId` must equal it. A different or missing employee location is
  rejected with `400 WORK_LOCATION_MISMATCH` (D-31). A shift without an
  applicable location accepts employees at any location.
- `effectiveTo` is optional and must be on or after `effectiveFrom`; ranges are
  inclusive.
- Reassigning with a later `effectiveFrom` auto-closes the employee's open
  assignment on the day before the new start, then creates the new row (D-32).
  Reusing the current start date is not auto-closed and returns
  `409 SHIFT_ASSIGNMENT_OVERLAP`. Auto-close is controlled by
  `app.shift.auto-close-previous-on-reassign` (default `true`).
- Other overlapping assignments for the same employee return
  `409 SHIFT_ASSIGNMENT_OVERLAP`. The GiST exclusion constraint is the
  authoritative concurrency guard.
- `changeReason` is optional and limited to 500 characters.

End payload: `{ "effectiveTo": "2026-03-31" }`. Ending does not delete the
assignment; it closes the effective range and preserves history.

Current-shift response:

```json
{
  "shiftAssignmentId": "uuid",
  "employeeId": "uuid",
  "employeeCode": "POL-0001",
  "employeeName": "Asha Rao",
  "shiftId": "uuid",
  "shiftCode": "NIGHT",
  "shiftName": "Night Shift",
  "startTime": "22:00:00",
  "endTime": "06:00:00",
  "isOvernight": true,
  "effectiveFrom": "2026-02-01",
  "effectiveTo": null,
  "assignedBy": "uuid",
  "changeReason": "Onboarding",
  "asOfDate": "2026-03-10",
  "endsAtLocal": "2026-03-11T06:00:00",
  "endsAtNextDay": true
}
```

`endsAtLocal` resolves the overnight end to the concrete next calendar day and
`endsAtNextDay` mirrors `isOvernight`. Consumers must not assume `endTime` is on
the same date as `startTime`.

### Self-Service

**GET** `/api/v1/shifts/me`

Requires `SHIFT_SELF_READ`. Resolves the employee by the authenticated user's
email and returns only that employee's current assignment and history. When no
employee profile is linked, the endpoint returns `404 NOT_FOUND`; the frontend
renders a "not linked" state.

```json
{
  "employeeId": "uuid",
  "employeeCode": "POL-0001",
  "employeeName": "Asha Rao",
  "current": { "...": "current-shift response or null" },
  "history": [ { "...": "assignment response" } ]
}
```

### Phase 5 Permissions

| Code | Assigned to |
|------|-------------|
| `SHIFT_READ` | `TENANT_ADMIN`, `HR_ADMIN`, `MANAGER` |
| `SHIFT_WRITE` | `TENANT_ADMIN`, `HR_ADMIN` |
| `SHIFT_ASSIGNMENT_READ` | `TENANT_ADMIN`, `HR_ADMIN` |
| `SHIFT_ASSIGNMENT_WRITE` | `TENANT_ADMIN`, `HR_ADMIN` |
| `SHIFT_SELF_READ` | `TENANT_ADMIN`, `HR_ADMIN`, `MANAGER`, `EMPLOYEE` |

The legacy Phase 2 codes `SHIFT_MANAGE` and `OWN_SHIFT_VIEW` remain in the
catalog but are not used by Phase 5 endpoints.

### Phase 5 Error Codes

| Code | HTTP | Meaning |
|------|------|---------|
| `VALIDATION_ERROR` | 400 | Invalid times, working days, status, or effective dates |
| `CODE_ALREADY_EXISTS` | 409 | Duplicate shift code in the tenant |
| `WORK_LOCATION_NOT_FOUND` | 404 | Applicable work location does not exist in the tenant or is deleted |
| `WORK_LOCATION_INACTIVE` | 400 | Applicable work location is inactive |
| `WORK_LOCATION_MISMATCH` | 400 | Employee's work location does not match a location-scoped shift |
| `SHIFT_ASSIGNMENT_OVERLAP` | 409 | Overlapping effective dates for the employee |
| `SHIFT_IN_USE` | 409 | Shift has assignment history and cannot be deleted |
| `NOT_FOUND` | 404 | Shift, employee, assignment, or linked employee profile missing |
| `FORBIDDEN` | 403 | Caller lacks the required permission or self object access |

## Phase 6 Endpoints

Phase 6 adds attendance records, regularization, the tenant attendance policy,
the holiday calendar, and manual period locks. Every endpoint requires a tenant
access token; the tenant comes from the JWT `tenant_id` claim only. Platform
administrators have no tenant claim and receive `403 FORBIDDEN`. List responses
use the standard `content`, `page`, `size`, `totalElements`, `totalPages` shape
and clamp `size` to 1-100.

Attendance dates are tenant-local calendar dates. Shift times are wall-clock
values interpreted in the organization-profile timezone, and response
timestamps (`checkInAt`, `checkOutAt`, history `effectiveFrom`) are ISO-8601
instants. Manual-entry and correction requests accept `LocalDateTime` values,
which the backend interprets in the tenant timezone; self check-in/check-out
always uses server time.

The supported attendance statuses are `PRESENT`, `ABSENT`, `HALF_DAY`,
`WEEKLY_OFF`, `HOLIDAY`, `ON_LEAVE`, `WORK_FROM_HOME`, and `NOT_MARKED`.
`NOT_MARKED` is the initial/placeholder state and cannot be set through manual
entry or correction. `ON_LEAVE` is written by approved leave and can also be set
manually by HR; leave approval performs the write atomically (D-41).

### Attendance Self-Service and Records

| Endpoint | Permission | Notes |
|----------|------------|-------|
| `POST /api/v1/attendance/check-in` | `ATTENDANCE_CHECK_IN` | `201 Created`; server time is the check-in |
| `POST /api/v1/attendance/check-out` | `ATTENDANCE_CHECK_OUT` | `200 OK`; server time is the check-out |
| `GET /api/v1/attendance/me?from&to` | `ATTENDANCE_SELF_READ` | Own records plus monthly summary |
| `GET /api/v1/attendance/summary?employeeId&from&to` | `ATTENDANCE_SELF_READ`, `ATTENDANCE_READ`, or `ATTENDANCE_TEAM_READ` | Self when `employeeId` omitted; object-level check otherwise |
| `GET /api/v1/attendance/summary/company?from&to` | `ATTENDANCE_READ` | Tenant-wide totals for the selected range |
| `GET /api/v1/attendance?from&to&employeeId&status&page&size` | `ATTENDANCE_READ` or `ATTENDANCE_TEAM_READ` | Tenant-wide for `ATTENDANCE_READ`; direct/indirect reports for team readers |
| `GET /api/v1/attendance/{attendanceId}` | `ATTENDANCE_SELF_READ`, `ATTENDANCE_READ`, or `ATTENDANCE_TEAM_READ` | Object-level self/team check |
| `GET /api/v1/attendance/{attendanceId}/history` | Same as detail | Read-only append-only timeline |
| `POST /api/v1/attendance` | `ATTENDANCE_WRITE` | HR manual entry, `201 Created` |
| `PUT /api/v1/attendance/{attendanceId}` | `ATTENDANCE_WRITE` | HR correction, writes history |

`from` defaults to the first day of the current tenant month and `to` defaults
to today. Supplied ranges are inclusive and limited to 366 days. List sorting is
`attendanceDate DESC, createdAt DESC`.

Check-in payload:

```json
{
  "workFromHome": false,
  "remarks": "Reached office"
}
```

`workFromHome` defaults to `false`. A check-in records `PRESENT` or
`WORK_FROM_HOME`. Check-out payload:

```json
{
  "remarks": "Leaving after handover"
}
```

A completed presence under the policy full-day threshold becomes `HALF_DAY`;
at or above the threshold it stays `PRESENT`/`WORK_FROM_HOME`. A very short
pair is never silently rewritten to `ABSENT`; `ABSENT` remains an explicit HR
status.

Attendance date derivation (D-33): if the employee's shift assignment on the
previous calendar day is overnight and the current local time is before that
shift's end time, the check-in belongs to the previous day's shift. Otherwise
it belongs to today. The derivation uses the shift assignment in force on the
*previous* calendar day (not the current day), so a night-to-day shift switch or
a check-in immediately after a weekly off is attributed correctly. With no
previous shift, the policy standard window is used as the same fallback. Each
record snapshots the shift id/code/name, wall-clock times, overnight flag,
expected instants, break minutes, and the calculated metrics, so a later shift
edit cannot rewrite historical attendance.

Manual entry payload:

```json
{
  "employeeId": "uuid",
  "attendanceDate": "2026-03-10",
  "status": "PRESENT",
  "checkInAt": "2026-03-10T09:05:00",
  "checkOutAt": "2026-03-10T18:10:00",
  "remarks": "Badge reader outage"
}
```

Correction payload:

```json
{
  "status": "PRESENT",
  "checkInAt": "2026-03-10T09:00:00",
  "checkOutAt": "2026-03-10T18:00:00",
  "changeReason": "Correcting the recorded check-in",
  "remarks": "Verified with the employee"
}
```

Status matrix (D-34/D-35): `PRESENT`, `HALF_DAY`, and `WORK_FROM_HOME` require a
check-in and may carry a check-out. `ABSENT`, `WEEKLY_OFF`, `HOLIDAY`,
`ON_LEAVE`, and `NOT_MARKED` cannot carry either timestamp. Manual entry for a
future date returns `400 ATTENDANCE_FUTURE_DATE`. Manual entry that conflicts
with an existing non-`NOT_MARKED` record returns `409
ATTENDANCE_ALREADY_EXISTS` and directs the caller to the correction endpoint.

Attendance record response:

```json
{
  "attendanceId": "uuid",
  "employeeId": "uuid",
  "employeeCode": "POL-0001",
  "employeeName": "Asha Rao",
  "attendanceDate": "2026-03-10",
  "status": "PRESENT",
  "shiftId": "uuid-or-null",
  "shiftCode": "GENERAL",
  "shiftName": "General Shift",
  "shiftStartTime": "09:00:00",
  "shiftEndTime": "18:00:00",
  "shiftOvernight": false,
  "expectedStartAt": "2026-03-10T03:30:00Z",
  "expectedEndAt": "2026-03-10T12:30:00Z",
  "checkInAt": "2026-03-10T03:35:00Z",
  "checkOutAt": "2026-03-10T12:40:00Z",
  "checkInSource": "SELF",
  "checkOutSource": "SELF",
  "breakMinutes": 45,
  "workedMinutes": 480,
  "lateMinutes": 0,
  "earlyDepartureMinutes": 0,
  "remarks": "Reached office",
  "createdAt": "2026-03-10T03:35:00Z",
  "updatedAt": "2026-03-10T12:40:00Z"
}
```

`checkInSource` and `checkOutSource` are tracked independently because the two
stamps can originate from different flows (for example a `SELF` check-in followed
by a `REGULARIZATION` check-out). Each is `SELF` or `HR`, and each is null
exactly when its matching timestamp is null.

My attendance response adds the employee identity, the effective range, the
record list, and this summary:

```json
{
  "employeeId": "uuid",
  "employeeCode": "POL-0001",
  "employeeName": "Asha Rao",
  "from": "2026-03-01",
  "to": "2026-03-31",
  "totalDays": 31,
  "expectedWorkingDays": 22,
  "presentDays": 15,
  "workFromHomeDays": 2,
  "halfDays": 1,
  "absentDays": 1,
  "weeklyOffDays": 8,
  "holidayDays": 1,
  "onLeaveDays": 1,
  "upcomingLeaveDays": 0,
  "notMarkedDays": 2,
  "totalWorkedMinutes": 8160,
  "lateCount": 3,
  "earlyDepartureCount": 1
}
```

The summary derives calendar holidays and weekly offs from the holiday
calendar, active shift pattern (or policy weekly offs when no shift applies),
and the policy, up to today. Explicit records are counted by their stored
status, so manual `ON_LEAVE`, `ABSENT`, `HOLIDAY`, and `WEEKLY_OFF` rows are not
lost. Future dates are excluded from derived counts. `totalDays` is capped at
the window up to today, and approved future leave inside the requested window
is reported separately in `upcomingLeaveDays` (PA-11). `onLeaveDays` covers
leave up to today only, so the counted parts never exceed `totalDays`.

The company summary returns the same window fields plus tenant-wide counts:
`totalRecords`, `present`, `workFromHome`, `halfDay`, `absent`, `onLeave`,
`notMarked`, and `late`. `notMarked` is derived from expected employee-days
(PA-06): each employee contributes the working days of their shift pattern
that are not holidays for their work location, clipped to their joining date
and any open exit process's last working day. `notMarked` is the expected
employee-days minus the marked records, never negative. It is gated by
`ATTENDANCE_READ`.

Attendance history entries use the same shape as employee history:

```json
[
  {
    "attendanceHistoryId": "uuid",
    "changeType": "CHECK_IN",
    "oldValue": null,
    "newValue": {
      "attendanceStatus": "PRESENT",
      "checkInAt": "2026-03-10T03:35:00Z",
      "checkOutAt": null,
      "workedMinutes": null,
      "lateMinutes": 0,
      "earlyDepartureMinutes": 0
    },
    "effectiveFrom": "2026-03-10T03:35:00Z",
    "changedBy": "uuid",
    "changeReason": null
  }
]
```

`changeType` is one of `CHECK_IN`, `CHECK_OUT`, `HR_ENTRY`, `HR_CORRECTION`,
`REGULARIZATION_APPROVED`, or `LEAVE_APPROVED`. `LEAVE_CANCELLED` is reserved for
the deferred HR revoke flow and is not written by Phase 7 endpoints. History rows
are append-only; the database rejects `UPDATE` and `DELETE` (D-37). Manual entry,
correction, regularization approval, leave approval, and self
check-in/check-out write history in the same transaction as the record change.
Self-service check-in and check-out are recorded in the append-only attendance
history only and are intentionally not written to the audit log (WF-ATT-006).
The audit log covers corrections, manual entries, regularizations, and period
locks, which are the supervisory actions that need an audit trail.

### Attendance Regularization

| Endpoint | Permission | Notes |
|----------|------------|-------|
| `POST /api/v1/attendance/regularization` | `ATTENDANCE_REGULARIZATION_SELF_CREATE` | Submit own request, `201 Created` |
| `GET /api/v1/attendance/regularization/me` | `ATTENDANCE_REGULARIZATION_SELF_CREATE`, `ATTENDANCE_REGULARIZATION_READ`, or `ATTENDANCE_REGULARIZATION_REVIEW` | Own request history |
| `GET /api/v1/attendance/regularization?status&employeeId&from&to&page&size` | `ATTENDANCE_REGULARIZATION_READ` or `ATTENDANCE_REGULARIZATION_REVIEW` | Tenant-wide for HR; direct/indirect reports for managers |
| `GET /api/v1/attendance/regularization/{requestId}` | `ATTENDANCE_REGULARIZATION_SELF_CREATE`, `ATTENDANCE_REGULARIZATION_READ`, or `ATTENDANCE_REGULARIZATION_REVIEW` | Object-level self/team check |
| `POST /api/v1/attendance/regularization/{requestId}/approve` | `ATTENDANCE_REGULARIZATION_REVIEW` | `200 OK` |
| `POST /api/v1/attendance/regularization/{requestId}/reject` | `ATTENDANCE_REGULARIZATION_REVIEW` | `200 OK` |
| `POST /api/v1/attendance/regularization/{requestId}/cancel` | `ATTENDANCE_REGULARIZATION_SELF_CREATE` | Cancel own pending request, `200 OK` |

Create payload:

```json
{
  "attendanceDate": "2026-03-09",
  "requestedCheckIn": "2026-03-09T09:00:00",
  "requestedCheckOut": "2026-03-09T18:00:00",
  "reason": "Forgot to check out before leaving"
}
```

At least one requested timestamp is required; when both are present, checkout
must be after check-in. The reason is 5-2000 characters. The date cannot be in
the future and must fall within the policy
`maxRegularizationDaysBack` window. One pending request per employee per date is
allowed (`409 ATTENDANCE_REGULARIZATION_PENDING`). Self-service creation is
blocked while the period is locked. The list `status` filter accepts `PENDING`,
`APPROVED`, `REJECTED`, or `CANCELLED`.

Optional review payload:

```json
{
  "reviewRemarks": "Verified against the access log"
}
```

Approve applies the requested stamps to the attendance record (creating it if
needed), recalculates worked/late/early metrics, writes a
`REGULARIZATION_APPROVED` history row, and marks the request `APPROVED` in the
same transaction. Reject only records the reviewer, timestamp, and remarks.
Both actions require a `PENDING` request (`409
ATTENDANCE_REGULARIZATION_NOT_PENDING` otherwise), and approval is blocked while
the period is locked. A partial check-in-only request merges with the existing
check-out. If the merged check-out is not after the requested check-in, approval
is rejected with `400 VALIDATION_ERROR` and the existing check-out is left
unchanged (PA-10); it is never silently cleared. Correct both times in one
request instead.

Cancel lets the owning employee withdraw a `PENDING` request and sets its status
to `CANCELLED`. It requires the `ATTENDANCE_REGULARIZATION_SELF_CREATE`
permission plus the object-level self check, so another employee receives `403
FORBIDDEN`. A non-pending request returns `409
ATTENDANCE_REGULARIZATION_NOT_PENDING`, and cancellation is blocked while the
period is locked (`409 ATTENDANCE_PERIOD_LOCKED`). Cancellation writes no
attendance history and does not modify the attendance record; the request row is
its own audit trail, mirroring rejection.

Regularization response:

```json
{
  "regularizationRequestId": "uuid",
  "employeeId": "uuid",
  "employeeCode": "POL-0001",
  "employeeName": "Asha Rao",
  "attendanceDate": "2026-03-09",
  "requestedCheckInAt": "2026-03-09T03:30:00Z",
  "requestedCheckOutAt": "2026-03-09T12:30:00Z",
  "status": "PENDING",
  "reason": "Forgot to check out before leaving",
  "reviewedBy": null,
  "reviewedAt": null,
  "reviewRemarks": null,
  "attendanceId": null,
  "createdAt": "2026-03-10T04:00:00Z",
  "updatedAt": "2026-03-10T04:00:00Z"
}
```

### Attendance Policy and Holidays

| Endpoint | Permission | Notes |
|----------|------------|-------|
| `GET /api/v1/attendance/policies/current` | `ATTENDANCE_POLICY_READ`, `ATTENDANCE_SELF_READ`, `ATTENDANCE_READ`, or `ATTENDANCE_TEAM_READ` | Tenant policy |
| `PUT /api/v1/attendance/policies/current` | `ATTENDANCE_POLICY_WRITE` | Full update |
| `GET /api/v1/attendance/holidays?from&to&workLocationId` | Policy/self/tenant/team attendance read | Holiday calendar |
| `POST /api/v1/attendance/holidays` | `ATTENDANCE_HOLIDAY_WRITE` | `201 Created` |
| `PUT /api/v1/attendance/holidays/{holidayId}` | `ATTENDANCE_HOLIDAY_WRITE` | Update |
| `DELETE /api/v1/attendance/holidays/{holidayId}` | `ATTENDANCE_HOLIDAY_WRITE` | Soft delete, `204 No Content` |

Policy payload:

```json
{
  "policyName": "Default Attendance Policy",
  "standardStartTime": "09:00",
  "standardEndTime": "18:00",
  "gracePeriodMinutes": 10,
  "earlyDepartureGraceMinutes": 0,
  "halfDayMinimumMinutes": 240,
  "fullDayMinimumMinutes": 480,
  "weeklyOffDays": [6, 7],
  "maxRegularizationDaysBack": 30,
  "description": "Tenant-wide attendance rules"
}
```

`standardStartTime` and `standardEndTime` must differ; `weeklyOffDays` uses 1
(Monday) through 7 (Sunday), must contain 1-7 unique days, and is returned
sorted ascending. `halfDayMinimumMinutes` is 1-1440 and
`fullDayMinimumMinutes` must be at least the half-day value and at most 1440.
Each tenant has exactly one policy; registration creates the default and V19
backfills existing tenants.

Holiday payload:

```json
{
  "holidayDate": "2026-03-14",
  "holidayName": "Holi",
  "applicableWorkLocationId": null,
  "description": "Tenant-wide holiday"
}
```

`applicableWorkLocationId` is optional; `null` means the holiday applies to
every work location. A location-scoped holiday must belong to the tenant. One
holiday per date per scope is allowed (`409 ATTENDANCE_HOLIDAY_DUPLICATE`).
Holiday list responses include `applicableWorkLocationName`.

### Attendance Period Locks

| Endpoint | Permission | Notes |
|----------|------------|-------|
| `GET /api/v1/attendance/period-locks?year` | `ATTENDANCE_PERIOD_LOCK_WRITE` | Lock episodes, newest first |
| `POST /api/v1/attendance/period-locks` | `ATTENDANCE_PERIOD_LOCK_WRITE` | Lock a month, `201 Created` |
| `POST /api/v1/attendance/period-locks/{periodLockId}/reopen` | `ATTENDANCE_PERIOD_LOCK_WRITE` | Reopen an active lock |

Lock payload:

```json
{
  "year": 2026,
  "month": 3
}
```

`year` is 2000-2100 and `month` is 1-12. At most one active lock exists per
tenant per month (`409 ATTENDANCE_PERIOD_ALREADY_LOCKED`). Reopening closes the
episode; a later re-lock inserts a new row, so the lock/reopen trail is
preserved. Period locks are manual only (D-36); there is no automatic month-end
lock.

While a month is locked, employee self check-in/check-out and self-service
regularization creation are rejected with `409 ATTENDANCE_PERIOD_LOCKED`, and
regularization approval is blocked. HR holders of `ATTENDANCE_WRITE` may still
enter or correct records in a locked period, and every change is written to the
append-only history.

Lock response:

```json
{
  "periodLockId": "uuid",
  "year": 2026,
  "month": 3,
  "locked": true,
  "lockedAt": "2026-04-01T04:00:00Z",
  "lockedBy": "uuid",
  "reopenedAt": null,
  "reopenedBy": null,
  "createdAt": "2026-04-01T04:00:00Z"
}
```

### Phase 6 Permissions

| ID | Code | Assigned to |
|----|------|-------------|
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

`TENANT_ADMIN` and `HR_ADMIN` receive all 13 codes; `MANAGER` receives 8
(self read/check-in/check-out, team read, self-create, regularization read and
review, policy read); `EMPLOYEE` receives 4 (self read, check-in, check-out,
self-create). The legacy Phase 2 codes `ATTENDANCE_MANAGE`,
`TEAM_ATTENDANCE_VIEW`, and `OWN_ATTENDANCE_VIEW` remain in the catalog but are
not used by Phase 6 endpoints.

### Phase 6 Error Codes

| Code | HTTP | Meaning |
|------|------|---------|
| `VALIDATION_ERROR` | 400 | Invalid status, timestamps, reason, or policy values |
| `ATTENDANCE_RANGE_TOO_LARGE` | 400 | A list/summary/holiday range exceeds 366 days (BE-006) |
| `ATTENDANCE_FUTURE_DATE` | 400 | Manual entry or regularization for a future date |
| `ATTENDANCE_REGULARIZATION_WINDOW` | 400 | Request outside the policy look-back window |
| `ATTENDANCE_ALREADY_CHECKED_IN` | 409 | The employee already has an open check-in |
| `ATTENDANCE_ALREADY_EXISTS` | 409 | A non-placeholder record already exists for the date; use correction |
| `ATTENDANCE_NO_OPEN_CHECK_IN` | 409 | Check-out without an open check-in |
| `ATTENDANCE_REGULARIZATION_PENDING` | 409 | A pending request already exists for the date |
| `ATTENDANCE_REGULARIZATION_NOT_PENDING` | 409 | Reviewing or cancelling a request that is not pending |
| `ATTENDANCE_HOLIDAY_DUPLICATE` | 409 | Holiday already exists for the date and scope |
| `ATTENDANCE_PERIOD_LOCKED` | 409 | Self-service write, cancellation, or approval in a locked period |
| `ATTENDANCE_PERIOD_ALREADY_LOCKED` | 409 | The month already has an active lock |
| `ATTENDANCE_PERIOD_NOT_LOCKED` | 409 | Reopening a month that is already open |
| `ATTENDANCE_EMPLOYEE_NOT_FOUND` | 404 | Employee does not exist in the tenant |
| `NOT_FOUND` | 404 | Attendance record, request, holiday, lock, or linked employee profile missing |
| `ATTENDANCE_POLICY_MISSING` | 500 | Tenant has no attendance policy (V19 normally backfills it) |
| `FORBIDDEN` | 403 | Caller lacks the required permission or object-level self/team access |

## Phase 7 Endpoints

Phase 7 adds leave types, leave policies, employee leave requests with a single
approval stage, yearly balances, and the append-only ledger. Every endpoint
requires a tenant access token; the tenant comes from the JWT `tenant_id` claim
only. Platform administrators have no tenant claim and receive `403 FORBIDDEN`.
List responses use the standard `content`, `page`, `size`, `totalElements`,
`totalPages` shape and clamp `size` to 1-100.

Leave dates are tenant-local calendar dates. Response timestamps (`appliedAt`,
`reviewedAt`, `cancelledAt`, `actedAt`, `createdAt`, `updatedAt`) are ISO-8601
instants. Total days exclude holidays and non-working days: the backend resolves
working dates from the shared holiday calendar, the employee's active shift
assignment, and the attendance policy weekly offs as the fallback. A full-day
request stores `totalDays` as the working-date count; a half-day request is a
single working date worth `0.50`.

Applications are limited to `app.leave.max-request-days` calendar days (default
30) and may not start more than `app.leave.max-lookback-days` days in the past
(default 90). A request must also start and end in the same tenant-local
calendar year; a range that crosses 31 December / 1 January is rejected with
`400 LEAVE_CROSS_YEAR_NOT_ALLOWED` because balances are keyed per
(employee, type, year) and Phase 7 does not split a request across two yearly
balance rows (D-46). Self-approval is disabled unless
`app.leave.allow-self-approval=true`. No new required environment variable is
introduced.

### Leave Types

| Endpoint | Permission | Notes |
|----------|------------|-------|
| `GET /api/v1/leave/types?activeOnly=false` | `LEAVE_TYPE_READ` | List tenant leave types |
| `POST /api/v1/leave/types` | `LEAVE_TYPE_WRITE` | `201 Created` |
| `PUT /api/v1/leave/types/{leaveTypeId}` | `LEAVE_TYPE_WRITE` | Update |
| `DELETE /api/v1/leave/types/{leaveTypeId}` | `LEAVE_TYPE_WRITE` | Soft delete, `204 No Content` |

Type payload:

```json
{
  "leaveTypeCode": "CL",
  "leaveTypeName": "Casual Leave",
  "paid": true,
  "description": "Short personal leave",
  "active": true
}
```

The code is trimmed and normalized to uppercase; the name is 1-100 characters.
An active duplicate code returns `409 LEAVE_TYPE_CODE_DUPLICATE`. A type with
active policies cannot be deleted (`409 LEAVE_TYPE_IN_USE`).

### Leave Policies

| Endpoint | Permission | Notes |
|----------|------------|-------|
| `GET /api/v1/leave/policies?leaveTypeId&workLocationId` | `LEAVE_POLICY_READ` | List policies |
| `POST /api/v1/leave/policies` | `LEAVE_POLICY_WRITE` | `201 Created` |
| `PUT /api/v1/leave/policies/{leavePolicyId}` | `LEAVE_POLICY_WRITE` | Update |
| `DELETE /api/v1/leave/policies/{leavePolicyId}` | `LEAVE_POLICY_WRITE` | Soft delete, `204 No Content` |

Policy payload:

```json
{
  "leaveTypeId": "uuid",
  "annualEntitlementDays": 12.0,
  "accrualFrequency": "NONE",
  "carryForwardEnabled": false,
  "maxCarryForwardDays": null,
  "maxConsecutiveDays": null,
  "halfDayAllowed": true,
  "allowsNegativeBalance": false,
  "requiresManagerApproval": true,
  "requiresHrFinalApproval": false,
  "sandwichRuleEnabled": false,
  "applicableWorkLocationId": null,
  "effectiveFrom": "2026-01-01",
  "effectiveTo": null,
  "active": true
}
```

`annualEntitlementDays` supports at most two decimals, is greater than 0, and is
at most 365. `accrualFrequency` is `NONE`, `MONTHLY`, `QUARTERLY`, or `YEARLY`.
Carry-forward requires `maxCarryForwardDays` when enabled, and the maximum is
cleared when disabled. `maxConsecutiveDays` is positive when present.
`applicableWorkLocationId` is optional; `null` means every work location. Only
one active policy may cover the same type, location scope, and effective range
(`409 LEAVE_POLICY_OVERLAP`), and a policy cannot be moved to another leave
type. `sandwichRuleEnabled` (default `false`) includes off-days and holidays
between the first and last working date in the leave duration and the dates
marked `ON_LEAVE` at approval. Accrual and carry-forward fields are configuration only; Phase 7 does not
run accrual, carry-forward, expiry, encashment, or loss-of-pay calculations.

### Leave Requests

| Endpoint | Permission | Notes |
|----------|------------|-------|
| `POST /api/v1/leave/requests` | `LEAVE_REQUEST_SELF_CREATE` | Apply for own leave, `201 Created` |
| `GET /api/v1/leave/requests/preview?leaveTypeId&startDate&endDate&halfDay&halfDaySide` | `LEAVE_REQUEST_SELF_CREATE` | Read-only working-day preview |
| `GET /api/v1/leave/requests?status&employeeId&leaveTypeId&from&to&page&size` | `LEAVE_REQUEST_SELF_READ`, `LEAVE_REQUEST_READ`, `LEAVE_REQUEST_READ_TEAM`, or `LEAVE_REQUEST_APPROVE` | Scope checked below |
| `GET /api/v1/leave/requests/{requestId}` | Same as list | Object-level self/team/tenant check |
| `POST /api/v1/leave/requests/{requestId}/approve` | `LEAVE_REQUEST_APPROVE` | `200 OK` |
| `POST /api/v1/leave/requests/{requestId}/reject` | `LEAVE_REQUEST_APPROVE` | `200 OK` |
| `POST /api/v1/leave/requests/{requestId}/cancel` | `LEAVE_REQUEST_SELF_CREATE` | Cancel own pending request |
| `POST /api/v1/leave/requests/{requestId}/cancel-approved` | `LEAVE_REQUEST_SELF_CREATE` or `LEAVE_REQUEST_OVERRIDE` | Cancel approved leave, refund balance, revert attendance |
| `GET /api/v1/leave/delegations` | `LEAVE_REQUEST_APPROVE` | List own/received delegations |
| `POST /api/v1/leave/delegations` | `LEAVE_REQUEST_APPROVE` | Create a date-bounded delegation, `201 Created` |
| `DELETE /api/v1/leave/delegations/{delegationId}` | `LEAVE_REQUEST_APPROVE` | Revoke own delegation |

Apply payload:

```json
{
  "leaveTypeId": "uuid",
  "startDate": "2026-03-09",
  "endDate": "2026-03-10",
  "halfDay": false,
  "halfDaySide": null,
  "reason": "Family event"
}
```

The reason is 5-2000 trimmed characters. A half-day request must use the same
start and end date with `halfDaySide` `MORNING` or `AFTERNOON`; a full-day
request must omit the side. A range with no working days returns `400
LEAVE_NO_WORKING_DAYS`, and a policy that forbids half-days returns `400
LEAVE_HALF_DAY_NOT_ALLOWED`. The request is rejected with `409
LEAVE_ATTENDANCE_CONFLICT` when attendance already has a stamp (or an approved
presence row) in the range, and with `409 LEAVE_REQUEST_OVERLAP` when it
overlaps another pending or approved request. A locked attendance period returns
`409 ATTENDANCE_PERIOD_LOCKED` before any write. A request that exceeds a
non-negative balance returns `409 LEAVE_INSUFFICIENT_BALANCE`.

Approval resolves the working dates again instead of trusting the apply-time
snapshot. If a shift assignment or holiday changed in between, the request's
`totalDays` is updated to the approval-time count, the ledger deduction uses
that value, and the approval row records the delta (D-39 extension). Approval
also re-checks that the balance can still cover that amount; if another request
was approved first and consumed the balance, the approval fails with `409
LEAVE_INSUFFICIENT_BALANCE` and rolls back without a ledger entry or
`ON_LEAVE` attendance (D-41 extension).

Preview response:

```json
{
  "leaveTypeId": "uuid",
  "startDate": "2026-03-09",
  "endDate": "2026-03-10",
  "halfDay": false,
  "halfDaySide": null,
  "totalDays": 2.00,
  "workingDates": ["2026-03-09", "2026-03-10"]
}
```

Request list scoping: a self-only reader sees own requests, `LEAVE_REQUEST_READ`
sees the whole tenant, and `LEAVE_REQUEST_READ_TEAM` sees direct and indirect
reports plus the members of the teams the caller leads (`org_teams`,
`org_team_members`; WF-ORG-002, WF-LEAVE-003). An active delegate also sees
requests in the delegator's reporting chain and led teams, and can review only
the stages where the delegator is the natural approver. When `employeeId` is supplied,
the caller must hold object access to that employee. The `status` filter accepts `PENDING`, `APPROVED`, `REJECTED`, or
`CANCELLED`. List sorting is `appliedAt DESC, createdAt DESC`. Request detail
wraps the request and its approval trail:

```json
{
  "request": {
    "leaveRequestId": "uuid",
    "employeeId": "uuid",
    "employeeCode": "POL-0001",
    "employeeName": "Asha Rao",
    "leaveTypeId": "uuid",
    "leaveTypeCode": "CL",
    "leaveTypeName": "Casual Leave",
    "paid": true,
    "startDate": "2026-03-09",
    "endDate": "2026-03-10",
    "halfDay": false,
    "halfDaySide": null,
    "totalDays": 2.00,
    "status": "PENDING",
    "reason": "Family event",
    "appliedAt": "2026-03-01T04:00:00Z",
    "reviewedBy": null,
    "reviewedAt": null,
    "reviewRemarks": null,
    "cancelledAt": null,
    "cancelledBy": null,
    "cancellationReason": null,
    "currentStageOrder": 1,
    "currentStageName": "Reporting manager approval",
    "currentApproverName": "Mira Manager",
    "canReview": false,
    "createdAt": "2026-03-01T04:00:00Z",
    "updatedAt": "2026-03-01T04:00:00Z"
  },
  "approvals": []
}
```

Optional review payload:

```json
{
  "reviewRemarks": "Approved against the team calendar"
}
```

Approval requires a `PENDING` request, an assigned manager relationship in the
reporting chain (or tenant-wide request read for HR), and `LEAVE_REQUEST_APPROVE`.
`currentStageOrder`, `currentStageName`, and `currentApproverName` describe the
open workflow stage; `canReview` tells the caller whether they may act now.
Both approve and reject require the caller to be actionable for the current
workflow stage; an assigned manager acting on a later stage receives `403
LEAVE_STAGE_NOT_ASSIGNED` (PA-08). If a request has no `workflowId` and the
leave type no longer resolves an active policy, reject fails closed with `403
LEAVE_STAGE_NOT_ASSIGNED` instead of skipping the stage check (GAP-M6-09). Only
holders of the explicit
`LEAVE_REQUEST_OVERRIDE` permission (granted to `TENANT_ADMIN` and `HR_ADMIN`)
may override any open stage (PA-09); read + approve alone is not enough. The
history row then stores `action=OVERRIDE`, and the override still counts as an
approved stage.
Self-approval returns `403 LEAVE_SELF_APPROVAL_FORBIDDEN` even for an
administrator. Final-stage `reviewRemarks` are saved on both the request and the
approval history row. In one transaction approval deducts the ledger, updates the balance,
writes `ON_LEAVE` attendance for every approved working date with a
`LEAVE_APPROVED` history row, marks the request `APPROVED`, and appends the
approval. A locked period or an existing presence stamp rolls the whole approval
back. `ON_LEAVE` rows never carry check-in or check-out stamps.

Cancellation payload:

```json
{
  "cancellationReason": "Plans changed"
}
```

Cancellation on `/cancel` is limited to the employee's own `PENDING` request;
another employee receives `403 FORBIDDEN`, and an approved or rejected request
returns `409 LEAVE_REQUEST_NOT_PENDING`. Cancellation writes an append-only
approval row but does not touch balances or attendance. Rejection records the
reviewer, timestamp, remarks, and an approval row without touching balances or
attendance.

`POST /api/v1/leave/requests/{requestId}/cancel-approved` requires an `APPROVED`
request and a `cancellationReason`. It atomically refunds the deducted days
(`REFUND` ledger entry), reverts `ON_LEAVE` attendance for the request to
`NOT_MARKED` with `LEAVE_CANCELLED` history, marks the request `CANCELLED`, and
audits `LEAVE_APPROVED_CANCELLED`. Employees can only cancel before the leave
starts; HR override can cancel past dates only when the attendance period is
open. A locked period returns `409 ATTENDANCE_PERIOD_LOCKED`, and cancelling an
already-cancelled request returns `409 LEAVE_REQUEST_NOT_APPROVED`.

Approval delegation: `POST /api/v1/leave/delegations` accepts
`{delegateEmployeeId, startDate, endDate, reason?}`. The delegate must be an
active employee with an active login holding `LEAVE_REQUEST_APPROVE`; self and
overlapping delegations are rejected. While the delegation covers the tenant
date, the delegate can act on stages the delegator would normally approve, and
the stage/final audit metadata records `delegatorEmployeeId` and
`delegateEmployeeId`. Revoking sets the delegation inactive; actions by the
previous delegate then return `403 FORBIDDEN`.

### Leave Balances and Ledger

| Endpoint | Permission | Notes |
|----------|------------|-------|
| `GET /api/v1/leave/balances?year&employeeId&leaveTypeId` | Balance read authorities | Tenant/team/self scope checked |
| `GET /api/v1/leave/balances/me?year` | `LEAVE_BALANCE_SELF_READ` | Own balances |
| `GET /api/v1/leave/balances/{leaveBalanceId}` | Balance read authorities | Object-level self/team/tenant check |
| `GET /api/v1/leave/balances/{leaveBalanceId}/ledger` | Balance read authorities | Append-only ledger, newest first |
| `POST /api/v1/leave/balances/initialize` | `LEAVE_BALANCE_INITIALIZE` | Create yearly opening balances |
| `POST /api/v1/leave/balances/{leaveBalanceId}/adjust` | `LEAVE_BALANCE_ADJUST` | Manual ledger adjustment |

Balance read authorities are `LEAVE_BALANCE_SELF_READ`, `LEAVE_BALANCE_READ`,
`LEAVE_BALANCE_READ_TEAM`, `LEAVE_BALANCE_ADJUST`, and
`LEAVE_BALANCE_INITIALIZE`. The default `year` is the current tenant year.
Initialization payload and response:

```json
{
  "year": 2026
}
```

```json
{
  "year": 2026,
  "created": 12,
  "skipped": 3
}
```

Initialization walks active employees and active leave types with an applicable
policy for the year, creates the balance and its `OPENING` ledger entry when
missing, and skips rows that already exist. It is not an accrual run. `year` is
2000-2100.

Adjustment payload:

```json
{
  "days": 2.0,
  "reason": "Carry-over correction",
  "effectiveDate": "2026-04-01"
}
```

The amount is non-zero with at most two decimals. `effectiveDate` defaults to
today and must fall in the balance year. A negative adjustment that would take
the balance below zero is rejected unless the applicable policy allows a
negative balance. Every adjustment appends an `ADJUSTMENT` ledger row, updates
`adjustedDays`, and recomputes `balanceDays` from the ledger.

Balance response:

```json
{
  "leaveBalanceId": "uuid",
  "employeeId": "uuid",
  "employeeCode": "POL-0001",
  "employeeName": "Asha Rao",
  "leaveTypeId": "uuid",
  "leaveTypeCode": "CL",
  "leaveTypeName": "Casual Leave",
  "balanceYear": 2026,
  "openingDays": 12.00,
  "accruedDays": 0.00,
  "usedDays": 2.00,
  "adjustedDays": 0.00,
  "carriedForwardDays": 0.00,
  "balanceDays": 10.00,
  "updatedAt": "2026-03-01T04:00:00Z"
}
```

Ledger entry response:

```json
{
  "leaveLedgerId": "uuid",
  "employeeId": "uuid",
  "leaveTypeId": "uuid",
  "balanceYear": 2026,
  "entryType": "DEDUCTION",
  "amountDays": -2.00,
  "referenceType": "LEAVE_REQUEST",
  "referenceId": "uuid",
  "effectiveDate": "2026-03-09",
  "notes": "Approved leave request uuid",
  "createdAt": "2026-03-01T04:00:00Z"
}
```

`entryType` is `OPENING`, `ACCRUAL`, `DEDUCTION`, `REFUND`, `ADJUSTMENT`,
`CARRY_FORWARD_IN`, `CARRY_FORWARD_OUT`, or `EXPIRY`; Phase 7 writes only
`OPENING`, `DEDUCTION`, and `ADJUSTMENT`. Deductions are negative and adjustments
carry their signed amount. The ledger and approval trail are append-only; the
database rejects `UPDATE` and `DELETE`.

### Phase 7 Permissions

| ID | Code | Assigned to |
|----|------|-------------|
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
| `...211` | `LEAVE_REQUEST_APPROVE` | Reused from Phase 2; `TENANT_ADMIN`, `HR_ADMIN`, `MANAGER` |
| V83 | `LEAVE_REQUEST_OVERRIDE` | `TENANT_ADMIN`, `HR_ADMIN` (explicit stage-override permission) |

`TENANT_ADMIN` and `HR_ADMIN` receive all 14 codes; `MANAGER` receives 8 (type
read, policy read, self create/read, team request read, approve, self balance
read, team balance read); `EMPLOYEE` receives 5 (type read, policy read, self
create/read, self balance read). The legacy Phase 2 codes
`LEAVE_POLICY_MANAGE`, `LEAVE_REQUEST_APPLY`, and `OWN_LEAVE_BALANCE_VIEW`
remain in the catalog but are not used by Phase 7 endpoints.

### Phase 7 Error Codes

| Code | HTTP | Meaning |
|------|------|---------|
| `VALIDATION_ERROR` | 400 | Invalid type, policy, request, adjustment, or date range |
| `LEAVE_NO_WORKING_DAYS` | 400 | The range contains no working days after offs and holidays |
| `LEAVE_HALF_DAY_INVALID` | 400 | A half-day request is not a single date with a side |
| `LEAVE_CROSS_YEAR_NOT_ALLOWED` | 400 | The request starts and ends in different calendar years |
| `LEAVE_HALF_DAY_NOT_ALLOWED` | 400 | The applicable policy forbids half-days |
| `LEAVE_REQUEST_WINDOW` | 400 | The request exceeds the calendar span or look-back window |
| `LEAVE_MAX_CONSECUTIVE_DAYS` | 400 | The policy maximum consecutive days was exceeded |
| `LEAVE_BALANCE_ADJUSTMENT_INVALID` | 400 | The adjustment amount is zero |
| `LEAVE_SELF_APPROVAL_FORBIDDEN` | 403 | The reviewer owns the request and self-approval is disabled |
| `LEAVE_STAGE_NOT_ASSIGNED` | 403 | The reviewer is not actionable for the current workflow stage, or no workflow stage can be resolved (fail closed, GAP-M6-09) |
| `FORBIDDEN` | 403 | Caller lacks the permission or object-level self/team/tenant access |
| `LEAVE_TYPE_CODE_DUPLICATE` | 409 | An active leave type already uses the code |
| `LEAVE_TYPE_IN_USE` | 409 | The type has active policies and cannot be deleted |
| `LEAVE_POLICY_OVERLAP` | 409 | An active policy already covers the scope and range |
| `LEAVE_POLICY_NOT_CONFIGURED` | 409 | No active policy applies to the employee, type, and date |
| `LEAVE_REQUEST_OVERLAP` | 409 | The dates overlap another pending or approved request |
| `LEAVE_REQUEST_NOT_PENDING` | 409 | The request is not pending and cannot be reviewed or cancelled |
| `LEAVE_ATTENDANCE_CONFLICT` | 409 | Attendance already exists for the requested dates |
| `LEAVE_INSUFFICIENT_BALANCE` | 409 | The balance is insufficient and negative balance is not allowed |
| `ATTENDANCE_PERIOD_LOCKED` | 409 | The request dates fall in a locked attendance period |
| `NOT_FOUND` | 404 | Leave type, policy, request, balance, employee, or location missing |

#### Naming notes

These are the delivered Phase 7 codes and supersede the earlier internal
vocabulary used while drafting the phase:

- `LEAVE_POLICY_NOT_CONFIGURED` (409) replaces the draft
  `LEAVE_POLICY_MISSING`. Missing configuration blocks the operation like a
  conflict rather than describing a malformed request, so it is a 409.
- `LEAVE_HALF_DAY_INVALID` (400) is the structural half-day check (single date
  plus `MORNING`/`AFTERNOON` side). It is distinct from
  `LEAVE_HALF_DAY_NOT_ALLOWED` (400), which means the applicable policy forbids
  half-days.
- `LEAVE_BALANCE_ADJUSTMENT_INVALID` (400) covers an adjustment amount that is
  zero or exceeds two decimal places.
- `LEAVE_REQUEST_WINDOW` (400) covers a request longer than
  `app.leave.max-request-days` or one that starts before
  `app.leave.max-lookback-days`.
- `LEAVE_CROSS_YEAR_NOT_ALLOWED` (400) is the Phase 7 recheck addition for a
  range that crosses a calendar-year boundary (D-46).

## Phase 8 Endpoints

Phase 8 adds four read-only dashboard endpoints under
`/api/v1/dashboard`. They aggregate existing Phase 4-7 data and introduce no
write path, table, migration, permission, or business rule. Every endpoint
requires a tenant access token except `/dashboard/platform`, which requires a
platform administrator token. The tenant comes from the JWT `tenant_id` claim
only; a client-supplied tenant identifier is never accepted.

Role-to-endpoint mapping is intentional (D-49). A caller without any authority
required by that endpoint receives `403 FORBIDDEN` rather than a partial
response. Inside an endpoint, only the sections the caller may read are
returned; every other section is JSON `null`. Permitted sections are always
present and use zeros or empty arrays on an empty tenant, so a `null` section
means "not permitted" and never "no data".

| Endpoint | Required authority (any of) | Notes |
|----------|-----------------------------|-------|
| `GET /api/v1/dashboard/admin` | `EMPLOYEE_READ`, `ATTENDANCE_READ`, `LEAVE_REQUEST_READ` | Tenant administration view |
| `GET /api/v1/dashboard/manager` | `EMPLOYEE_READ_TEAM`, `ATTENDANCE_TEAM_READ`, `LEAVE_REQUEST_READ_TEAM` | Team view for the caller's reporting chain |
| `GET /api/v1/dashboard/employee` | `ATTENDANCE_SELF_READ`, `LEAVE_BALANCE_SELF_READ`, `EMPLOYEE_READ_SELF` | Self-service view for the linked employee |
| `GET /api/v1/dashboard/platform` | `hasRole('PLATFORM_ADMIN')` | Tenant registry counts only; no tenant business data |

### Admin dashboard

`GET /api/v1/dashboard/admin` returns:

| Section | Fields | Gated by |
|---------|--------|----------|
| `today` | Tenant-local business date (`YYYY-MM-DD`) | Always present |
| `timezone` | Tenant IANA timezone identifier | Always present |
| `employees` | `totalEmployees`, `activeEmployees`, `inactiveEmployees`, `onNoticeEmployees`, `terminatedEmployees` | `EMPLOYEE_READ` |
| `setupProgress` | `employees`, `departments`, `designations`, `workLocations`, `leaveTypes`, `shifts` | `EMPLOYEE_READ` |
| `newJoinersThisMonth` | Count of non-deleted employees whose joining date falls in the current tenant-local month | `EMPLOYEE_READ` |
| `employeeTrend` | Twelve monthly entries (oldest first) of `month`, `totalEmployees`, `activeEmployees` | `EMPLOYEE_READ` |
| `departmentOverview` | Up to six entries of `departmentId`, `departmentName`, `employeeCount` | `EMPLOYEE_READ` |
| `attendanceToday` | `date`, `present`, `workFromHome`, `halfDays`, `absent`, `onLeave`, `weeklyOff`, `holiday`, `notMarked` | `ATTENDANCE_READ` |
| `attendanceTrend` | Seven entries of `date`, `present`, `absent`, `onLeave`, `notMarked` | `ATTENDANCE_READ` |
| `leave` | `pendingApprovals`, `approvedThisMonth`, `employeesOnLeaveToday` | `LEAVE_REQUEST_READ` |
| `leaveByType` | `leaveTypeId`, `leaveTypeCode`, `leaveTypeName`, `requests`, `days` | `LEAVE_REQUEST_READ` |
| `upcomingLeaves` | Up to five upcoming or ongoing `PENDING`/`APPROVED` requests: `leaveRequestId`, `employeeId`, `employeeName`, `leaveTypeName`, `startDate`, `endDate`, `status` | `LEAVE_REQUEST_READ` |
| `upcomingHolidays` | `holidayDate`, `holidayName`, `applicableWorkLocationId`, `applicableWorkLocationName` | `ATTENDANCE_READ` |
| `pendingRegularizations` | Count | `ATTENDANCE_REGULARIZATION_READ` |
| `pendingOvertime` | Count of pending overtime entries | `ATTENDANCE_READ` |
| `openMissingPunches` | Count of auto-detected missing punches | `ATTENDANCE_READ` |
| `probationDue` | Count of active unconfirmed employees with probation ending within 30 days | `EMPLOYEE_READ` |
| `openExits` | Count of exit processes with clearance not complete | `EMPLOYEE_READ` |
| `recentActivity` | `eventType`, `occurredAt`, `actorUserId`, `actorName`, `summary`, `referenceId`, `referenceType` | `EMPLOYEE_READ` |

`attendanceToday` reports the same status set on every dashboard: `present`,
`workFromHome`, `halfDays`, `absent`, `onLeave`, `weeklyOff`, `holiday`, and
`notMarked`. `present` counts `PRESENT` plus `WORK_FROM_HOME`; `WORK_FROM_HOME`
is also exposed as its own `workFromHome` count (a subset of `present`), and
`HALF_DAY` is reported separately as `halfDays` and is not folded into
`present`. `notMarked` is **derived from the active roster**, not from stored
`NOT_MARKED` rows (BE-001): it is the active headcount minus the sum of
`present`, `halfDays`, `absent`, `onLeave`, `weeklyOff`, and `holiday` for the
day, floored at zero. A working morning with no attendance rows therefore reads
as the full active headcount not marked, which is different from (and never
labelled) absent. The four `employees` buckets always sum to `totalEmployees`
(BE-002); `terminatedEmployees` is the remainder after `active`, `inactive`,
and `onNotice`, matched to the closed status set in README §7.3.
`upcomingHolidays` covers the next 30 tenant-local days and includes
global holidays plus holidays for the employee's applicable work locations. The
same holiday on multiple locations (or a global and location holiday on the
same date) is returned once per calendar date. `recentActivity` reads the
dedicated append-only audit log (`polar_audit.audit_events`), newest first,
capped at 20 events; actor display names are batch-loaded (D-50 delivered in
Phase 9). The actor name plus `entityType`/`entityId` are what the client uses
to render a human phrase and a link to the referenced record (DASH-012).

`today` and `timezone` are always returned so the welcome header shows the
organisation's own local date and clock, never the browser default.
`newJoinersThisMonth` counts employees that joined in the current tenant-local
month. `employeeTrend` has twelve monthly points ending in the current month;
`totalEmployees` is the cumulative count of non-deleted employees whose joining
date is on or before the month end, and `activeEmployees` is the subset of those
whose current employment status is `ACTIVE` (historical status transitions are
not stored, so the active series reflects current status by joining date).
`departmentOverview` returns up to six tenant departments ordered by employee
count, including departments with zero employees. `upcomingLeaves` returns up to
five `PENDING` or `APPROVED` requests whose end date is today or later, ordered
by start date, joined to the employee name and leave type name. All four
sections are tenant-scoped and are `null` when the caller lacks the gating
authority.

`setupProgress` is six scalar counts used only to decide whether the new-tenant
checklist is complete: employee records, non-deleted departments, non-deleted
designations, non-deleted work locations, active leave types, and non-deleted
shifts. `complete` is not a response field; the client marks each step from its
count and hides the checklist when all six are non-zero (DASH-005). `attendanceTrend` covers the seven tenant-local days
ending today, oldest first, and every day is present even when no attendance
was recorded. Its counts use the `attendanceToday` definitions, and `notMarked`
uses the same active-roster remainder, so the last point reconciles with the
headline figures (DASH-006). `leaveByType` groups approved requests whose approval timestamp falls in the
current tenant-local month, using the same window as
`leave.approvedThisMonth`; `days` is the sum of `totalDays` and `requests` is
the number of requests, so the request counts sum to `approvedThisMonth`. Both
fields use the approval month, not the leave start month, so approving a
request for leave that starts in a later month shows it immediately.

### Manager dashboard

`GET /api/v1/dashboard/manager` returns:

| Section | Fields | Gated by |
|---------|--------|----------|
| `today` | Tenant-local business date (`YYYY-MM-DD`) | Always present |
| `team` | `teamSize`, `directReports` | `EMPLOYEE_READ_TEAM` |
| `teamAttendanceToday` | `date`, `present`, `workFromHome`, `halfDays`, `absent`, `onLeave`, `weeklyOff`, `holiday`, `notMarked` | `ATTENDANCE_TEAM_READ` |
| `pendingTeamApprovals` | `leaveRequests` (`number` or `null`), `regularizations` (`number` or `null`) | `LEAVE_REQUEST_READ_TEAM` / `ATTENDANCE_REGULARIZATION_READ`, each independently |
| `teamLeaveCalendar` | `employeeId`, `employeeCode`, `employeeName`, `leaveTypeCode`, `leaveTypeName`, `startDate`, `endDate`, `halfDay` | `LEAVE_REQUEST_READ_TEAM` |

`today` is always returned, even when every section is `null`, so the client
never derives "today" from the browser clock. This is what keeps the 14-day
leave calendar correctly dated for a manager who has `LEAVE_REQUEST_READ_TEAM`
but not `ATTENDANCE_TEAM_READ` (DASH-007). Team membership is resolved with one
recursive CTE (depth cap 50) from the caller's linked employee. The caller is excluded from `team`; `directReports`
counts only depth 1 and `teamSize` counts the whole chain. A user with team
permissions but no linked employee receives `404` with
`{"canLink": false, "correlationId": "<request id>"}`. A
caller with no team scope returns a permitted but empty team rather than a
failure. `teamAttendanceToday` uses exactly the same status set and definition
as the admin `attendanceToday`: `present` counts `PRESENT` plus `WORK_FROM_HOME`,
`workFromHome` is a separate subset, `HALF_DAY` is reported only as `halfDays`,
and `absent`, `onLeave`, `weeklyOff`, `holiday`, and `notMarked` are their own
counts. The same roster therefore produces the same present/work-from-home/
half-day split on both dashboards. Each `pendingTeamApprovals` sub-field is
`null` on its own when the caller may not read that section (API-003): a
manager with `LEAVE_REQUEST_READ_TEAM` but without
`ATTENDANCE_REGULARIZATION_READ` receives a numeric `leaveRequests` and a `null`
`regularizations`, never a zero.

### Employee dashboard

`GET /api/v1/dashboard/employee` returns:

| Section | Fields | Gated by |
|---------|--------|----------|
| `profile` | `employeeId`, `employeeCode`, `fullName`, `designationName`, `departmentName`, `workLocationName`, `employmentStatus`, `dateOfJoining`, `reportingManagerName` | `EMPLOYEE_READ_SELF` |
| `todayShift` | `shiftId`, `shiftCode`, `shiftName`, `startTime`, `endTime`, `isOvernight`, `endsAtLocal`, `endsAtNextDay` | `SHIFT_SELF_READ` |
| `todayAttendance` | `attendanceId`, `attendanceDate`, `status`, `checkInAt`, `checkOutAt`, `workedMinutes`, `canCheckIn`, `canCheckOut` | `ATTENDANCE_SELF_READ` |
| `monthAttendance` | `year`, `month`, `presentDays`, `halfDays`, `absentDays`, `onLeaveDays`, `weeklyOffDays`, `holidayDays`, `notMarkedDays`, `totalWorkedMinutes`, `lateDays`, `earlyDepartures` | `ATTENDANCE_SELF_READ` |
| `leaveBalances` | `leaveTypeId`, `leaveTypeCode`, `leaveTypeName`, `balanceDays`, `usedDays`, `annualEntitlementDays` | `LEAVE_BALANCE_SELF_READ` |
| `pendingLeaveRequests` | Count | `LEAVE_REQUEST_SELF_READ` or `LEAVE_REQUEST_SELF_CREATE` |
| `recentLeaveRequests` | `leaveRequestId`, `leaveTypeCode`, `startDate`, `endDate`, `totalDays`, `status`, `appliedAt` | `LEAVE_REQUEST_SELF_READ` or `LEAVE_REQUEST_SELF_CREATE` |

Self-service identity maps the authenticated email to
`emp_employees.official_email` (D-25). When no employee is linked, the endpoint
returns `404` with `{"canLink": false, "correlationId": "<request id>"}` so the
UI can offer linking instead of a
generic error. `todayShift` returns the shift assignment active at the current
instant, not merely the assignment whose effective range covers today's calendar
date. If the current instant is inside yesterday's overnight shift, that shift
is returned with `endsAtLocal` on today's date and `endsAtNextDay=true`; after
the overnight shift ends, today's assignment is returned (D-53). Today's
attendance reuses the attendance module's tenant-local
date derivation and status rules (D-51); `monthAttendance.presentDays` includes
`WORK_FROM_HOME`, and no per-employee loop is used. Check-in and check-out stay
on the existing attendance endpoints; the dashboard only reports
`canCheckIn`/`canCheckOut` and the UI still sends `POST /attendance/check-in` and
`POST /attendance/check-out`.

### Platform dashboard

`GET /api/v1/dashboard/platform` returns:

| Section | Fields |
|---------|--------|
| `tenants` | `totalTenants`, `activeTenants`, `suspendedTenants`, `inactiveTenants` |
| `recentTenants` | `tenantId`, `slug`, `displayName`, `status`, `createdAt` |
| `suspendedTenants` | `tenantId`, `slug`, `displayName`, `status`, `createdAt` (newest first, max 5) |

This is a tenant registry overview only (D-52). It returns no employee,
attendance, leave, or other tenant business data. Tenant counts follow the
Phase 3 status mapping: `1` active, `2` suspended, everything else inactive.
`inactiveTenants` is computed as `totalTenants - activeTenants -
suspendedTenants`, so the four counters always reconcile even if a new status
value is introduced (DB-001). `suspendedTenants` lists up to five tenants with
status `2` for the operator action panel (DASH-009). It deliberately does not
reuse the active-only lookup, because a suspended tenant has `is_active=false`
by design. The client links a row to the registry at
`/dashboard/platform/tenants?tenant=<slug>`, which filters the registry view.

### Phase 8 Errors

| Code | HTTP | Meaning |
|------|------|---------|
| `FORBIDDEN` | 403 | Caller lacks every authority required by the endpoint, or the endpoint does not match the caller's role scope |
| _(no error code)_ | 404 | The caller has no linked employee profile; body is `{"canLink": false, "correlationId": "<request id>"}` instead of the standard error shape |
| `UNAUTHORIZED` | 401 | Missing, expired, or invalid access token |

Phase 8 adds no permission seeds. It reuses `EMPLOYEE_READ`,
`EMPLOYEE_READ_SELF`, `EMPLOYEE_READ_TEAM`, `ATTENDANCE_READ`,
`ATTENDANCE_TEAM_READ`, `ATTENDANCE_SELF_READ`,
`ATTENDANCE_REGULARIZATION_READ`, `LEAVE_REQUEST_READ`,
`LEAVE_REQUEST_READ_TEAM`, `LEAVE_REQUEST_SELF_READ`,
`LEAVE_REQUEST_SELF_CREATE`, `LEAVE_BALANCE_SELF_READ`, and
`SHIFT_SELF_READ`.

## README §16 Deviations (DOC-004)

`README.md` §16 is the original API contract proposal and is not edited (it is
the PRD). `API_DESIGN.md` and `docs/audit/openapi.json` are the implemented
contract. The tables below account for every path proposed in README §16. Where
a path differs, the implemented path is authoritative.

### Paths implemented as proposed

| README §16 path | Implemented |
|---|---|
| `POST /api/v1/auth/register` | `POST /api/v1/auth/register` |
| `POST /api/v1/auth/login` | `POST /api/v1/auth/login` |
| `POST /api/v1/auth/refresh` | `POST /api/v1/auth/refresh` |
| `POST /api/v1/auth/logout` | `POST /api/v1/auth/logout` |
| `POST /api/v1/auth/verify-email` | `POST /api/v1/auth/verify-email` |
| `POST /api/v1/auth/forgot-password` | `POST /api/v1/auth/forgot-password` |
| `POST /api/v1/auth/reset-password` | `POST /api/v1/auth/reset-password` |
| `GET /api/v1/employees` | `GET /api/v1/employees` |
| `POST /api/v1/employees` | `POST /api/v1/employees` |
| `POST /api/v1/attendance/check-in` | `POST /api/v1/attendance/check-in` |
| `POST /api/v1/attendance/check-out` | `POST /api/v1/attendance/check-out` |
| `GET /api/v1/attendance/me` | `GET /api/v1/attendance/me` |
| `GET /api/v1/attendance` | `GET /api/v1/attendance` |
| `POST /api/v1/attendance/regularization` | `POST /api/v1/attendance/regularization` |
| `GET /api/v1/attendance/summary` | `GET /api/v1/attendance/summary` |
| `GET /api/v1/leave/types` | `GET /api/v1/leave/types` |
| `POST /api/v1/leave/requests` | `POST /api/v1/leave/requests` |
| `GET /api/v1/leave/requests` | `GET /api/v1/leave/requests` |
| `GET /api/v1/leave/balances` | `GET /api/v1/leave/balances` |
| `GET /api/v1/shifts` | `GET /api/v1/shifts` |
| `POST /api/v1/shifts` | `POST /api/v1/shifts` |

### Deviating paths

| README §16 proposal | Implemented | Reason |
|---|---|---|
| `GET/PUT /api/v1/tenant/profile` | `GET/PUT /api/v1/org/profile` | Organisation data moved to its own module in Phase 4; `tenant` is the platform registry, not the tenant's own profile. |
| `GET/PUT /api/v1/tenant/settings` | Not implemented; represented by `GET/PUT /api/v1/org/profile` plus module settings endpoints (for example `/api/v1/attendance/policies/current`, `/api/v1/leave/policies`, retention and breach-register settings) | There is no single generic tenant-settings document; each setting is owned and validated by its module. |
| `GET/POST /api/v1/departments` | `GET/POST /api/v1/org/departments` | All organisation master data is namespaced under `/org`. |
| `GET/POST /api/v1/designations` | `GET/POST /api/v1/org/designations` | Same namespacing rule. |
| `GET/POST /api/v1/branches` | `GET/POST /api/v1/org/branches` | Same namespacing rule. |
| `GET /api/v1/employees/{id}` | `GET /api/v1/employees/{employeeId}` | Consistent path-variable naming. |
| `PUT /api/v1/employees/{id}` | `PUT /api/v1/employees/{employeeId}` | Consistent path-variable naming. |
| `PATCH /api/v1/employees/{id}/status` | `PATCH /api/v1/employees/{employeeId}/status` | Status is a partial update; the parameter is named for the resource. |
| `POST /api/v1/leave/requests/{id}/approve` | `POST /api/v1/leave/requests/{requestId}/approve` | Consistent path-variable naming. |
| `POST /api/v1/leave/requests/{id}/reject` | `POST /api/v1/leave/requests/{requestId}/reject` | Consistent path-variable naming. |
| `POST /api/v1/leave/requests/{id}/cancel` | `POST /api/v1/leave/requests/{requestId}/cancel` | Consistent path-variable naming. |
| `PUT /api/v1/shifts/{id}` | `PUT /api/v1/shifts/{shiftId}` | Consistent path-variable naming. |
| `POST /api/v1/shifts/assignments` | `POST /api/v1/employees/{employeeId}/shift-assignments` | Shift assignment is an employee-owned resource; list via `GET /api/v1/employees/{employeeId}/shift-assignments` or `GET /api/v1/employees/{employeeId}/shift-assignments/current`. Per-shift reads use `GET /api/v1/shifts/{shiftId}/assignments`. |
| `GET /api/v1/shifts/assignments` | `GET /api/v1/employees/{employeeId}/shift-assignments` (employee-scoped) or `GET /api/v1/shifts/{shiftId}/assignments` (shift-scoped) | Same resource moved under its owning resource; no tenant-wide assignment collection exists. |

No other README §16 path is used by the frontend or implemented by a
controller. Permissions, DTO fields, and error codes follow the tables in this
document. `scripts/check-openapi-contract.sh` regenerates the OpenAPI snapshot;
review this table whenever a README §16 path or controller mapping changes.

## Error Response

Errors handled by the backend use this shape:

```json
{
  "code": "ERROR_CODE",
  "message": "Human-readable error message",
  "correlationId": "unique-request-id"
}
```

Common codes include `VALIDATION_ERROR`, `MALFORMED_REQUEST`,
`DATA_INTEGRITY_VIOLATION`, and `INTERNAL_ERROR`.

## Phase 2 Scope (Historical)

Phase 2 delivered only the public tenant registration endpoint
(`POST /api/v1/auth/register`) alongside the Phase 1 health and actuator
endpoints. No authentication, employee, attendance, leave, shift, or other
business endpoints existed in Phase 2. Phase 3 supersedes the authentication
restriction with the endpoints documented above. Phase 4 adds the organization
and core-HR endpoints documented above, Phase 5 adds the shift endpoints, Phase
6 adds the attendance, regularization, policy, holiday, and period-lock
endpoints documented above, and Phase 7 adds the leave type, policy, request,
balance, ledger, and approval endpoints documented above. Phase 7 requests are
single-calendar-year only (D-46).

## Phase 9 Endpoints

Phase 9 adds audit reads, employee account provisioning, onboarding, and the
manual scheduler trigger. All business paths remain under `/api/v1`; the
tenant always comes from the JWT `tenant_id` claim, never from a request body,
query parameter, or header.

### Audit Log (Tenant)

**GET** `/api/v1/audit/events`

Requires `AUDIT_LOG_READ` (`TENANT_ADMIN`, `HR_ADMIN`). Returns the caller's
tenant events newest first. The query is tenant-filtered explicitly and also
runs inside a tenant transaction so forced RLS applies to `polar_audit.audit_events`.

Query parameters (all optional):

| Parameter | Type | Meaning |
|-----------|------|---------|
| `action` | string | Exact audit action, for example `LEAVE_APPROVED` |
| `entityType` | string | Exact entity type, for example `EMPLOYEE` |
| `entityId` | UUID | Entity identifier |
| `from` | ISO-8601 instant | `occurredAt >= from` |
| `to` | ISO-8601 instant | `occurredAt <= to` |
| `page` | int, default 0 | Zero-based page |
| `size` | int, default 20, max 100 | Page size |

Response `200 OK`:

```json
{
  "content": [
    {
      "auditId": "b1f6c0f0-5d38-4a2b-9f7a-1a4f2f6c7d10",
      "tenantId": "11111111-1111-1111-1111-111111111111",
      "actorUserId": "22222222-2222-2222-2222-222222222222",
      "actorType": "USER",
      "action": "EMPLOYEE_CREATED",
      "entityType": "EMPLOYEE",
      "entityId": "33333333-3333-3333-3333-333333333333",
      "requestId": "5d2b0f5e-4c7a-4f4b-9a6e-2f1d7c8b9e01",
      "ipAddress": "203.0.113.10",
      "userAgent": "Mozilla/5.0",
      "safeMetadata": { "employeeCode": "POL-0001" },
      "occurredAt": "2026-12-06T09:00:00Z"
    }
  ],
  "page": 0,
  "size": 20,
  "totalElements": 1,
  "totalPages": 1
}
```

`safeMetadata` never contains passwords, tokens, email addresses, phone
numbers, postal addresses, dates of birth, salary, Aadhaar, or PAN. Callers pass
only the smallest useful snapshot, and the audit service filters forbidden
keys as a second line of defence. The table is append-only: no update or delete
endpoint exists.

**GET** `/api/v1/audit/events/export`

Requires `AUDIT_LOG_READ`. Returns the same filtered tenant feed as a UTF-8 CSV
attachment (`auditId,occurredAt,actorType,actorUserId,actorName,action,entityType,entityId,requestId,safeMetadata`). It accepts the same `action`, `entityType`, `entityId`, `from`, and `to` filters and caps the export at 5,000 newest rows.

### Platform Audit

**GET** `/api/v1/platform/audit/events`

Requires `hasRole('PLATFORM_ADMIN')`. Returns only events with
`tenantId = null`; tenant events are never visible through this endpoint.
Filters are `from`, `to`, `page`, and `size`; the response shape is the same.

### Employee Account Provisioning

**POST** `/api/v1/employees/{employeeId}/provision-user`

Requires `EMPLOYEE_PROVISION_USER` (`TENANT_ADMIN`, `HR_ADMIN`). Creates a
tenant user for the employee's official email, assigns the `EMPLOYEE` role,
links `emp_employees.tenant_user_id`, and writes `EMPLOYEE_USER_PROVISIONED` in
the same tenant transaction. The generated placeholder password is random and
never returned; the employee receives an onboarding link after commit.

Response `201 Created`:

```json
{
  "tenantUserId": "44444444-4444-4444-4444-444444444444",
  "email": "asha@acme.example",
  "onboardingEmailSent": true
}
```

Conflicts: `409 EMPLOYEE_ALREADY_PROVISIONED` when the employee is already
linked, `409 USER_EMAIL_TAKEN` when another active tenant user already owns the
email.

**POST** `/api/v1/employees/{employeeId}/deprovision-user`

Requires `EMPLOYEE_PROVISION_USER`. Soft-deletes the linked tenant user,
revokes all refresh tokens, clears the link, and writes
`EMPLOYEE_USER_DEPROVISIONED` in one tenant transaction. Returns
`204 No Content`; `409 EMPLOYEE_NOT_PROVISIONED` when no account is linked.

`GET /api/v1/employees/{employeeId}` now includes `tenantUserId` (nullable) and
`provisioned` (boolean), `probationEndDate` (nullable) and `confirmationDate`
(nullable). Employee create/update derive `probationEndDate` from the joining
date and the employment type probation months when the employee is not yet
confirmed; the probation review action stores `confirmationDate`. Creating an
employee does not create a login: the
employee cannot sign in until an authorized HR user chooses **Provision user**
on the employee detail page. The User account panel states this directly
(`No login account. Provision one when the employee should use self-service.`)
and shows the provisioning action to `EMPLOYEE_PROVISION_USER` holders (WF-EMP-007).

### Employee Onboarding

**POST** `/api/v1/auth/onboarding`

Public. Completes first-login setup using the onboarding token from the
provisioning email. The token is a one-time email-verification token; success
sets the chosen password, marks the email verified, and revokes existing
refresh tokens.

```json
{
  "token": "raw-onboarding-token",
  "newPassword": "FreshPass#2026"
}
```

Returns `204 No Content`. Invalid, expired, or already-used tokens return
`400 INVALID_TOKEN`. Password rules match registration/reset: 12-72
characters with at least one letter, one digit, and one symbol.

### Scheduler Operations

**GET** `/api/v1/scheduler/jobs`

Requires `SCHEDULER_JOB_RUN`. Returns one row for each supported job with a description, its cron
`schedule`, and the caller tenant's most recent run (or `lastRun: null` if it
has never run):

```json
[
  {
    "jobName": "AUTO_ABSENT_MARKER",
    "description": "Marks overdue unmarked working days absent.",
    "schedule": "0 15 2 * * *",
    "lastRun": {
      "jobRunId": "22222222-2222-2222-2222-222222222222",
      "startedAt": "2026-12-08T02:15:00Z",
      "finishedAt": "2026-12-08T02:15:01Z",
      "status": "COMPLETED",
      "processedCount": 14,
      "errorMessage": null
    }
  },
  { "jobName": "LEAVE_ACCRUAL", "lastRun": null },
  { "jobName": "AUDIT_RETENTION", "lastRun": null },
  { "jobName": "LEAVE_CARRY_FORWARD", "lastRun": null },
  { "jobName": "OVERTIME_CALCULATION", "lastRun": null },
  { "jobName": "MISSING_PUNCH_DETECTION", "lastRun": null },
  { "jobName": "NOTIFICATION_RETRY", "lastRun": null }
]
```

The Operations page (`/dashboard/operations`) renders this read model and posts
to the manual trigger below.

**POST** `/api/v1/scheduler/jobs/{jobName}/run`

Requires `SCHEDULER_JOB_RUN` (`TENANT_ADMIN`, `HR_ADMIN`) for non-destructive
jobs. The destructive `AUDIT_RETENTION` job requires the separate
`AUDIT_RETENTION_RUN` permission (V98, granted to `TENANT_ADMIN` only); a caller
with only `SCHEDULER_JOB_RUN` receives `403 FORBIDDEN` (GAP-M10-08). Supported
names are `AUTO_ABSENT_MARKER`, `LEAVE_ACCRUAL`, `AUDIT_RETENTION`,
`LEAVE_CARRY_FORWARD`, `OVERTIME_CALCULATION` and `MISSING_PUNCH_DETECTION`.
Runs only for the caller's tenant. `AUDIT_RETENTION` deletes that tenant's audit events older
than `AUDIT_RETENTION_DAYS` (GAP-012) and audits the purge as
`AUDIT_RETENTION_PURGE`. The
controller creates the `sys_job_runs` row with status `RUNNING` and writes
`SCHEDULER_JOB_TRIGGERED` in the same transaction (DB-004); both carry the same
`jobRunId`, so an attempt abandoned before dispatch remains visible as
`RUNNING`. The runner then executes against that row and completes it. A
second trigger (or scheduled dispatch) for the same tenant and job while a
`RUNNING` row exists is rejected with `409 JOB_ALREADY_RUNNING` (manual trigger)
or skipped with status `SKIPPED` and `errorMessage = JOB_ALREADY_RUNNING`
(scheduled path); a partial unique index on `(tenant_id, job_name) WHERE status
= 'RUNNING'` also enforces this (V89, WF-SCHED-002). Response
`200 OK`:

```json
{
  "tenantId": "11111111-1111-1111-1111-111111111111",
  "jobName": "AUTO_ABSENT_MARKER",
  "status": "COMPLETED",
  "processedCount": 14,
  "errorMessage": null
}
```

A failing job is recorded as `FAILED` with a bounded `errorMessage`; it does
not roll back other tenants or the run row. Cron dispatch stays disabled until
`SCHEDULER_ENABLED=true` is set by an operator after backup verification.
## Phase 11 Endpoints

Phase 11 introduces the platform-owned global masters (`polar_sys`), the
subscription catalog, and tenant subscriptions and usage meters. All masters are
readable by tenant users through the same URLs the platform console uses;
writes are always restricted to `PLATFORM_ADMIN`.

### Global masters

| Method | Path | Permission |
|--------|------|------------|
| GET | `/api/v1/platform/countries` | `PLATFORM_ADMIN` or `ORG_PROFILE_READ` |
| POST | `/api/v1/platform/countries` | `PLATFORM_ADMIN` |
| PUT | `/api/v1/platform/countries/{countryId}` | `PLATFORM_ADMIN` |
| GET | `/api/v1/platform/states?countryCode=IN` | `PLATFORM_ADMIN` or `ORG_PROFILE_READ` |
| POST | `/api/v1/platform/states` | `PLATFORM_ADMIN` |
| PUT | `/api/v1/platform/states/{stateId}` | `PLATFORM_ADMIN` |
| GET | `/api/v1/platform/cities?stateId=` | `PLATFORM_ADMIN` or `ORG_PROFILE_READ` |
| POST | `/api/v1/platform/cities` | `PLATFORM_ADMIN` |
| PUT | `/api/v1/platform/cities/{cityId}` | `PLATFORM_ADMIN` |
| GET | `/api/v1/platform/currencies` | `PLATFORM_ADMIN` or `ORG_PROFILE_READ` |
| GET | `/api/v1/platform/timezones` | `PLATFORM_ADMIN` or `ORG_PROFILE_READ` |
| GET | `/api/v1/platform/date-formats` | `PLATFORM_ADMIN` or `ORG_PROFILE_READ` |
| GET | `/api/v1/platform/employment-types` | `PLATFORM_ADMIN` or `ORG_EMPLOYMENT_TYPE_READ` |
| POST/PUT | `/api/v1/platform/employment-types[/{id}]` | `PLATFORM_ADMIN` |
| GET | `/api/v1/platform/genders` | `PLATFORM_ADMIN` or `EMPLOYEE_READ` |
| POST/PUT | `/api/v1/platform/genders[/{id}]` | `PLATFORM_ADMIN` |
| GET | `/api/v1/platform/marital-statuses` | `PLATFORM_ADMIN` or `EMPLOYEE_READ` |
| POST/PUT | `/api/v1/platform/marital-statuses[/{id}]` | `PLATFORM_ADMIN` |
| GET | `/api/v1/platform/leave-categories` | `PLATFORM_ADMIN` or `LEAVE_POLICY_READ` |
| POST/PUT | `/api/v1/platform/leave-categories[/{id}]` | `PLATFORM_ADMIN` |
| GET | `/api/v1/platform/punch-types` | `PLATFORM_ADMIN` or `ATTENDANCE_POLICY_READ` |
| POST/PUT | `/api/v1/platform/punch-types[/{id}]` | `PLATFORM_ADMIN` |
| GET | `/api/v1/platform/attendance-statuses` | `PLATFORM_ADMIN` or `ATTENDANCE_POLICY_READ` |

**GET** `/api/v1/platform/countries?q=&page=0&size=50`

Paginated and searchable by name. `size` is capped at 300 so a tenant form can
request the full list in one call. Response `200 OK`:

```json
{
  "content": [
    {
      "countryId": "3f0c8c1a-0d9a-4ab1-9c22-4f9b7d3f9a11",
      "isoCode": "IN",
      "iso3Code": "IND",
      "name": "India",
      "isDefault": true,
      "active": true
    }
  ],
  "page": 0,
  "size": 50,
  "totalElements": 249,
  "totalPages": 5
}
```

**POST** `/api/v1/platform/countries`

```json
{ "isoCode": "IN", "iso3Code": "IND", "name": "India", "isDefault": true }
```

Validated against `^[A-Za-z]{2}$` and `^[A-Za-z]{3}$`. A duplicate ISO code is
`409 CONFLICT` with code `COUNTRY_ALREADY_EXISTS`. Setting `isDefault` clears
the previous default in the same transaction. A tenant administrator receives
`403 FORBIDDEN`.

**GET** `/api/v1/platform/states?countryCode=IN`

Returns states and union territories for one country. Response `200 OK`:

```json
[
  {
    "stateId": "0f0e6d34-2c1a-4acb-b1e5-1a2b3c4d5e6f",
    "countryId": "3f0c8c1a-0d9a-4ab1-9c22-4f9b7d3f9a11",
    "countryCode": "IN",
    "code": "TS",
    "name": "Telangana",
    "stateType": "STATE",
    "active": true
  }
]
```

**POST** `/api/v1/platform/states` takes `countryCode`, `code`, `name` and an
optional `stateType` (`STATE` or `UNION_TERRITORY`).

**GET** `/api/v1/platform/cities?stateId=` returns cities for one state.
**POST** `/api/v1/platform/cities` takes `stateId`, `name` and an optional
`pinCode` matching `^[1-9][0-9]{5}$`.

**PUT** `/api/v1/platform/cities/{cityId}` takes the same body and edits the
name and PIN code. The shared request shape requires `stateId`, but a city keeps
its stored parent: moving a city between states is not supported. A rename that
collides with another city in the same state returns `409 CITY_ALREADY_EXISTS`.
Reads and writes share the same tables, so tenants see an edit on their next
reference call without any cache invalidation step.

The coded masters (`employment-types`, `genders`, `marital-statuses`,
`leave-categories`, `punch-types`, `attendance-statuses`) share one payload:

```json
{ "id": "…", "code": "PERMANENT", "name": "Permanent", "description": "…", "active": true }
```

`POST` accepts `{ "code", "name", "description" }`; `PUT` additionally accepts
`active`. `leave-categories` also accepts `paid` and `statutory`. Duplicate codes
return `409 CONFLICT` with `CODE_ALREADY_EXISTS`.

### Subscription catalog (PLATFORM_ADMIN)

| Method | Path | Description |
|--------|------|-------------|
| GET | `/api/v1/platform/subscription-plans` | Plans with their feature limit matrix |
| GET | `/api/v1/platform/subscription-plans/{planId}` | One plan |
| POST | `/api/v1/platform/subscription-plans` | Create plan + limits |
| PUT | `/api/v1/platform/subscription-plans/{planId}` | Update plan + limits |
| GET | `/api/v1/platform/features` | Feature catalog |
| POST/PUT | `/api/v1/platform/features[/{featureId}]` | Create/update feature |
| GET | `/api/v1/platform/dashboard/billing` | Tenant counts, MRR and plan distribution |

`GET /api/v1/platform/dashboard/billing` reads every tenant's live subscription
in one cross-tenant query. Subscriptions force RLS, so the platform transaction
sets `app.is_platform_admin` and two SELECT-only policies (V40.1) admit the rows;
the setting is transaction-local and never applies to tenant traffic. The
response is `{ generatedAt, tenantCount, trialCount, activeCount, pastDueCount,
mrr, currency, distribution }`.

A plan limit of `null` means unlimited for that feature. Request shape:

```json
{
  "code": "STARTER",
  "name": "Starter",
  "monthlyPrice": 1499,
  "annualPrice": 14990,
  "currencyCode": "INR",
  "trialDays": 14,
  "publicPlan": true,
  "sortOrder": 20,
  "active": true,
  "featureLimits": { "MAX_EMPLOYEES": 100, "API_ACCESS": 0, "MAX_BRANCHES": null }
}
```

`featureLimits` is upserted per feature code inside the same transaction;
unknown codes return `400 VALIDATION_ERROR`.

### Workflow and notification templates (PLATFORM_ADMIN)

| Method | Path |
|--------|------|
| GET/POST | `/api/v1/platform/workflow-templates` |
| PUT | `/api/v1/platform/workflow-templates/{templateId}` |
| GET/POST | `/api/v1/platform/notification-templates` |
| PUT | `/api/v1/platform/notification-templates/{templateId}` |

A workflow template request carries its ordered steps:

```json
{
  "templateCode": "LEAVE_APPROVAL_MULTI_STAGE",
  "name": "Multi-stage leave approval",
  "entityType": "LEAVE_REQUEST",
  "version": 1,
  "description": "Manager then HR",
  "defaultTemplate": false,
  "active": true,
  "steps": [
    {
      "stepOrder": 1,
      "stepName": "Reporting manager approval",
      "approverType": "MANAGER",
      "approverResolverConfig": {},
      "mandatory": true,
      "escalationHours": 48
    }
  ]
}
```

`PUT` replaces the template's steps when `steps` is present. Notification
templates use Handlebars placeholders in `subjectTemplate` and `bodyTemplate`.

### Tenant subscription and usage

| Method | Path | Permission |
|--------|------|------------|
| GET | `/api/v1/platform/tenants/{tenantId}/subscription` | `PLATFORM_ADMIN` |
| POST | `/api/v1/platform/tenants/{tenantId}/subscription` | `PLATFORM_ADMIN` |
| GET | `/api/v1/platform/tenants/{tenantId}/usage` | `PLATFORM_ADMIN` |
| GET | `/api/v1/tenant/subscription` | `TENANT_SETTINGS_MANAGE` |
| GET | `/api/v1/tenant/usage` | `TENANT_SETTINGS_MANAGE` |

The tenant endpoints resolve the tenant from the JWT only. Response `200 OK` for
`GET /api/v1/tenant/subscription`:

```json
{
  "subscriptionId": "9a7c4f2e-1b2c-4d3e-8f90-0a1b2c3d4e5f",
  "tenantId": "11111111-1111-1111-1111-111111111111",
  "planCode": "FREE",
  "planName": "Free",
  "status": "TRIAL",
  "currentPeriodStart": "2026-12-09",
  "currentPeriodEnd": "2026-12-23",
  "trialEndsAt": "2026-12-23T00:00:00Z",
  "trialDaysRemaining": 14,
  "usage": [
    {
      "featureCode": "MAX_EMPLOYEES",
      "name": "Maximum employees",
      "currentValue": 3,
      "limitValue": 25,
      "remaining": 22,
      "unlimited": false,
      "periodStart": "2026-12-01",
      "periodEnd": "2026-12-31"
    }
  ]
}
```

`MAX_EMPLOYEES` and `MAX_BRANCHES` are refreshed from live row counts on every
read; other meters report their stored current value from
`tenant_feature_usage`. These two limits are enforced on create: creating an
employee or branch beyond the plan limit returns `409 PLAN_LIMIT_REACHED`. An
unlimited plan (`unlimited: true`, `limitValue: null`) is never blocked. Other
meters remain informational.

`POST /api/v1/platform/tenants/{tenantId}/subscription` assigns or changes a
plan (`planCode`, optional `status`, `periodStart`, `periodDays`, `resetUsage`)
and re-syncs the tenant's meters.

### Phase 11 errors

| Status | Code | Cause |
|--------|------|-------|
| 403 | `FORBIDDEN` | A tenant user attempted a platform write, or a platform admin called a tenant-scoped endpoint |
| 404 | `SUBSCRIPTION_NOT_FOUND` | The tenant has no live subscription |
| 409 | `COUNTRY_ALREADY_EXISTS`, `STATE_ALREADY_EXISTS`, `CITY_ALREADY_EXISTS`, `CODE_ALREADY_EXISTS`, `PLAN_ALREADY_EXISTS`, `FEATURE_ALREADY_EXISTS`, `WORKFLOW_TEMPLATE_ALREADY_EXISTS` | Duplicate master or catalog key |
| 400 | `VALIDATION_ERROR` | Unknown country/state/plan/feature code, or a malformed ISO code |

## Phase 12 Endpoints

Phase 12 adds the organization-depth resources and the employee 360° subresources.
All tenant routes are prefixed with `/api/v1`, require a bearer token, and are
tenant-scoped by RLS. A resource in another tenant always resolves to `404 NOT_FOUND`.

### Organization depth

| Method | Path | Permission | Notes |
| --- | --- | --- | --- |
| GET | `/org/divisions` | `ORG_DIVISION_READ` | Paged; `q`, `page`, `size` |
| POST | `/org/divisions` | `ORG_DIVISION_WRITE` | `409 CODE_ALREADY_EXISTS` on duplicate code |
| GET | `/org/divisions/{divisionId}` | `ORG_DIVISION_READ` | |
| PUT | `/org/divisions/{divisionId}` | `ORG_DIVISION_WRITE` | |
| PATCH | `/org/divisions/{divisionId}/status` | `ORG_DIVISION_WRITE` | `ACTIVE` / `INACTIVE` |
| DELETE | `/org/divisions/{divisionId}` | `ORG_DIVISION_WRITE` | Soft delete |
| GET | `/org/teams` | `ORG_TEAM_READ` | Paged; `q`, `divisionId`, `departmentId` |
| POST | `/org/teams` | `ORG_TEAM_WRITE` | Parent team must be in the tenant; a supplied lead is added as a `LEAD` member in the same transaction (PA-12) |
| PUT | `/org/teams/{teamId}` | `ORG_TEAM_WRITE` | A supplied lead is added or kept as a `LEAD` member in the same transaction (PA-12) |
| PATCH | `/org/teams/{teamId}/status` | `ORG_TEAM_WRITE` | |
| DELETE | `/org/teams/{teamId}` | `ORG_TEAM_WRITE` | |
| GET | `/org/teams/{teamId}/members` | `ORG_TEAM_READ` | Active memberships |
| POST | `/org/teams/{teamId}/members` | `ORG_TEAM_WRITE` | `employeeId`, `role` (`LEAD`/`MEMBER`) |
| DELETE | `/org/teams/{teamId}/members/{teamMemberId}` | `ORG_TEAM_WRITE` | Ends the membership |
| GET | `/org/job-grades` | `ORG_JOB_GRADE_READ` | Paged; `q` |
| POST/PUT | `/org/job-grades`, `/org/job-grades/{id}` | `ORG_JOB_GRADE_WRITE` | `level` 1–20; optional salary band |
| PATCH/DELETE | `/org/job-grades/{id}/status`, `/org/job-grades/{id}` | `ORG_JOB_GRADE_WRITE` | |
| GET | `/org/cost-centers` | `ORG_COST_CENTER_READ` | Paged; `q` |
| POST/PUT | `/org/cost-centers`, `/org/cost-centers/{id}` | `ORG_COST_CENTER_WRITE` | Parent must not create a cycle |
| PATCH/DELETE | `/org/cost-centers/{id}/status`, `/org/cost-centers/{id}` | `ORG_COST_CENTER_WRITE` | |
| GET | `/org/positions` | `ORG_POSITION_READ` | Paged; `q`, `status`, `departmentId` |
| POST | `/org/positions` | `ORG_POSITION_WRITE` | Must be created `OPEN` or `ON_HOLD` |
| PUT | `/org/positions/{id}` | `ORG_POSITION_WRITE` | `FILLED` requires an incumbent |
| PUT | `/org/positions/{id}/incumbent` | `ORG_POSITION_WRITE` | `{ "employeeId": "…" }`; `null` vacates |
| DELETE | `/org/positions/{id}` | `ORG_POSITION_WRITE` | Vacate a filled position first |
| GET | `/org/chart` | `ORG_CHART_READ` | Optional `rootEmployeeId`; tree of `OrgChartNode`. Tenant-wide for callers with `EMPLOYEE_READ` (HR Admin, Tenant Admin). Other callers (for example `MANAGER`) see only their own node, their reporting subtree and the members of the teams they lead; an out-of-scope `rootEmployeeId` returns `404` (WF-ORG-003) |
| GET | `/employees/{employeeId}/hierarchy?depth=3` | `EMPLOYEE_READ*` | Ancestors and descendants |

### Employee subresources

| Method | Path | Permission | Notes |
| --- | --- | --- | --- |
| GET | `/employees/{id}/education` | `EMPLOYEE_READ*` | |
| POST/PUT/DELETE | `/employees/{id}/education[/{educationId}]` | `EMPLOYEE_WRITE` | Only one record may be `highest` |
| GET | `/employees/{id}/family` | `EMPLOYEE_READ*`, `EMPLOYEE_FAMILY_READ` | IDs masked |
| POST/PUT/DELETE | `/employees/{id}/family[/{familyMemberId}]` | `EMPLOYEE_WRITE` | Nomination JSON is validated |
| GET | `/employees/{id}/bank-accounts` | `EMPLOYEE_READ*`, `EMPLOYEE_BANK_READ` | Masked number only; `accountNumber` is always `null` |
| POST/PUT | `/employees/{id}/bank-accounts[/{bankAccountId}]` | `EMPLOYEE_WRITE` | Account number encrypted with AES-GCM; blank on update keeps the existing number |
| POST | `/employees/{id}/bank-accounts/{bankAccountId}/verify` | `EMPLOYEE_BANK_READ` | |
| DELETE | `/employees/{id}/bank-accounts/{bankAccountId}` | `EMPLOYEE_WRITE` | |
| GET | `/employees/{id}/statutory-ids` | `EMPLOYEE_READ*`, `EMPLOYEE_STATUTORY_READ` | Always masked; `idValue` is always `null` |
| POST/PUT | `/employees/{id}/statutory-ids[/{statutoryIdId}]` | `EMPLOYEE_WRITE` | Values encrypted with AES-GCM |
| POST | `/employees/{id}/statutory-ids/{statutoryIdId}/verify` | `EMPLOYEE_STATUTORY_READ` | |
| DELETE | `/employees/{id}/statutory-ids/{statutoryIdId}` | `EMPLOYEE_WRITE` | |
| GET | `/employees/{id}/lifecycle-events` | `EMPLOYEE_READ*`, `EMPLOYEE_LIFECYCLE_READ` | Append-only |
| POST | `/employees/{id}/lifecycle-events` | `EMPLOYEE_WRITE` | One event per type per effective date. WF-EMP-002 effects: `TRANSFER` applies `newValues.departmentId`, `workLocationId`, `reportingManagerId`; `PROMOTION`/`DEMOTION` apply `designationId`, `departmentId`, `reportingManagerId`; `REHIRE` returns a `TERMINATED` employee to `ACTIVE` (other statuses get `400 INVALID_STATUS_TRANSITION`). Applied changes are written to employee history and audited under `EMPLOYEE_LIFECYCLE_EVENT_RECORDED` with `appliedEffects` |
| POST | `/employees/{id}/probation-review` | `EMPLOYEE_WRITE` | Records `CONFIRMATION` |
| GET | `/employees/{id}/exit` | `EMPLOYEE_READ`, `EMPLOYEE_WRITE` | `404` when no exit exists |
| POST | `/employees/{id}/exit` | `EMPLOYEE_WRITE` | Creates six clearance items, sets `ON_NOTICE` |
| GET | `/employees/{id}/exit/clearance` | `EMPLOYEE_READ`, `EMPLOYEE_WRITE` | |
| PUT | `/employees/{id}/exit/clearance/{clearanceItemId}` | `EMPLOYEE_WRITE` | `PENDING` → `CLEARED` or `WAIVED` |

### Field-level security

Statutory IDs and bank accounts **never** return plaintext to the frontend,
whatever permissions the caller holds.

* `StatutoryIdResponse.maskedValue` is always present (`ABCD****234F`);
  `bankAccount.maskedAccountNumber` is always present (`****9012`).
* `StatutoryIdResponse.idValue` and `bankAccount.accountNumber` are always `null`,
  and `revealed` is always `false`.
* A caller with `EMPLOYEE_STATUTORY_READ` / `EMPLOYEE_BANK_READ` who lists the
  records writes `STATUTORY_ID_VIEWED` / `BANK_ACCOUNT_VIEWED` per row. The
  metadata contains only the employee ID and masked value (plus ID type for
  statutory records).
* Values can be replaced but not read back. Sending `accountNumber` as an empty
  string (or omitting it) on `PUT /bank-accounts/{id}` keeps the existing
  ciphertext and mask.

### Phase 12 permissions

`ORG_DIVISION_READ/WRITE`, `ORG_TEAM_READ/WRITE`, `ORG_JOB_GRADE_READ/WRITE`,
`ORG_COST_CENTER_READ/WRITE`, `ORG_POSITION_READ/WRITE`, `ORG_CHART_READ`,
`EMPLOYEE_FAMILY_READ`, `EMPLOYEE_BANK_READ`, `EMPLOYEE_STATUTORY_READ`,
`EMPLOYEE_LIFECYCLE_READ`.

Role grants: Tenant Admin receives every Phase 12 permission; HR Manager receives
all read permissions plus `ORG_*_WRITE` where the plan allows; Manager receives
the organization read set and `ORG_CHART_READ`.

### Phase 12 error codes

| Code | Status | Cause |
| --- | --- | --- |
| `VALIDATION_ERROR` | 400 | Invalid reference, duplicate highest education, filled position without incumbent |
| `CODE_ALREADY_EXISTS` | 409 | Duplicate division/team/grade/cost-center/position code |
| `STATUTORY_ID_ALREADY_EXISTS` | 409 | Same ID type already active for the employee |
| `EXIT_ALREADY_INITIATED` | 409 | An open exit process exists |
| `LIFECYCLE_EVENT_ALREADY_RECORDED` | 409 | Same event type and effective date already recorded |
| `PLAN_LIMIT_REACHED` | 409 | Creating the employee or branch would exceed the tenant plan limit (`MAX_EMPLOYEES` / `MAX_BRANCHES`) |
| `NOT_FOUND` | 404 | Unknown resource, or a resource in another tenant |

## Phase 13 Endpoints

Phase 13 adds advanced time and leave configuration. Every response stays within
the caller's tenant through RLS; an id from another tenant returns `404`.

### Overtime

| Method | Path | Permission | Notes |
| --- | --- | --- | --- |
| GET | `/attendance/policies/overtime` | `ATTENDANCE_POLICY_READ` | Current policy or `null` |
| PUT | `/attendance/policies/overtime` | `ATTENDANCE_POLICY_WRITE` | Caps in minutes and weekday/weekend/holiday multipliers |
| GET | `/attendance/overtime?employeeId&from&to&status` | `ATTENDANCE_READ` | Entries; both dates are required for a bounded list |
| POST | `/attendance/overtime/{id}/approve` | `ATTENDANCE_WRITE` or `ATTENDANCE_REGULARIZATION_REVIEW` | PENDING -> APPROVED |
| POST | `/attendance/overtime/{id}/reject` | `ATTENDANCE_WRITE` or `ATTENDANCE_REGULARIZATION_REVIEW` | PENDING -> REJECTED with a reason |

Overtime review uses the same object scope as regularization review. A caller
with `ATTENDANCE_WRITE` (HR/Tenant Admin) can review any employee except
self. A manager-level reviewer (`ATTENDANCE_REGULARIZATION_REVIEW`) can review
only employees in their reporting chain or led team. The employee who owns the
overtime entry can never approve or reject it; the attempt returns
`403 ATTENDANCE_SELF_REVIEW_FORBIDDEN`. The review is audited as
`OVERTIME_APPROVED` or `OVERTIME_REJECTED`.

### Missing punches

| Method | Path | Permission | Notes |
| --- | --- | --- | --- |
| GET | `/attendance/missing-punches?from&to&status&employeeId` | `ATTENDANCE_READ` | `AUTO_DETECTED`, `REGULARIZED`, `IGNORED` |
| POST | `/attendance/missing-punches/{id}/regularize` | `ATTENDANCE_WRITE` | Links an existing regularization request and marks the row `REGULARIZED` |

### Leave approval workflow

| Method | Path | Permission | Notes |
| --- | --- | --- | --- |
| GET | `/leave/policies/{id}/workflow` | `LEAVE_POLICY_READ` | Stages ordered by `stageOrder`; equal order = parallel |
| PUT | `/leave/policies/{id}/workflow` | `LEAVE_POLICY_WRITE` | Creates a new workflow version (`version + 1`, new `workflowId`) with the supplied stages and retires the previous version; the previous version's rows and stages are kept for in-flight requests |

Stage fields: `stageOrder`, `stageName`, `approverType`
(`MANAGER`, `SKIP_LEVEL`, `HR`, `DESIGNATION`, `USER_GROUP`, `TEAM_LEAD`),
`approverConfig`, `isMandatory`, `escalationHours`, `autoApproveOnEscalation`.
A policy created with `requiresHrFinalApproval` gets the two-stage manager -> HR
default; other policies get one manager stage. Requests are deducted from the
ledger only when the final mandatory stage approves.

**WF-ORG-002 / WF-LEAVE-003 (team-lead routing):** `TEAM_LEAD` stages accept the
active team lead of the request employee. A team lead is `org_teams.lead_employee_id`
or an open `LEAD` membership on an active team. `LEAVE_REQUEST_READ_TEAM` and
`ATTENDANCE_TEAM_READ` scopes include the members of teams the caller leads
alongside the reporting chain. On submit, the request starts at the first stage
order that has a resolvable approver (an unassigned manager stage is skipped to
the next stage); when no stage resolves, HR still receives
`LEAVE_APPROVAL_PENDING` and can act with `LEAVE_REQUEST_OVERRIDE`.

**WF-LEAVE-004 (workflow versioning):** a request is pinned to the workflow
version resolved at submit time through its `workflow_id`. Editing a policy's
workflow never mutates the stages of an existing version, so pending requests
keep their stage list and approval progress; new requests resolve the latest
active version. Leave request responses include `workflowVersion` (the pinned
version number, `null` for legacy requests without a workflow).

**WF-LEAVE-006:** reject-stage authorization is resolved from the request's
workflow alone; deactivating or deleting the leave type later does not bypass
stage assignment checks.

**WF-SHIFT-001 upgrade backfill (V86, VERIFY-B3-02):** on upgrade, existing
`PENDING` swap requests that never had a consent step move to
`AWAITING_TARGET_CONSENT` (consent `PENDING`). Already completed requests
(`APPROVED`, `REJECTED`, `CANCELLED`) keep their status and are backfilled
with `consent_status = 'ACCEPTED'` and `consent_recorded_by` taken from
`reviewed_by`, falling back to `updated_by`.

**WF-LEAVE-007 / WF-ATT-007 (V87):** the unused Phase 11 workflow templates
`LEAVE_APPROVAL_STANDARD`, `LEAVE_APPROVAL_MULTI_STAGE` and
`ATTENDANCE_REGULARIZATION_STANDARD` are soft-deleted, so
`GET /platform/workflow-templates` lists only the templates the leave engine
actually resolves (`STANDARD_SINGLE_STAGE`, `MULTI_STAGE_MANAGER_HR`).

### Encashment

| Method | Path | Permission | Notes |
| --- | --- | --- | --- |
| GET/POST | `/leave/encashment/policies` | `LEAVE_BALANCE_ADJUST` | One policy per leave type |
| PUT | `/leave/encashment/policies/{id}` | `LEAVE_BALANCE_ADJUST` | Percent, eligibility months, rate |
| GET/POST | `/leave/encashment` | `LEAVE_BALANCE_ADJUST` | List or create a request |
| POST | `/leave/encashment/{id}/approve` | `LEAVE_BALANCE_ADJUST` | Posts an `ENCASHMENT` ledger entry |
| POST | `/leave/encashment/{id}/reject` | `LEAVE_BALANCE_ADJUST` | Reason required |

Encashment stays admin-only (GAP-M6-07 decision). All encashment endpoints require
`LEAVE_BALANCE_ADJUST`; employees cannot self-request. The UI states this rule and
hides the create action from users without the permission.

Encashment approval records the leave value only. Payroll payout and salary
calculations remain out of scope.

### Shift rotation and swap

| Method | Path | Permission | Notes |
| --- | --- | --- | --- |
| GET/POST | `/shifts/rotation-patterns` | `SHIFT_READ` / `SHIFT_WRITE` | Sequence must add up to `cycleDays` |
| PUT/DELETE | `/shifts/rotation-patterns/{id}` | `SHIFT_WRITE` | Assigned patterns cannot be deleted |
| POST | `/shifts/rotation-assignments` | `SHIFT_ASSIGNMENT_WRITE` | Offset, effective dates, no overlaps |
| GET | `/shifts/rotation-assignments?employeeId` | `SHIFT_ASSIGNMENT_READ` | Assignment history |
| PATCH | `/shifts/rotation-assignments/{id}/end` | `SHIFT_ASSIGNMENT_WRITE` | Set `effectiveTo` |
| GET | `/shifts/rotation-assignments/resolve?employeeId&date` | `SHIFT_READ` | Resolved shift and cycle day |
| POST | `/shifts/swap` | `SHIFT_SWAP_CREATE` | Employee requests a one-day swap; starts `AWAITING_TARGET_CONSENT` |
| GET | `/shifts/swap?status` | `SHIFT_SWAP_CREATE` / `SHIFT_SWAP_REVIEW` | Employees see their own; reviewers see all; accepts `AWAITING_TARGET_CONSENT`, `PENDING`, `APPROVED`, `REJECTED`, `DECLINED`, `CANCELLED` |
| POST | `/shifts/swap/{id}/accept` | `SHIFT_SWAP_CREATE` | Target employee only; moves the swap to `PENDING` for review |
| POST | `/shifts/swap/{id}/decline` | `SHIFT_SWAP_CREATE` | Target employee only; moves the swap to `DECLINED` |
| POST | `/shifts/swap/{id}/approve` | `SHIFT_SWAP_REVIEW` | HR/tenant admin or a manager of either employee; requires target consent |
| POST | `/shifts/swap/{id}/reject` | `SHIFT_SWAP_REVIEW` | Reason optional; requires target consent |
| POST | `/shifts/swap/{id}/cancel` | `SHIFT_SWAP_CREATE` | Requester only, while awaiting consent or pending |

`ShiftSwapResponse` includes `consentStatus` (`PENDING`, `ACCEPTED`,
`DECLINED`), `consentRecordedBy`, `consentRecordedAt` and `consentRemarks`
in addition to the review fields.

Shift resolution order is: an approved swap on the date (both employees work
each other's shift), then the active rotation assignment, then the plain
effective-dated assignment. Rotation assignments and swap requests reject
overlaps and respect the attendance policy's notice and monthly limits.

### Statutory leave

| Method | Path | Permission | Notes |
| --- | --- | --- | --- |
| GET/PUT | `/leave/policies/maternity-paternity` | `LEAVE_POLICY_READ` / `LEAVE_POLICY_WRITE` | Weeks, eligibility, salary percent, certificate, pre/post delivery split |

Leave policies also accept an optional `leaveCategoryId` from
`GET /platform/leave-categories` for statutory reporting.

## Phase 14 Endpoints

Provisioning copies the platform HR baseline into every new tenant in the same
registration transaction. Existing tenants can import missing rows or a
platform administrator can broadcast explicitly. Neither import nor broadcast
updates or deletes tenant-owned rows.

### Tenant import (recovery path)

| Method | Path | Permission | Notes |
| --- | --- | --- | --- |
| POST | `/org/employment-types/import-platform-defaults` | `ORG_EMPLOYMENT_TYPE_WRITE` | Inserts missing active platform employment types; returns `{ "inserted": n, "skipped": m }` |
| POST | `/leave/types/import-platform-defaults` | `LEAVE_TYPE_WRITE` | Inserts missing active leave types plus starter policies for `seed_default_policy`; same response shape |

Both endpoints are idempotent and write `ORG_EMPLOYMENT_TYPES_IMPORTED` /
`LEAVE_TYPES_IMPORTED` (plus `TENANT_MASTERS_SEEDED` when rows were added).

### Platform broadcast

| Method | Path | Permission | Notes |
| --- | --- | --- | --- |
| GET | `/platform/masters/broadcast-capabilities` | any platform role | Lists every global master kind with `master`, `label`, `supported` and a `reason` when broadcast is not supported (PADM-020) |
| POST | `/platform/masters/{master}/broadcast` | `PLATFORM_ADMIN` (step-up) | `master` = `EMPLOYMENT_TYPES` or `LEAVE_TYPES` (`LEAVE_CATEGORIES` is accepted as an alias). Other kinds return `400 VALIDATION_ERROR` with the capability reason. Processes live tenants page by page; optional `?dryRun=true` reports counts without writing (PADM-020) |
| POST | `/platform/masters/{master}/deactivate` | `PLATFORM_ADMIN` | Body `{ "id": uuid }`. Returns `409 MASTER_IN_USE` when tenant records reference the row; audits `PLATFORM_MASTER_DEACTIVATED` |
| POST | `/platform/masters/{master}/import` | `PLATFORM_ADMIN` | Body `{ "rows": [{ "code", "name", "description" }], "dryRun": false }`. Validates every row first; any error rejects the whole file (`committed: false`, `inserted: 0`, `errors`) |

Response:

```json
{
  "master": "EMPLOYMENT_TYPES",
  "tenantsScanned": 12,
  "tenantsUpdated": 3,
  "rowsInserted": 9,
  "failures": [],
  "dryRun": false,
  "platformMasterRows": 4,
  "potentialRows": 9
}
```

One tenant transaction is opened per tenant. Per-tenant failures are reported in
`failures`; other tenants continue. The action writes
`PLATFORM_MASTER_BROADCAST` and a per-tenant `TENANT_MASTERS_SEEDED` event for
every tenant that changed.

### Pattern B masters and DTO changes

| Area | Change |
| --- | --- |
| Document categories | `GET/POST/PUT /platform/document-categories`; reads accept `EMPLOYEE_READ`, writes require `PLATFORM_ADMIN` |
| Gender | `EmployeeRequest.genderId`, `EmployeeDetailResponse.genderId/genderCode/genderName`; the legacy `gender` is derived from the selected master |
| Marital status | `EmployeeRequest.maritalStatusId` and detail `maritalStatusId/maritalStatusCode/maritalStatusName`; employee and family values are validated against active masters |
| Documents | `EmployeeDocumentRequest.documentCategoryId` and optional `documentType`; the response adds category id/code/name. A blank type is derived from the category name |
| Attendance | `AttendanceManualEntryRequest` and `AttendanceCorrectionRequest` accept optional `checkInPunchTypeId` / `checkOutPunchTypeId`; the service derives the source code and rejects unknown ids. Responses include both ids |
| Org profile | `country`, `state`, `city`, `currency`, `timezone` and `dateFormat` are validated against `polar_sys`; profile reads also return `countryId`, `stateId`, `cityId` |

Validation failures use the existing `VALIDATION_ERROR` / `400` convention.

### Notification template resolver

`NotificationTemplateResolver` reads `sys_notification_templates` by
`(templateCode, channel, locale)`, falls back to locale `en`, then to the
caller's hardcoded copy. Tokens use `{{placeholder}}` substitution. The SMTP and
logging email services resolve their account-email copy through it; the seeded
leave/attendance codes are available for senders added in a later phase.

New audit actions: `TENANT_MASTERS_SEEDED`, `PLATFORM_MASTER_BROADCAST`,
`ORG_EMPLOYMENT_TYPES_IMPORTED`, `LEAVE_TYPES_IMPORTED`.

## Phase 15 Endpoints

### Tenant notification overrides

| Method | Path | Permission | Notes |
| --- | --- | --- | --- |
| GET | `/tenant/notifications/templates` | `TENANT_NOTIFICATION_READ` | Returns every platform template merged with this tenant's override |
| POST | `/tenant/notifications/templates` | `TENANT_NOTIFICATION_WRITE` | Creates or upserts the override for `sysTemplateId`; `201 Created` |
| PUT | `/tenant/notifications/templates/{sysTemplateId}` | `TENANT_NOTIFICATION_WRITE` | Upserts the override; `200 OK` |

Payload:

```json
{
  "sysTemplateId": "uuid",
  "subjectTemplate": "Tenant subject for {{employeeName}}",
  "bodyTemplate": "Tenant body for {{employeeName}}",
  "active": true
}
```

Response rows include both platform and effective copy:

```json
{
  "templateId": "uuid-or-null",
  "sysTemplateId": "uuid",
  "templateCode": "LEAVE_APPROVED",
  "channel": "EMAIL",
  "locale": "en",
  "description": "Sent when a leave request is approved",
  "platformSubjectTemplate": "Your leave request was approved",
  "platformBodyTemplate": "Hello {{employeeName}}...",
  "subjectTemplate": "Tenant subject for {{employeeName}}",
  "bodyTemplate": "Tenant body for {{employeeName}}",
  "overridden": true,
  "active": true,
  "updatedAt": "2026-12-12T06:30:00Z"
}
```

The override is resolved before the platform row by
`NotificationTemplateResolver`. An empty subject/body inherits the platform
field; an inactive override falls back to the platform row. Auth email sends now
also pass the user's `tenantId`, so `EMAIL_VERIFICATION`, `PASSWORD_RESET` and
`EMPLOYEE_ONBOARDING` overrides apply. The platform defaults for those three
codes are seeded by V77.

### Branch and work-location geography

`BranchRequest`, `WorkLocationRequest`, their responses, and the organization
profile request accept `countryId`, `stateId`, `cityId` in addition to the
legacy text address fields. The branch service validates the chain with
`PlatformReferenceLookup` and derives the two-letter `country` code from the
country row. Invalid parent/child combinations return `400 VALIDATION_ERROR`.

### Code-set labels

| Method | Path | Permission | Notes |
| --- | --- | --- | --- |
| GET | `/reference/code-sets/{codeSetCode}` | authenticated | Returns `{ codeSet, codes: [{ code, label }] }` from `sys_codes` |

The frontend attendance and employee status labels consume this endpoint and
fall back to their existing local maps if it is unavailable. `CodeSetLabelResolver`
is the backend source for the same labels.

### Statutory provisioning

Tenant provisioning continues to copy starter policies from
`sys_leave_categories`, including maternity (182 days) and paternity (15 days),
via `TenantMasterSeedService`. No API shape changed for this item.

## Phase 16 Endpoints

### Administrator employee auto-provisioning

`POST /api/v1/auth/register` now creates the tenant administrator's employee
profile in the same tenant transaction, after the `TENANT_ADMIN` role
assignment. The profile uses:

* `firstName`/`lastName` split from `adminFullName` (first word, remainder);
* `officialEmail` = `adminEmail`, lower-cased;
* `dateOfJoining` = the registration date;
* `employmentStatus` = `ACTIVE`;
* `tenant_user_id` = the new tenant user, so `GET /api/v1/employees/me` resolves
  the record directly instead of falling back to an email match.

The registration response is unchanged. Department, designation, employment
type, work location, manager, contact number and demographics stay empty until
HR edits the record. Provisioning bypasses the public request validation
(joining-date lookahead and duplicate-email conflict) because the values are
trusted; an existing employee with the same official email is linked instead of
duplicated. Audit action: `EMPLOYEE_CREATED` with the generated employee code.

`V78__tenant_admin_permission_parity.sql` grants `TENANT_ADMIN` the same
permissions as `HR_ADMIN`, so the tenant administrator remains the
highest-privilege tenant role (README §5.3).

### Tenant roles (read-only)

| Method | Path | Permission | Notes |
| --- | --- | --- | --- |
| GET | `/api/v1/tenant/roles` | `TENANT_SETTINGS_MANAGE` or `TENANT_USER_MANAGE` | Built-in roles in fixed order: `TENANT_ADMIN`, `HR_ADMIN`, `MANAGER`, `EMPLOYEE` |
| GET | `/api/v1/tenant/roles/{roleCode}/permissions` | `TENANT_SETTINGS_MANAGE` or `TENANT_USER_MANAGE` | Granular permission catalogue for one built-in role |

Member counts are active `iam_user_role_assignments` rows for the authenticated
tenant only. Permission counts exclude deleted permissions. The four roles are
global reference rows, so this surface is deliberately read-only; an unknown or
non-tenant role code returns `404 NOT_FOUND`. After V78, `TENANT_ADMIN` has 85
permissions, ahead of `HR_ADMIN` (80), `MANAGER` (41) and `EMPLOYEE` (23).

`GET /api/v1/tenant/roles`:

```json
[
  {
    "roleCode": "TENANT_ADMIN",
    "roleName": "Tenant Administrator",
    "type": "BUILT_IN",
    "status": "ACTIVE",
    "scope": "ENTIRE_COMPANY",
    "permissionCount": 85,
    "memberCount": 1,
    "createdAt": "2026-12-02"
  }
]
```

`GET /api/v1/tenant/roles/TENANT_ADMIN/permissions`:

```json
{
  "roleCode": "TENANT_ADMIN",
  "roleName": "Tenant Administrator",
  "permissionCount": 2,
  "permissions": [
    { "code": "EMPLOYEE_READ", "description": "View all employees in the tenant" },
    { "code": "EMPLOYEE_WRITE", "description": "Create, update and delete employees" }
  ]
}
```

### Phase 16 errors

| Status | Code | Cause |
|--------|------|-------|
| 403 | `FORBIDDEN` | The caller lacks `TENANT_SETTINGS_MANAGE` and `TENANT_USER_MANAGE`, or has no tenant context |
| 404 | `NOT_FOUND` | The role code is not one of the four built-in tenant roles |

## Workflow Remediation Endpoints (V85)

Workflow remediation endpoints (V85–V95). See `docs/audit/GAP_AUDIT_AND_FIX_PLAN.md` for the closure ledger and current gaps. Every tenant endpoint below reads
the tenant only from the JWT `tenant_id` claim; platform administrators have no
tenant claim and receive `403 FORBIDDEN`.

### In-app notification inbox

| Method | Path | Permission | Notes |
| --- | --- | --- | --- |
| `GET` | `/api/v1/notifications?unreadOnly&page&size` | `NOTIFICATION_READ` | Self-scoped inbox, newest first; `size` is clamped to 100 |
| `GET` | `/api/v1/notifications/unread-count` | `NOTIFICATION_READ` | `{ "unreadCount": n }` |
| `POST` | `/api/v1/notifications/{notificationId}/read` | `NOTIFICATION_READ` | Marks one own notification read; another user's id returns `404 NOT_FOUND` |
| `POST` | `/api/v1/notifications/read-all` | `NOTIFICATION_READ` | Marks all own unread notifications read |

`NOTIFICATION_READ` is granted to `TENANT_ADMIN`, `HR_ADMIN`, `MANAGER` and
`EMPLOYEE` by V85. Each inbox row is `{ notificationId, templateCode, title,
body, entityType, entityId, actionUrl, read, readAt, createdAt }`.

Workflow events now emit notifications inside the business transaction:
leave submit/stage/final/reject/cancel (`LEAVE_SUBMITTED`,
`LEAVE_APPROVAL_PENDING`, `LEAVE_APPROVED`, `LEAVE_REJECTED`,
`LEAVE_CANCELLED`), attendance regularization submit/approve/reject/cancel
(`ATTENDANCE_REGULARIZATION_PENDING`, `_APPROVED`, `_REJECTED`, `_CANCELLED`),
overtime submit/approve/reject (`OVERTIME_APPROVAL_PENDING`,
`OVERTIME_APPROVED`, `OVERTIME_REJECTED`), missing-punch detected/resolved
(`MISSING_PUNCH_DETECTED`, `MISSING_PUNCH_RESOLVED`), shift
assignment/auto-close/end and rotation start/end (`SHIFT_ASSIGNED`,
`SHIFT_ASSIGNMENT_ENDED`, `SHIFT_ROTATION_ASSIGNED`, `SHIFT_ROTATION_ENDED`),
leave encashment create/approve/reject (`LEAVE_ENCASHMENT_REQUESTED`,
`LEAVE_ENCASHMENT_APPROVED`, `LEAVE_ENCASHMENT_REJECTED`), shift swap,
employee provision/deprovision, lifecycle events, exit initiated/completed,
and tenant suspend/activate (`TENANT_SUSPENDED`, `TENANT_ACTIVATED` to tenant
administrators). Recipients are the applicant or owner, the reporting
manager, and active `HR_ADMIN`/`TENANT_ADMIN` users; action URLs point to the
module page (`/attendance/overtime`, `/attendance/missing-punches`, `/my-shift`,
`/leave/encashment`, `/attendance/regularization`).

Idempotency: `polar_notif.notif_notifications` is unique on
`(tenant_id, user_id, template_code, entity_type, entity_id)` and
`polar_notif.notif_outbox` is unique on the same key, so emitting the same
event again inserts nothing and does not re-send email. `IN_APP` and `EMAIL`
copy is rendered through `NotificationTemplateResolver`, so tenant overrides
(`/tenant/notifications/templates`) apply. V85, V108 and V109 seed the
templates. The email
outbox row stores `status` (`PENDING`, `SENT`, `FAILED`), `attempts` and
`lastError`; delivery uses the existing `EmailService` abstraction and the dev
email capture (`/api/v1/auth/dev/email-links`) records workflow email types.

### Attendance regularization rules (V85)

- A reviewer cannot approve or reject their own regularization request, even
  with `ATTENDANCE_READ`: `403 ATTENDANCE_SELF_REVIEW_FORBIDDEN`.
- `POST /attendance/missing-punches/{id}/regularize` requires the linked
  regularization request to be `APPROVED` for the same employee and date;
  otherwise `409 REGULARIZATION_NOT_APPROVED`.
- Submit and cancel now write `ATTENDANCE_REGULARIZATION_SUBMITTED` and
  `ATTENDANCE_REGULARIZATION_CANCELLED` audit events.

### Shift swap rules (V85)

- The requester cannot review their own swap request even when they manage the
  target employee: `403 SHIFT_SWAP_SELF_REVIEW_FORBIDDEN`.

### Shift swap target consent (V86, WF-SHIFT-001)

- The swap state machine is `AWAITING_TARGET_CONSENT -> PENDING -> APPROVED |
  REJECTED`, plus `AWAITING_TARGET_CONSENT -> DECLINED` and `CANCELLED` from
  either open state.
- `POST /shifts/swap/{id}/accept` and `/decline` are allowed only for the
  employee linked to `target_employee_id`. Any other caller gets
  `403 SHIFT_SWAP_NOT_TARGET`.
- Recording a consent decision when one already exists returns
  `409 SHIFT_SWAP_CONSENT_ALREADY_RECORDED`.
- Approve/reject before the target accepts (or after a decline) returns
  `409 SHIFT_SWAP_CONSENT_PENDING`.
- Each decision appends a `shift_swap_consent_history` row (append-only:
  `UPDATE`/`DELETE` rejected by trigger) and writes the audit event
  `SHIFT_SWAP_CONSENT_RECORDED` in the same transaction.
- The target employee receives `SHIFT_SWAP_CONSENT_PENDING` (in-app and email)
  on creation; the requester, managers and HR receive
  `SHIFT_SWAP_CONSENT_RECORDED` when the target responds.
- Phase 13 swap error codes: `SHIFT_SWAP_LIMIT_REACHED` (409),
  `SHIFT_SWAP_NOT_PENDING` (409), `SHIFT_SWAP_SELF_REVIEW_FORBIDDEN` (403),
  `SHIFT_SWAP_CONSENT_PENDING` (409),
  `SHIFT_SWAP_CONSENT_ALREADY_RECORDED` (409), `SHIFT_SWAP_NOT_TARGET` (403).

### Shift workflow fixes (Batch 3)

- **WF-SHIFT-003:** `GET /employees/{employeeId}/shift-assignments/current` and
  `GET /shifts/me` use the same D-33 resolution order as attendance (approved
  swap, then rotation, then plain assignment). `CurrentShiftResponse` adds
  `swapApplied`, `swappedWithEmployeeId` and `swappedWithName`. `shiftId` and
  the schedule fields come from the resolved shift; assignment metadata fields
  (`shiftAssignmentId`, `effectiveFrom`, `effectiveTo`, `assignedBy`,
  `changeReason`) are `null` when a rotation or a swap supplies the shift with
  no plain assignment.
- **WF-SHIFT-004:** a plain shift assignment and a rotation assignment for the
  same employee cannot overlap in either direction; the conflict returns
  `409 SHIFT_ASSIGNMENT_OVERLAP`.
- **WF-SHIFT-005:** `PATCH /shifts/rotation-assignments/{id}/end` writes the
  `SHIFT_ROTATION_ENDED` audit event with `employeeId` and `effectiveTo`.
- **WF-SHIFT-006:** swap notice and date checks use the tenant timezone from
  the organization profile instead of the server date.
- **WF-SHIFT-009:** tenant-wide swap review scope is permission-based; callers
  holding `SHIFT_ASSIGNMENT_WRITE` may review any swap in the tenant, other
  reviewers only swaps involving their direct reports.

### Employee exit completion (V85)

| Method | Path | Permission | Notes |
| --- | --- | --- | --- |
| `POST` | `/api/v1/employees/{employeeId}/exit/complete` | `EMPLOYEE_WRITE` | Completes the open exit process |

Requires every clearance item to be cleared or waived; otherwise
`409 EXIT_CLEARANCE_INCOMPLETE`. On success: `finalSettlementStatus` becomes
`COMPLETED`, the employee becomes `TERMINATED`, the linked login is
soft-deleted and refresh tokens revoked, the org chart refreshes, and
`EMPLOYEE_EXIT_COMPLETED` is audited. Responds with `ExitResponse`.

### Employee status and login (V85)

- `PATCH /employees/{id}/status` to `INACTIVE` or `TERMINATED` soft-deletes the
  linked `tenant_user` and revokes refresh tokens in the same transaction.
- `DELETE /employees/{id}` also removes login access and is audited as
  `EMPLOYEE_DELETED` (replacing the misleading `EMPLOYEE_DEACTIVATED`).

### Tenant suspension (V85)

- Suspending a tenant revokes all live refresh tokens for the tenant
  immediately (`polar_auth.auth_refresh_tokens`) and writes a platform-scoped
  audit event (`tenant_id IS NULL`) in addition to the tenant-scoped event, so
  `GET /platform/audit/events` shows platform actions. Tenant administrators
  receive an in-app and email notification (`TENANT_SUSPENDED` or
  `TENANT_ACTIVATED`).

### Tenant status history (WF-TENANT-007)

| Method | Path | Permission | Notes |
| --- | --- | --- | --- |
| `GET` | `/api/v1/platform/tenants/{tenantId}/status-history` | `PLATFORM_ADMIN` | Append-only status history for one tenant, oldest first. Unknown tenant returns `404 TENANT_NOT_FOUND`; tenant roles receive `403 FORBIDDEN`. |

Each entry is `{ statusChangeId, tenantId, fromStatus, toStatus, changedReason, changedBy, createdAt }`.

### New audit actions (V85)

`ATTENDANCE_REGULARIZATION_SUBMITTED`, `ATTENDANCE_REGULARIZATION_CANCELLED`,
`EMPLOYEE_EXIT_COMPLETED`, `EMPLOYEE_DELETED`, `SHIFT_ROTATION_ENDED`.

### Employee document audit actions (V97, GAP-M4-07)

Creating, updating or deleting employee document metadata writes one
`EMPLOYEE_DOCUMENT_CREATED`, `EMPLOYEE_DOCUMENT_UPDATED` or
`EMPLOYEE_DOCUMENT_DELETED` audit event in the same transaction. The entity
type is `EMPLOYEE_DOCUMENT`, the entity id is the document id, and safe
metadata holds `employeeId`, `documentType` and (when set)
`documentCategoryId`; document names and URLs are not stored.

### Privacy notice and consent (V100, GAP-M10-01)

A platform-default placeholder notice (`2026-01`) is seeded by V100; each tenant
may publish override versions. The notice is non-blocking per owner decision 4:
acceptance is recorded as evidence and does not gate other APIs.

| Method | Path | Permission | Notes |
| --- | --- | --- | --- |
| `GET` | `/api/v1/privacy/notice` | Authenticated tenant user | Returns the effective notice (tenant latest, else platform latest), `accepted`, `tenantSpecific`, `current` and `optionalSensitiveWithdrawn`. |
| `POST` | `/api/v1/privacy/notice/accept` | Authenticated tenant user | Appends `ACCEPTED` records for `CORE_HR` and `OPTIONAL_SENSITIVE_DATA` with IP and user agent; writes `PRIVACY_NOTICE_ACCEPTED`. |
| `POST` | `/api/v1/privacy/consent/withdraw` | Authenticated tenant user | Body `{ purpose }`. Only `OPTIONAL_SENSITIVE_DATA` can be withdrawn (`CORE_HR` returns `400 CORE_PURPOSE_REQUIRED`). Appends `WITHDRAWN`; writes `PRIVACY_NOTICE_WITHDRAWN`. |
| `GET` | `/api/v1/privacy/consent/history` | Authenticated tenant user | Own append-only consent records, newest first. |
| `GET` | `/api/v1/privacy/notices` | `TENANT_SETTINGS_MANAGE` | Catalog of platform-default and own-tenant notice versions with effective version and override flag. |
| `POST` | `/api/v1/privacy/notices` | `TENANT_SETTINGS_MANAGE` | Publishes a tenant notice version (`201 Created`; duplicate version returns `409 PRIVACY_NOTICE_VERSION_EXISTS`), audits `PRIVACY_NOTICE_PUBLISHED` and inserts an in-app notification per active tenant user. |
| `GET` | `/api/v1/platform/privacy/notices` | `PLATFORM_ADMIN` | Platform-default notice catalog. |
| `POST` | `/api/v1/platform/privacy/notices` | `PLATFORM_ADMIN` | Publishes a platform-default notice version (`201 Created`). |

`polar_priv.priv_privacy_notices` holds platform (`tenant_id IS NULL`) and
tenant rows with RLS read access to the platform default plus own-tenant rows;
`polar_priv.priv_consent_records` is tenant-scoped, append-only (trigger rejects
`UPDATE`/`DELETE`) and stores `purpose`, `action`, `notice_version`, `ip_address`
and `user_agent`. Withdrawing optional consent returns `403
OPTIONAL_CONSENT_WITHDRAWN` for bank-account and statutory-id reads/writes.

### Personal-data access export (V101, GAP-M10-02)

A personal-data package snapshots the employee profile, addresses, contacts,
education, family, document metadata, attendance, leave requests, shifts,
masked bank/statutory identifiers, consent records and audit references in one
tenant-scoped read transaction. Sections are capped at 500 rows (audit
references at 200). Bank/statutory sections require `EMPLOYEE_BANK_READ` /
`EMPLOYEE_STATUTORY_READ` for HR callers and carry masked values only; the
employee (self) always receives their own masked sections. Packages expire after
24 hours (`410 EXPORT_EXPIRED`).

| Method | Path | Permission | Notes |
| --- | --- | --- | --- |
| `POST` | `/api/v1/me/data-export?format=JSON|CSV` | Authenticated tenant user | Creates a self export for the linked employee (`201 Created`; `404 EMPLOYEE_NOT_FOUND` when unlinked). |
| `GET` | `/api/v1/me/data-export` | Authenticated tenant user | Lists own self exports, newest first. |
| `GET` | `/api/v1/me/data-export/{requestId}` | Authenticated tenant user | Self export metadata and `downloadUrl`; other users get `404 EXPORT_NOT_FOUND`. |
| `GET` | `/api/v1/me/data-export/{requestId}/download?format=JSON|CSV` | Authenticated tenant user | Downloads the package as JSON or CSV; audited; expired returns `410 EXPORT_EXPIRED`. |
| `POST` | `/api/v1/employees/{id}/data-export?format=JSON|CSV` | `EMPLOYEE_READ` | Creates an HR export for the tenant-scoped employee. |
| `GET` | `/api/v1/employees/{id}/data-export` | `EMPLOYEE_READ` | Lists exports for that employee. |
| `GET` | `/api/v1/employees/{id}/data-export/{requestId}` | `EMPLOYEE_READ` | Employee export metadata and `downloadUrl`. |
| `GET` | `/api/v1/employees/{id}/data-export/{requestId}/download?format=JSON|CSV` | `EMPLOYEE_READ` | Downloads the package; audited; expired returns `410 EXPORT_EXPIRED`. |

Creating an export writes `PERSONAL_DATA_EXPORT_REQUESTED` and
`PERSONAL_DATA_EXPORT_COMPLETED`, downloads write
`PERSONAL_DATA_EXPORT_DOWNLOADED`, and the requester receives a
`PERSONAL_DATA_EXPORT_READY` in-app notification. Artefacts live in
`polar_priv.priv_data_exports` with tenant-scoped RLS and 24-hour expiry.

### Privacy erasure workflow (V102, GAP-M10-03)

Controlled erasure/anonymisation workflow with approval separated from the
requester, legal-hold blocking and execution disabled by default
(`app.privacy.erasure.execution-enabled=false`, owner decision 4).

| Method | Path | Permission | Notes |
| --- | --- | --- | --- |
| `POST` | `/api/v1/privacy/erasure-requests` | Authenticated tenant user (self) or `PRIVACY_ERASURE_MANAGE` with `employeeId` | Body `{ reason, employeeId? }`. Self requests resolve the linked employee; HR requests need `employeeId`. Creates a `REQUESTED` request (`201 Created`), audits `ERASURE_REQUESTED` and notifies approvers. Duplicate open requests return `409 ERASURE_REQUEST_ALREADY_OPEN`. |
| `GET` | `/api/v1/privacy/erasure-requests` | Authenticated tenant user | Privacy officers see all tenant requests; others see only their own submissions. |
| `GET` | `/api/v1/privacy/erasure-requests/{id}` | Requester or `PRIVACY_ERASURE_MANAGE` | Request detail with decision timeline and completion report. |
| `POST` | `/api/v1/privacy/erasure-requests/{id}/approve` | `PRIVACY_ERASURE_MANAGE` | Body `{ remarks?, legalHold?, legalHoldReason? }`. Requester cannot review their own request (`403 SELF_APPROVAL_FORBIDDEN`); audits `ERASURE_APPROVED`. |
| `POST` | `/api/v1/privacy/erasure-requests/{id}/reject` | `PRIVACY_ERASURE_MANAGE` | Body `{ remarks? }`. Audits `ERASURE_REJECTED`. |
| `POST` | `/api/v1/privacy/erasure-requests/{id}/execute` | `PRIVACY_ERASURE_MANAGE` | Requires `APPROVED`, no legal hold and execution enabled. Anonymises personal fields, preserves ids/aggregates, masked bank/statutory rows, consent evidence and audit references, writes the completion report and audits `ERASURE_COMPLETED`. Returns `409 ERASURE_EXECUTION_DISABLED` by default, `409 ERASURE_NOT_APPROVED` or `409 LEGAL_HOLD_ACTIVE` when blocked. |
| `GET` | `/api/v1/privacy/erasure-requests/{id}/dry-run` | `PRIVACY_ERASURE_MANAGE` | Preview counts per anonymisation section and retained exceptions without changing data. |

V102 adds the `PRIVACY_ERASURE_MANAGE` permission (seeded for `TENANT_ADMIN`
and `HR_ADMIN`), tenant-scoped RLS tables `polar_priv.priv_erasure_requests` and
`polar_priv.priv_erasure_decisions`, and audit actions `ERASURE_REQUESTED`,
`ERASURE_APPROVED`, `ERASURE_REJECTED` and `ERASURE_COMPLETED`.

### Data retention configuration and job (V103, GAP-M10-04)

Per-category retention is configured in `polar_priv.priv_retention_policies`:
platform rows (`tenant_id IS NULL`) are both the default period and the
statutory floor; tenant rows override the period but cannot be shorter than the
platform floor (`400 RETENTION_BELOW_MINIMUM`). Categories are `EMPLOYEES`,
`ATTENDANCE`, `LEAVE_REQUESTS`, `EMPLOYEE_DOCUMENTS`, `NOTIFICATIONS` and
`DATA_EXPORTS`. The `DATA_RETENTION` scheduled job is dry-run by default
(`app.privacy.retention.dry-run=true`, owner decision 4); set
`DATA_RETENTION_DRY_RUN=false` to enable destructive purge.

| Method | Path | Permission | Notes |
| --- | --- | --- | --- |
| `GET` | `/api/v1/tenant/settings/retention` | `TENANT_SETTINGS_MANAGE` | Categories with platform minimum, tenant override, effective days, action, legal hold, dry-run flag and last `DATA_RETENTION` run. |
| `PUT` | `/api/v1/tenant/settings/retention` | `TENANT_SETTINGS_MANAGE` | Body `{ categories: { CATEGORY: { retentionDays, action?, legalHold? } } }`. Rejects periods below the platform floor with `400 RETENTION_BELOW_MINIMUM`; audits `RETENTION_CONFIG_UPDATED`. |
| `POST` | `/api/v1/tenant/settings/retention/dry-run` | `TENANT_SETTINGS_MANAGE` | Returns candidate counts per category without changing rows. |
| `GET` | `/api/v1/platform/privacy/retention` | `PLATFORM_ADMIN` | Platform defaults/floors. |
| `PUT` | `/api/v1/platform/privacy/retention` | `PLATFORM_ADMIN` | Updates platform defaults/floors; audits platform `RETENTION_CONFIG_UPDATED`. |

`POST /api/v1/scheduler/jobs/DATA_RETENTION/run` requires `AUDIT_RETENTION_RUN`
(like destructive audit retention), writes a `JobRun` row, and audits
`RETENTION_PURGE_COMPLETED`. Legal-hold categories are skipped. Attendance,
leave, documents, notifications and exports are deleted past the cutoff;
inactive/terminated employees are anonymised while ids, aggregates and
statutory rows remain. V103 also registers `DATA_RETENTION` in the job-run
constraint and the `scheduledJobs` health indicator.

### Personal-data breach register (V104, GAP-M10-05)

Breach incidents are stored in `polar_priv.priv_breach_incidents` with tenant
or platform scope. Tenant endpoints require `BREACH_REGISTER_MANAGE` (seeded
for `TENANT_ADMIN` and `HR_ADMIN`); platform endpoints require
`PLATFORM_ADMIN`. Fields include `referenceNumber`, title, description,
`category` (`CONFIDENTIALITY`/`INTEGRITY`/`AVAILABILITY`), `severity`
(`LOW`/`MEDIUM`/`HIGH`/`CRITICAL`), `status`
(`DETECTED`/`ASSESSED`/`CONTAINED`/`NOTIFIED`/`CLOSED`), timestamps and
computed `boardNotificationDeadline` / `detailedReportDeadline`. Deadlines are
configurable with `BREACH_BOARD_NOTIFICATION_HOURS` (default 72) and
`BREACH_DETAILED_REPORT_DAYS` (default 30). `affectedTenantIds` is a list of
one or more tenant ids on platform incidents (empty means platform-wide);
tenant incidents may list only their own tenant. Unknown or cross-tenant ids
return `400 VALIDATION_ERROR`.

| Method | Path | Permission | Notes |
| --- | --- | --- | --- |
| `POST` | `/api/v1/privacy/breach-incidents` | `BREACH_REGISTER_MANAGE` | Record a tenant incident (status `DETECTED`). Audited `BREACH_INCIDENT_RECORDED`; notifies tenant security contacts. |
| `GET` | `/api/v1/privacy/breach-incidents` | `BREACH_REGISTER_MANAGE` | List own tenant incidents, newest first. |
| `GET` | `/api/v1/privacy/breach-incidents/{id}` | `BREACH_REGISTER_MANAGE` | Own tenant incident; another tenant's id returns `404 BREACH_INCIDENT_NOT_FOUND`. |
| `PATCH` | `/api/v1/privacy/breach-incidents/{id}` | `BREACH_REGISTER_MANAGE` | Update details and/or `status`. Valid transitions: `DETECTED -> ASSESSED|CONTAINED`, `ASSESSED -> CONTAINED|NOTIFIED`, `CONTAINED -> NOTIFIED|CLOSED`, `NOTIFIED -> CLOSED`. Invalid transitions return `409 INVALID_BREACH_STATUS_TRANSITION`. `NOTIFIED` requires `boardNotified` or `affectedNotified` true; sets notification timestamps. Audits `BREACH_INCIDENT_UPDATED`, `BREACH_INCIDENT_NOTIFIED` or `BREACH_INCIDENT_CLOSED`. |
| `POST` | `/api/v1/platform/privacy/breach-incidents` | `PLATFORM_ADMIN` | Record a platform-scope incident (`tenantId` null) with optional `affectedTenantIds` array. |
| `GET` | `/api/v1/platform/privacy/breach-incidents` | `PLATFORM_ADMIN` | List all incidents for platform oversight. |
| `GET` | `/api/v1/platform/privacy/breach-incidents/{id}` | `PLATFORM_ADMIN` | Platform incident only; tenant incidents return `404` on platform route. |
| `PATCH` | `/api/v1/platform/privacy/breach-incidents/{id}` | `PLATFORM_ADMIN` | Update a platform incident or replace its `affectedTenantIds`; same transitions. Audited as platform events. |
| `GET` | `/api/v1/privacy/breach-incidents/{id}/evidence` | `BREACH_REGISTER_MANAGE` | Own-tenant audited evidence export (`BreachEvidenceResponse`: incident, timeline, legal notice, export timestamp). Audits `BREACH_EVIDENCE_EXPORTED`. |
| `GET` | `/api/v1/platform/privacy/breach-incidents/{id}/evidence` | `PLATFORM_ADMIN` | Platform incident audited evidence export; tenant incidents return `404` on the platform route. Audits `BREACH_EVIDENCE_EXPORTED`. |

`POST /api/v1/scheduler/jobs/BREACH_DEADLINE_REMINDER/run` (daily 08:00)
sends one `BREACH_DEADLINE_REMINDER` notification to tenant security contacts
for open incidents whose board notification deadline falls within 24 hours
(at most once per 20 hours per incident) and audits
`BREACH_DEADLINE_REMINDER_SENT`. UI routes are
`/dashboard/privacy/breach-incidents` (tenant) and
`/dashboard/platform/breach-incidents` (platform).

### Labour-code configuration and leave-policy criteria (V105, GAP-M6-10 / GAP-M6-01)

Tenant master tables `org_employee_categories` and `org_establishment_types`
are seeded with defaults (`PERMANENT`/`PROBATION`/`CONTRACT` and
`FACTORY`/`SHOP`/`OFFICE`) for existing and new tenants. Read requires
`ORG_PROFILE_READ`, `ORG_BRANCH_READ`, `EMPLOYEE_READ` or
`TENANT_SETTINGS_MANAGE`; writes require `ORG_PROFILE_WRITE` or
`TENANT_SETTINGS_MANAGE`. Changes audit `EMPLOYEE_CATEGORY_CREATED/UPDATED`
and `ESTABLISHMENT_TYPE_CREATED/UPDATED`.

| Method | Path | Notes |
| --- | --- | --- |
| `GET` | `/api/v1/org/employee-categories` | List active/deactivated categories with default flag. |
| `POST` | `/api/v1/org/employee-categories` | Create `{ code, name, description?, defaultCategory?, active? }`; duplicate active code returns `409 DUPLICATE_EMPLOYEE_CATEGORY`. |
| `PUT` | `/api/v1/org/employee-categories/{id}` | Update/deactivate a category. |
| `GET` | `/api/v1/org/establishment-types` | List establishment types. |
| `POST` | `/api/v1/org/establishment-types` | Create `{ code, name, description?, active? }`; duplicate code returns `409 DUPLICATE_ESTABLISHMENT_TYPE`. |
| `PUT` | `/api/v1/org/establishment-types/{id}` | Update/deactivate an establishment type. |

Branch requests/responses add nullable `establishmentTypeId`,
`workingConditions` and `exemptionFlags`. Employee requests accept nullable
`employeeCategoryId`; employee summary/detail responses return
`employeeCategoryId`, `employeeCategoryCode` and `employeeCategoryName`.
Leave policy requests/responses add nullable `applicableEmployeeCategoryId`,
`applicableEstablishmentTypeId` and `applicableState`. Resolution matches
active effective-dated policies whose nullable criteria match the employee's
category, work-location branch state/establishment type and work location;
the most specific match wins (location+category > category > location >
default), with effective-from and creation order as tie-breakers. A policy
for each category can coexist for the same leave type. UI settings route:
`/dashboard/settings/labour-code`.





### Holiday calendar scope (V106, GAP-M3-04)

`GET /api/v1/attendance/holidays` accepts optional `from`, `to`,
`workLocationId`, `branchId`, `stateId`, `state` and `establishmentTypeId`
filters. Holiday create/update requests and responses add nullable
`applicableBranchId`, `applicableStateId`, `applicableState`,
`applicableEstablishmentTypeId` (plus `applicableBranchName` and
`applicableEstablishmentTypeName` in responses). A null scope criterion
matches every employee; non-null criteria must all match the employee's work
location, branch state/establishment type. Resolution precedence is location
> branch > state/establishment > tenant-wide. Duplicate active rows with the
same date and exact scope are rejected with `409 ATTENDANCE_HOLIDAY_DUPLICATE`;
different scopes may share a date. Holiday audit metadata includes scope ids
and state.

### Reports hub, muster roll and safe exports (V110, GAP-M9-01 / M9-02 / M5-02)

`GET /api/v1/reports` returns the report catalogue filtered by the caller's
permissions. `GET /api/v1/reports/{code}` returns a paged `ReportResponse`
(`code`, `title`, `description`, `from`, `to`, `columns`, `content`, `page`,
`size`, `totalElements`, `totalPages`) and `GET /api/v1/reports/{code}/export`
returns CSV (`format=csv`, default) or XLSX (`format=xlsx`). Codes:
`HEADCOUNT`, `JOINING_LEAVING`, `ATTENDANCE_REGISTER`, `LEAVE_UTILISATION`,
`OVERTIME`, `REGULARIZATION`, `SHIFT_ROSTER`, `DOCUMENT_EXPIRY`, `AUDIT`.
Filters: `from`, `to`, `branchId`, `departmentId`, `workLocationId`,
`shiftId`, `status`, `q`, `page`, `size` (max 100). Date ranges are capped at
366 days; exports are capped at 5000 rows. Tenant-wide permissions read the
whole tenant; team permissions (`EMPLOYEE_READ_TEAM`,
`ATTENDANCE_TEAM_READ`, `LEAVE_BALANCE_READ_TEAM`) read only the caller's
reporting chain; `AUDIT` requires `AUDIT_LOG_READ`. Every view audits
`REPORT_VIEWED` and every export audits `REPORT_EXPORTED`; exports also
neutralise spreadsheet formulas and sanitise filenames. Exported row values follow
the report column order; formula-prefixed text cells are written with a leading
apostrophe so spreadsheets treat them as text.

`GET /api/v1/attendance/muster` returns the monthly attendance grid (filters
`from`/`to` limited to one calendar month, `status`, `q`, `branchId`,
`departmentId`, `workLocationId`, `page`, `size`).
`GET /api/v1/attendance/muster/export` returns CSV/XLSX and audits
`ATTENDANCE_MUSTER_EXPORTED`. `GET /api/v1/audit/events/export` reuses the
shared export helper and audits `AUDIT_EXPORTED`. UI routes:
`/dashboard/reports` and `/dashboard/attendance/muster`.

### Employee document files (V111, GAP-M4-02)

- `POST /api/v1/employees/{employeeId}/documents/{documentId}/file` — multipart
  `file` upload (PDF/PNG/JPEG by declared type and magic bytes, max 5 MB).
  Replaces an existing file, validates the same employee read/manage scope as
  document metadata, stores a tenant-scoped generated key and audits
  `EMPLOYEE_DOCUMENT_FILE_UPLOADED` with IDs, content type and size only.
- `GET /api/v1/employees/{employeeId}/documents/{documentId}/file` — downloads
  the file with `Content-Disposition` and the original content type; tenant
  scoped.
- `DELETE /api/v1/employees/{employeeId}/documents/{documentId}/file` — removes
  the file row and blob and audits `EMPLOYEE_DOCUMENT_FILE_DELETED`.
- Document responses embed `file` metadata (`fileId`, `fileName`, `contentType`,
  `sizeBytes`, `uploadedAt`).
- `DocumentExpiryAlerts` scheduled job (`DOCUMENT_EXPIRY_ALERTS`) emits
  `DOCUMENT_EXPIRING`/`DOCUMENT_EXPIRED` notifications.

### Platform subscription changes and offboarding (V112–V114, GAP-M2-02 / M2-03 / M2-04)

- `POST /api/v1/platform/tenants/{tenantId}/subscription` — create-only initial
  assignment (PADM-006 / D5): validates an active plan and status, rejects a
  live subscription with `409 SUBSCRIPTION_ALREADY_EXISTS`, writes one
  `PLAN_ASSIGNED` history row and audited events.
- `POST /api/v1/platform/tenants/{tenantId}/subscription/change` — platform
  administrator changes a tenant's plan immediately (`planCode`, `reason`).
  Returns `409 PLAN_DOWNGRADE_BLOCKED` when live usage exceeds the target plan
  (employee or branch limit); both write paths serialize on a row lock, write a
  subscription history row, tenant and platform audit events
  (`SUBSCRIPTION_PLAN_CHANGED`) and a tenant admin notification.
- `GET /api/v1/platform/tenants/{tenantId}/subscription/history` — platform
  administrator lists subscription plan changes (newest first).
- Retired features: `API_ACCESS`, `API_CALLS_PER_MONTH` and `ADVANCED_REPORTS`
  are inactive and unpublished from plans; subscription responses list only
  active features and usage sync soft-deletes stale meters.
- `POST /api/v1/platform/tenants/{tenantId}/offboard` — schedules offboarding
  and keeps the tenant ACTIVE during the grace period so it can export its own
  data (PADM-001 / D11); records `TENANT_OFFBOARD_SCHEDULED`. The
  `OFFBOARDING_GRACE_EXPIRY` job suspends the tenant when the grace period ends.
  `GET .../offboarding` lists the tenant's requests.
- `POST /api/v1/platform/tenants/{tenantId}/offboarding/archive` — after the
  grace period, writes a metadata-only `TENANT_OFFBOARD_MANIFEST` archive file
  (schema version, row counts, checksums, non-personal file metadata and a
  tenant-owned export reference) and marks the request `ARCHIVED`
  (`TENANT_OFFBOARD_ARCHIVED`).
- `POST /api/v1/platform/tenants/{tenantId}/offboarding/purge` — permanent
  purge; returns `409 PURGE_DISABLED` unless `OFFBOARDING_PURGE_ENABLED=true`.
- `GET /api/v1/platform/tenants/{tenantId}/export` — platform administrator
  downloads a metadata-only manifest (`schemaVersion: platform-manifest/v1`,
  `purpose: METADATA_ONLY`, `counts`, `checksums`, `files`, `tenantExport`). It
  never returns employee, attendance, leave or document content.
- `POST /api/v1/tenant/export` — tenant administrator exports the caller's own
  tenant data and stores a `TENANT_SELF_EXPORT` reference file; audits
  `TENANT_EXPORT_REQUESTED` and `TENANT_EXPORT_COMPLETED`.
- `POST /api/v1/scheduler/jobs/OFFBOARDING_GRACE_EXPIRY/run` — suspends the
  calling tenant when its offboarding grace period has ended.

### Platform admin safety (PADM-011 / 016 / 020 / 024)

- `PATCH /api/v1/platform/tenants/{tenantId}/status` requires a non-blank
  `reason`. A call that repeats the current status is an idempotent no-op: no
  history row and no audit event. A real change records the reason in history
  and in audit metadata. The UI requires a reason and typed tenant name to
  confirm.
- Platform workflow templates accept and list only `LEAVE_REQUEST`;
  `ATTENDANCE_REGULARIZATION` is rejected with `400`.
- Global master create/update/deactivate/import actions emit
  `PLATFORM_MASTER_CREATED`, `PLATFORM_MASTER_UPDATED` (with
  `changedFields`, `before`, `after`), `PLATFORM_MASTER_DEACTIVATED` and
  `PLATFORM_MASTER_IMPORTED`.
- `/api/v1/platform/**` requires a platform role before request validation:
  anonymous callers get `401`, non-platform roles get `403`; shared read-only
  master list endpoints remain available to tenants.

### Change password, custom fields, roster and approval inbox (V116, GAP-M1-03 / M3-03 / M7-01 / M8-02)

- `POST /api/v1/auth/change-password` — signed-in tenant user changes their own
  password (`currentPassword`, `newPassword`). Wrong current password returns
  `400 INVALID_CURRENT_PASSWORD`; the shared password policy returns
  `400 WEAK_PASSWORD`. Every refresh token is revoked, a fresh refresh cookie is
  issued, `AUTH_PASSWORD_CHANGED` is audited and a security notice email is sent
  as best effort. Platform administrators receive `403 FORBIDDEN`. The UI dialog
  is on `/dashboard/my-profile`.
- `GET /api/v1/org/custom-fields` — lists tenant custom field definitions.
  `POST /api/v1/org/custom-fields`, `PUT /api/v1/org/custom-fields/{customFieldId}`
  and `DELETE /api/v1/org/custom-fields/{customFieldId}` create, update and
  deactivate definitions (`ORG_PROFILE_WRITE` or `TENANT_SETTINGS_MANAGE`).
  Types are `TEXT`, `NUMBER`, `DATE`, `SELECT` (options list) and `BOOLEAN`;
  keys are unique uppercase identifiers. Audit actions:
  `CUSTOM_FIELD_CREATED`, `CUSTOM_FIELD_UPDATED`, `CUSTOM_FIELD_DEACTIVATED`.
  Deactivation keeps stored employee values. Employee create/update accept
  `customFields` keyed by `fieldKey`; employee detail responses return
  `customFields`. Validation errors: `CUSTOM_FIELD_REQUIRED`,
  `CUSTOM_FIELD_INVALID`, `CUSTOM_FIELD_UNKNOWN`. `HEADCOUNT` report columns and
  exports add active custom fields as `cf_<FIELD_KEY>`. UI lives at
  `/dashboard/settings/custom-fields` and the employee form/profile.
- `POST /api/v1/shifts/assignments/bulk` — assigns one shift to selected
  employees (`employeeIds`) or a department/work-location/team filter for a date
  range. All-or-nothing: conflicts return `applied: 0` with per-row `errors`
  (`employeeId`, `employeeCode`, `errorCode`, `message`) and reuse overlap,
  work-location/department restriction and auto-close rules.
  `GET /api/v1/shifts/roster` returns `entries` per employee and date for a
  range of up to 62 days (`ROSTER_RANGE_TOO_LONG` above that), resolving approved
  swaps, rotations and plain assignments with approved leave and holiday
  overlays. `SHIFT_ASSIGNMENT_READ` reads the whole tenant;
  `SHIFT_ROSTER_TEAM_READ` (added for `MANAGER` in V116) limits the roster to the
  manager's reporting chain and led-team members. UI:
  `/dashboard/shifts/roster`.
- `GET /api/v1/approvals/pending` — unified pending approvals inbox across
  `LEAVE`, `REGULARIZATION`, `OVERTIME` and `SHIFT_SWAP`. Supports `type`, `page`,
  `size`, `sort` (`submittedAt`, `type`, `employeeName`, `date`) and `direction`.
  Returns `items`, paging and `counts` per type. Each source uses its existing
  review permission (`LEAVE_REQUEST_APPROVE`,
  `ATTENDANCE_REGULARIZATION_REVIEW`, `ATTENDANCE_WRITE`/regularization review,
  `SHIFT_SWAP_REVIEW`); a caller with none receives `403 FORBIDDEN`. Team-scoped
  reviewers only see their team, self-review items are excluded, and each item
  carries a deep link to its review page. UI: `/dashboard/approvals`.

### Onboarding, profile change requests, letters and PWA/a11y (V117–V119, GAP-M4-04 / M4-05 / M4-06 / M11-01 / M11-02)

- `GET /api/v1/org/onboarding-template` lists active onboarding template items
  ordered by `sortOrder`. `POST /api/v1/org/onboarding-template/items`,
  `PUT /api/v1/org/onboarding-template/items/{itemId}` and
  `DELETE /api/v1/org/onboarding-template/items/{itemId}` manage items
  (`EMPLOYEE_WRITE` or `TENANT_SETTINGS_MANAGE`; list also readable with
  employee/org-profile read permissions). Each item has `title`, `category`
  (`DOCUMENT`, `IT`, `INDUCTION`, `PROBATION`, `HR`, `GENERAL`), optional
  `description`, `ownerName`, `defaultOwnerRole`, `dueDaysOffset` and
  `sortOrder`. `GET /api/v1/employees/{employeeId}/onboarding` returns total,
  pending, completed and waived counts plus `tasks` for the employee (self,
  team and read/write scopes enforced). `POST .../onboarding/tasks` adds an
  ad-hoc task and `PUT .../onboarding/tasks/{taskId}` sets status
  `PENDING`/`COMPLETED`/`WAIVED`; ad-hoc task creation, completion and
  reopening are audited (`ONBOARDING_TASK_CREATED`,
  `ONBOARDING_TASK_COMPLETED`, `ONBOARDING_TASK_REOPENED`) and create/completion
  notifies the employee, manager and HR. Template item audit actions:
  `ONBOARDING_TEMPLATE_ITEM_CREATED`, `ONBOARDING_TEMPLATE_ITEM_UPDATED`,
  `ONBOARDING_TEMPLATE_ITEM_DELETED`. When no template items exist, employee
  create instantiates the default four-task checklist; automatic instantiation
  emits no per-task audit or notification (it is covered by the
  `EMPLOYEE_CREATED` event). UI: `/dashboard/settings/onboarding` and the
  employee Onboarding tab / My Profile panel.
- `GET /api/v1/employees/{employeeId}/change-requests` lists an employee's
  profile change requests. `POST /api/v1/employees/{employeeId}/change-requests`
  submits one with a whitelisted `fieldName` (`personalEmail`, `contactNumber`,
  `qualification`, `dateOfBirth`, `profilePhotoUrl`), `newValue`, optional
  `reason` and `supportingDocumentId` (must belong to the employee). Self or
  HR/manager scoped callers may submit. `GET /api/v1/employee-change-requests`
  lists the review queue with optional `status` filter
  (`EMPLOYEE_WRITE` or `EMPLOYEE_CHANGE_REQUEST_REVIEW`; managers see team
  scope). `POST /api/v1/employee-change-requests/{requestId}/approve` applies
  the validated new value, updates the employee, writes lifecycle history
  event `PERSONAL_DETAILS`, audits `EMPLOYEE_CHANGE_REQUEST_APPROVED` and
  notifies; `.../reject` audits and notifies without changing the profile;
  `.../cancel` cancels a pending request. A requester cannot review their own
  request (`403 SELF_APPROVAL_FORBIDDEN`). Other errors:
  `CHANGE_REQUEST_INVALID_STATE`. UI: `/dashboard/employee-change-requests` and
  the My Profile "Request a profile change" dialog.
- `GET /api/v1/org/letter-templates`, `POST /api/v1/org/letter-templates`,
  `PUT /api/v1/org/letter-templates/{templateId}` and
  `DELETE /api/v1/org/letter-templates/{templateId}` manage letter templates
  (`TENANT_SETTINGS_MANAGE` for writes; reads also allow employee read/write).
  `letterType` is `OFFER`, `EXPERIENCE`, `RELIEVING` or `GENERAL`; merge fields
  are `{{employeeName}}`, `{{employeeCode}}`, `{{officialEmail}}`,
  `{{designation}}`, `{{department}}`, `{{dateOfJoining}}`, `{{companyName}}`
  and `{{issueDate}}`; unknown fields return `400 LETTER_MERGE_FIELD_UNKNOWN`.
  `POST /api/v1/employees/{employeeId}/letters` generates a letter PDF from a
  template, stores it in `sys_files` as an `EMPLOYEE_DOCUMENT`, creates an
  `emp_employee_documents` row and audits `LETTER_GENERATED`. `GET
  /api/v1/employees/{employeeId}/letters` lists letters; `GET
  .../letters/{letterId}/file` downloads the PDF (`application/pdf`); `POST
  .../letters/{letterId}/send` moves `GENERATED` to `SENT`, audits
  `LETTER_SENT` and notifies the employee; `POST .../acknowledge` lets the
  employee self-acknowledge a `SENT` letter (`ACKNOWLEDGED`, audited
  `LETTER_ACKNOWLEDGED`, notifies HR/admins). Invalid transitions return
  `409 LETTER_INVALID_STATE`. Template audit actions:
  `LETTER_TEMPLATE_CREATED`, `LETTER_TEMPLATE_UPDATED`,
  `LETTER_TEMPLATE_DELETED`. UI: `/dashboard/settings/letter-templates` and the
  employee Letters tab / My Profile panel.
- PWA (GAP-M11-01): `frontend/public/manifest.webmanifest`, install icons
  `/brand/pwa-icon-192.png` and `/brand/pwa-icon-512.png`, and
  `frontend/public/sw.js`. The service worker precaches only static shell
  assets, never intercepts `/api/` requests, caches only same-origin static
  assets at runtime, and falls back to `/index.html` for offline navigations.
  The offline status banner and install prompt are in
  `frontend/src/pwa/PwaStatus.tsx`; the service worker is registered in
  production builds only.
- Accessibility (GAP-M11-02): `frontend/e2e/accessibility.spec.ts` runs axe-core
  WCAG 2.0/2.1 A and AA rules on key public and authenticated routes and fails
  on serious or critical violations; the dedicated CI step is in
  `.github/workflows/e2e.yml`. Target and exceptions are documented in
  `docs/ACCESSIBILITY.md` (WCAG 2.1 AA, no current exceptions).
- Notification preferences (GAP-M8-03): `GET/PUT /api/v1/notifications/preferences`
  reads and updates the caller's per-category channel choices for `LEAVE`,
  `OVERTIME`, `ATTENDANCE`, `SHIFT`, `EMPLOYEE`, `ONBOARDING` and `WORKFLOW`
  (channels `IN_APP`, `EMAIL`). `GET/PUT /api/v1/notifications/preferences/defaults`
  reads and updates tenant defaults (`TENANT_SETTINGS_MANAGE`). Rows are stored
  per user or as tenant-default in `notif_preferences`; updates audit
  `NOTIFICATION_PREFERENCES_UPDATED`.
- Global search (GAP-M8-05): `GET /api/v1/search?q=` searches permitted
  employees, leave requests, attendance regularizations, overtime requests and
  shift swaps. The query is capped at 100 characters (`400
  SEARCH_QUERY_TOO_LONG`) and results at 30 items. Scope is tenant-wide, team or
  self based on the caller's permissions; each item carries a `deepLink`. The
  header search box uses this endpoint.
- Sessions (GAP-M1-04): `GET /api/v1/auth/sessions` lists active refresh-token
  sessions for the caller with `sessionId`, timestamps and current-session flag;
  `DELETE /api/v1/auth/sessions/{sessionId}` revokes one other session and
  `POST /api/v1/auth/sessions/revoke-all` revokes all sessions, issuing a fresh
  refresh cookie. Revoking a session audits `AUTH_SESSION_REVOKED`.
- Custom tenant roles (GAP-M1-05): `POST /api/v1/tenant/roles`, `PUT
  /api/v1/tenant/roles/{roleCode}`, `PUT /api/v1/tenant/roles/{roleCode}/permissions`,
  `DELETE /api/v1/tenant/roles/{roleCode}`, `GET
  /api/v1/tenant/roles/permission-catalog` and `PUT
  /api/v1/tenant/users/{userId}/role` manage custom roles and assignment
  (`TENANT_SETTINGS_MANAGE`). Built-in roles return `403 SYSTEM_ROLE_IMMUTABLE`;
  granting a permission the caller lacks returns `403
  PERMISSION_CEILING_EXCEEDED`; custom role codes are tenant-unique (V121).
  Audit actions: `ROLE_CREATED`, `ROLE_UPDATED`, `ROLE_PERMISSIONS_UPDATED`,
  `USER_ROLE_CHANGED`.
- Platform audit export (GAP-M10-06): `GET /api/v1/platform/audit/events/export`
  returns platform-only audit rows as CSV (`PLATFORM_ADMIN`), capped at 5,000
  rows, and records `AUDIT_EXPORTED`. The tenant export remains `GET
  /api/v1/audit/events/export`; both audit pages expose an Export CSV button.
- Organization logo (GAP-M3-01): `POST /api/v1/org/profile/logo` (multipart
  `file`, `ORG_PROFILE_WRITE`) accepts PNG, JPEG or WebP up to 2 MB, checks magic
  bytes (`400 INVALID_LOGO_TYPE`, `400 LOGO_TOO_LARGE`), stores it in `sys_files`
  as `ORG_LOGO`, replaces and soft-deletes the previous logo, audits
  `ORG_PROFILE_LOGO_UPDATED` and returns the profile with `logoUrl`. `GET
  /api/v1/org/profile/logo/{fileId}` (`ORG_PROFILE_READ`) serves the bytes
  tenant-scoped (cross-tenant returns `404`). The organization profile page has
  an upload control and preview.
- Employee photo (GAP-M4-03): `POST /api/v1/employees/{id}/photo` (multipart
  `file`, `EMPLOYEE_WRITE`) accepts PNG, JPEG or WebP up to 2 MB, checks magic
  bytes, replaces and cleans up the previous photo, audits
  `EMPLOYEE_PHOTO_UPDATED`; `GET /api/v1/employees/{id}/photo/{fileId}`
  (`EMPLOYEE_READ` plus access guard) serves bytes tenant-scoped with
  `nosniff`.
- Work location IP allow-list (GAP-M5-01): `org_work_locations.ip_allowlist`
  stores comma-separated IP/CIDR entries. Self check-in/out resolves the client
  IP and returns `403 ATTENDANCE_NETWORK_NOT_ALLOWED` when the location has a
  list and the IP is not allowed; HR manual entry is unaffected.
- Optional holidays (GAP-M6-03): holidays have `holidayType`
  (`PUBLIC`, `OPTIONAL`, `RESTRICTED`). `GET /attendance/holidays/optional`,
  `POST /attendance/holidays/{id}/select` and
  `DELETE /attendance/holidays/{id}/select` manage employee selections; holiday
  resolution for leave working days, calculation summary, muster, auto-absent
  and overtime honours selections.
- Manual comp-off (GAP-M6-08): `POST /api/v1/leave/balances/{employeeId}/comp-off`
  (`LEAVE_BALANCE_ADJUST`) accepts `{days, reason, effectiveDate, expiryDate}`.
  Positive days only, expiry not before effective date, same-date duplicate
  returns `409 COMP_OFF_ALREADY_GRANTED`; posts a manual `ACCRUAL` ledger row,
  reconciles the balance, audits `COMP_OFF_ADJUSTED` and notifies the employee.
- Scheduled reports (GAP-M9-03): `GET/POST /api/v1/reports/schedules`,
  `PUT/DELETE /api/v1/reports/schedules/{scheduleId}` and
  `POST /api/v1/reports/schedules/{scheduleId}/run-now` require
  `SCHEDULER_JOB_RUN`. Report code must exist in the catalogue, format is CSV
  or XLSX, frequency DAILY/WEEKLY/MONTHLY, and each recipient must be an active
  user of the same tenant. Runs render the report, enqueue `notif_outbox` rows
  and audit `REPORT_SCHEDULE_RUN`; the hourly `REPORT_SCHEDULE_RUN` job runs
  due schedules.
- Migration history: V120 adds notification preferences and future audit
  actions; V121 adds `uq_iam_roles_tenant_code`; V122 extends `sys_files`
  `owner_type` with `ORG_LOGO`; V123 adds `EMPLOYEE_PHOTO`; V124 adds
  `org_work_locations.ip_allowlist`; V125 adds optional holidays; V126 adds
  `COMP_OFF_ADJUSTED`; V127 adds `sys_report_schedules`, `REPORT_SCHEDULE_RUN`
  and report schedule audit actions.



### Platform operator security contract (PADM-002 to PADM-005)

- Platform login (`POST /api/v1/auth/login`) returns either a normal MFA
  challenge (`mfaRequired=true`) or, for an operator without confirmed MFA, a
  pending token with `mfaEnrollmentRequired=true` and
  `roles=["PLATFORM_MFA_PENDING"]`; no refresh cookie is set in the pending
  case. Enrolling requires `POST /api/v1/auth/mfa/enroll` then
  `POST /api/v1/auth/mfa/verify` with the pending bearer token.
- Completed platform login (`POST /api/v1/auth/mfa/challenge`) sets the
  rotating `polar_refresh_token` HttpOnly SameSite=Strict cookie and returns
  role claims (`PLATFORM_ADMIN` + `PLATFORM_OWNER` for Owner, or
  `PLATFORM_<ROLE>` for the other roles).
- `POST /api/v1/auth/refresh`, `/logout`, `/change-password`,
  `/sessions`, `/sessions/{id}` and `/sessions/revoke-all` support both tenant
  users and platform operators. Platform session rotation and reuse detection
  use `polar_sys.sys_platform_refresh_tokens`; reuse audits
  `AUTH_REFRESH_REUSED`.
- `POST /api/v1/auth/step-up` accepts `{code}` (TOTP or recovery code) and
  returns `{stepUpToken, expiresInSeconds}`. Platform mutations listed in the
  audit report §5.3 require header `X-Step-Up-Token`. Step-up success/failure
  audit `AUTH_STEP_UP_SUCCESS` / `AUTH_STEP_UP_FAILED`.
- Owner-only operator API under `/api/v1/platform/operator-users`:
  list, create (`201`), patch role/display name, disable, enable,
  reset-password, reset-mfa and unlock (`204` for actions). Errors:
  `409 LAST_OWNER`, `409 OPERATOR_EMAIL_EXISTS`, `400 SELF_DISABLE_NOT_ALLOWED`,
  `400 SELF_RESET_NOT_ALLOWED`, `404 OPERATOR_NOT_FOUND`.
- The platform authorization filter returns `403 MFA_REQUIRED` for pending or
  MFA-disabled operators, `403 FORBIDDEN` for a role outside the §5.3 matrix
  and `403 STEP_UP_REQUIRED` / `403 INVALID_STEP_UP_TOKEN` for missing or bad
  step-up confirmation.
- Migration V131: `sys_platform_users.role`, `sys_platform_refresh_tokens`
  and new audit actions (`AUTH_STEP_UP_SUCCESS`, `AUTH_STEP_UP_FAILED`,
  `AUTH_REFRESH_REUSED`, `PLATFORM_OPERATOR_INVITED/UPDATED/DISABLED/ENABLED/
  PASSWORD_RESET/UNLOCKED`).

- Migration V135: RLS policies for platform announcement deliveries, contact log, support requests and support request notes (platform flag for operators, tenant-scoped reads for tenants).
- Migration V136: `PLATFORM_MFA_OPTIONAL` platform audit action recorded at startup when `APP_PLATFORM_MFA_REQUIRED=false`; no API shape change.
- Migration V137: subscription trial enforcement adds `tenant_subscription_requests`, `trial_reminder_stage`, `trial_expiry_recorded`, subscription audit actions and the `SUBSCRIPTION_TRIAL_REMINDER` job.
- Migration head V146: V146 changes the default employee-code prefix to `POL`. V145 adds G-11 auto-pay mandates and debits, the `billing.autopay_enabled` flag (default off), RLS and audit actions. V142 adds DEMO/LIVE billing books, ledger, events, alerts, settlements, write-offs, period close and price versions; V143 adds the billing reconcile scheduled job; V144 adds `BILLING_PRICE_CHANGE_NOTICE` and `COMPLIANCE_REVIEW_SIGNED` to the audit action allowlist, a unique `(tenant_id, gateway_refund_id)` key on credit notes and re-asserts the V143 job allowlist. V139 adds tenant billing endpoints (`/api/v1/tenant/billing/**`, `/api/v1/platform/billing/**`, public `/api/v1/billing/webhooks/razorpay`); V140 adds Owner-only legal review sign-off endpoints (`/api/v1/platform/compliance/reviews/**`) and corrected breach clocks (board notification without delay, detailed report within 72 hours); V141 adds `test_mode` to billing orders, invoices, credit notes and subscriptions, TEST document serial sequences and TEST document titles. Earlier V138 breach incidents link one or more affected tenants through `priv_breach_incident_affected_tenants`; API fields change from `affectedTenantId` to `affectedTenantIds`.
- Migration V134: platform IP allowlist settings (`security.ip_allowlist_enabled` default false, `security.ip_allowlist` comma-separated IP/CIDR; empty list or lookup error fails safe to avoid lockout; blocked requests return `403 IP_NOT_ALLOWED`).
- Migration V133: breach regulatory clocks (CERT-In 6 h, DPDP initial/72 h), escalation reminder level, audited evidence export and `BREACH_EVIDENCE_EXPORTED` audit action.
- Migration V132: platform settings seeds, announcements/delivery/contact-log/support-request tables, breach affected-tenant column, and audit actions for settings, announcements, contact log, support requests and compliance clocks.


### Platform settings, support, health and compliance APIs (PADM-007, 009, 010, 012, 019, 021, 023)

- `GET/PUT /api/v1/platform/settings` reads/updates allow-listed settings;
  `PUT` requires Owner + `X-Step-Up-Token`. Returns current values, masked
  secret status, allow-listed keys and a pending-legal-review notice.
- `GET /api/v1/platform/tenants` accepts `q`, `status`, `planCode`, `page`
  and `size`; each row adds `planCode`, `planStatus`, `trialEndsAt`,
  `trialDaysRemaining` and `onboardingStatus`. `GET /api/v1/platform/tenants/{id}`
  returns metadata-only tenant 360 (`tenant`, `subscription`, `usage`,
  `offboarding`).
- `GET /api/v1/platform/dashboard/billing` returns `byStatus` and `byPlan`
  separately plus explicit `activeTenantCount` and `suspendedTenantCount`;
  `GET /api/v1/platform/dashboard` adds trial/past-due counts, trials
  expiring within 7 days, near-limit features, failed jobs, open incidents,
  onboarding-incomplete count and an `actionsNeeded` list.
- `GET /api/v1/platform/audit/events` and `/export` accept `from`, `to`,
  `action`, `entityType`, `entityId`, `actorUserId`, `tenantId`, `q`.
- `GET/POST /api/v1/platform/announcements`, `POST /{id}/send`,
  `GET /api/v1/tenant/announcements`; `GET/POST /api/v1/platform/contact-log`;
  `GET/POST/PATCH /api/v1/platform/support-requests` and `POST /{id}/notes`;
  `GET/POST /api/v1/tenant/support-requests`. All carry the personal-data
  warning.
- `GET /api/v1/platform/health` and `/operations` return metadata-only
  component, scheduler, mail outbox, failed-job and incident health.
- `PUT /api/v1/platform/privacy/retention` remains the retention-floor API;
  `GET/POST /api/v1/platform/features` and `/features/{id}` remain the
  feature catalog API; `GET /api/v1/platform/masters/broadcast-capabilities`
  lists all global master kinds with supported flags and reasons; `POST
  /api/v1/platform/masters/{master}/broadcast` supports the two Pattern A
  masters (`EMPLOYMENT_TYPES`, `LEAVE_TYPES`/`LEAVE_CATEGORIES`), returns a
  reason for unsupported live-reference masters, supports `dryRun=true`
  preview and returns scanned/updated/inserted/failure results.

### Subscription trial enforcement and plan requests (Task 2, V137)

- `GET /api/v1/tenant/subscription/status` returns `locked`, `status`,
  `planCode`, `planName`, period dates, `trialEndsAt`, `trialDaysRemaining`
  and `trialExpired`. Any authenticated tenant user may read it. Trial expiry
  is evaluated on every request in IST (`Asia/Kolkata`); an expired trial with
  no `ACTIVE` subscription locks the tenant. The first blocked request records
  `SUBSCRIPTION_TRIAL_EXPIRED` once and leaves all tenant data intact.
- While locked, only login, logout, account security, notifications,
  announcements, viewing/requesting a plan, profile and privacy data export or
  erasure rights remain available. All other tenant API routes return
  `403 SUBSCRIPTION_REQUIRED`.
- `GET /api/v1/tenant/subscription/plans` lists paid plans available for
  request (`TENANT_SETTINGS_MANAGE`). `GET/POST
  /api/v1/tenant/subscription/requests` lists and creates a plan request
  (`201`; `409 SUBSCRIPTION_REQUEST_PENDING` while one is pending,
  `400 PLAN_NOT_AVAILABLE` for an unknown plan, `400 PLAN_NOT_SUBSCRIBEABLE` for a
  non-paid plan).
- `GET /api/v1/platform/subscription-requests` lists tenant requests for
  platform Owner/Billing, optionally filtered by `status` and `tenantId`.
  `POST /api/v1/platform/subscription-requests/{requestId}/approve` activates
  the requested paid plan for 30 days and requires step-up; `POST
  /api/v1/platform/subscription-requests/{requestId}/reject` closes the
  request. Approval and rejection write tenant and platform audit events and
  notify the tenant administrators.
- The `SUBSCRIPTION_TRIAL_REMINDER` job sends 7/3/1-day reminders once per
  stage. Scheduled reports are skipped for locked tenants.

## Billing and Legal Review Endpoints (V139–V145)

All money is integer paise and every amount is calculated on the server.
Billing is prepaid (monthly or annual); `RAZORPAY_KEY_ID`,
`RAZORPAY_KEY_SECRET` and `RAZORPAY_WEBHOOK_SECRET` are environment-only.
Live payments stay disabled until `billing.settings_confirmed=true` and the
supplier settings are complete. Razorpay test-mode keys (`rzp_test_`) enable
Razorpay Checkout without `billing.settings_confirmed` or CA/supplier details in
non-prod environments; test-mode orders and documents are marked `testMode`
and `TEST` (test serials, TEST titles), and stay out of real invoice serials,
MRR and the GST register. Test keys are refused at startup in `prod`; live keys
(`rzp_live_`) are refused outside `prod` or without the owner switch
`app.billing.live-enabled=true`, and in `prod` they are accepted only after LIVE
mode, confirmed real supplier settings with dummy values removed and the owner
switch are set. Simulated payments are
off by default and are allowed only when `BILLING_SIMULATION_ENABLED=true` with
an explicit `BILLING_SIMULATED_SECRET` (no default secret); startup refuses
simulation in `prod`. Without a gateway and without explicit simulation the
gateway mode is `NONE`: online orders are refused and the tenant can pay only
by offline bank transfer recorded by the platform.

### Tenant endpoints (`TENANT_SETTINGS_MANAGE`; allowed while locked)

| Method | Path | Notes |
| --- | --- | --- |
| GET | `/api/v1/tenant/billing/config` | Tax enabled, gateway mode (`RAZORPAY`, `SIMULATED` or `NONE`), `simulationEnabled`, `testMode`, live-payment flag and supplier settings (never keys) |
| GET/PUT | `/api/v1/tenant/billing/profile` | Billing profile: legal name, address, state, optional GSTIN; audited `BILLING_PROFILE_UPDATED` |
| POST | `/api/v1/tenant/billing/quote` | Server quote for `planCode` + `billingCycle` (`MONTHLY`/`ANNUAL`), pro-rated upgrade, downgrade date |
| POST | `/api/v1/tenant/billing/orders` | Creates a pending order (`testMode=true` with test keys); rejects tampered `amountPaise` with `400 AMOUNT_MISMATCH`; a downgrade returns `orderStatus=SCHEDULED`; without a gateway returns `409 ONLINE_PAYMENT_UNAVAILABLE` (offline payment only) |
| POST | `/api/v1/tenant/billing/orders/{orderId}/verify` | Verifies HMAC-SHA256 `order|payment` signature (Razorpay key secret, or simulated secret only when simulation is explicitly enabled) and, for Razorpay, the captured payment via the gateway API; audited `BILLING_PAYMENT_CAPTURED` |
| POST | `/api/v1/tenant/billing/orders/{orderId}/simulate` | Simulated payment; refuses with `403 SIMULATION_DISABLED` unless `BILLING_SIMULATION_ENABLED=true` (default false), and `403 LIVE_PAYMENTS_ENABLED` while live payments are enabled |
| GET | `/api/v1/tenant/billing/payments` | Payment history |
| GET | `/api/v1/tenant/billing/invoices`, `/invoices/{id}`, `/invoices/{id}/pdf` | Invoices and PDF download; another tenant's id returns `404 INVOICE_NOT_FOUND` |
| GET | `/api/v1/tenant/billing/credit-notes` | Credit notes issued against refunds |
| GET | `/api/v1/tenant/billing/payment-attempts` | Failed payment attempts for the tenant |
| POST | `/api/v1/tenant/billing/cancel` | Schedules cancellation at period end with a reason; audited `SUBSCRIPTION_CANCELLATION_SCHEDULED` |
| POST | `/api/v1/tenant/billing/invoices/{invoiceId}/email` | Emails the invoice to the billing profile email; audited `BILLING_INVOICE_EMAILED` |
| GET | `/api/v1/tenant/billing/ledger`, `/ledger/export` | Tenant ledger summary (trial balance, deferred revenue, AR ageing, cash position) and CSV export; DEMO exports are marked `DEMO - NOT A TAX INVOICE` |

### Public webhook

- `POST /api/v1/billing/webhooks/razorpay` — no bearer token; the
  `X-Razorpay-Signature` HMAC-SHA256 is checked over the raw body before JSON
  parsing. Events are de-duplicated by `(gateway, event_id)` in
  `polar_sys.billing_webhook_events`, tolerate out-of-order delivery and are
  acknowledged (`200`) even when ignored or failed so the gateway does not
  retry forever. The handler processes `order.paid` and `payment.captured`
  (activate the subscription exactly once; duplicates and out-of-order events
  are ignored), `payment.failed` (failure audit only; a later capture still
  works) and `refund.*` (for example `refund.processed`, which syncs a dashboard
  refund into one credit note per gateway refund id). All other events are
  recorded and ignored. A webhook whose book mode does not match the order or
  the current billing mode returns `400 WEBHOOK_MODE_REJECTED` and raises
  `WEBHOOK_MODE_MISMATCH`. Invalid signatures return `400 INVALID_SIGNATURE`
  and audit `BILLING_WEBHOOK_REJECTED`.

### Platform endpoints (`/api/v1/platform/billing`, `/api/v1/platform/compliance/reviews`)

- Read (`OWNER`, `BILLING`, `AUDITOR`): `GET /platform/billing/summary`
  (MRR from real paid ACTIVE subscriptions; annual price / 12),
  `GET /payments`, `GET /invoices`, `GET /credit-notes`, `GET /overdue`,
  `GET /gst-register` (CSV of real invoices and credit notes; TEST documents are
excluded). MRR also excludes test-mode subscriptions.
  `GET /platform/billing/ledger` (trial balance, deferred revenue, AR ageing,
  MRR movement, cash position for `bookMode=DEMO|LIVE`), `GET /ledger/export`,
  `GET /payment-attempts`, `GET /gst-register`, `GET /gstr-1`, `GET /gstr-3b`
  (CSV summaries marked DEMO in DEMO mode), `GET /e-invoice/status` (disabled
  extension point), `GET /events` (outbox queue, optional `status`, `tenantId`)
  and `GET /alerts` (open billing alerts).
- Write (`OWNER`, `BILLING`, step-up required):
  `POST /platform/billing/offline-payments` (reference, paidOn, optional net
  amount and TDS; invoice total = net + TDS), `POST /platform/billing/refunds`
  (partial or full; creates an immutable credit note), `POST
  /platform/billing/reconcile` (checks pending Razorpay orders via the
  gateway API; reports honestly when keys are absent),
  `POST /platform/billing/tenants/{tenantId}/cancel` (period-end cancellation
  with reason), `POST /platform/billing/events/{eventId}/replay`,
  `POST /platform/billing/events/process`, `POST /platform/billing/alerts/{alertId}/ack`,
  `POST /platform/billing/invoices/{invoiceId}/email`, `POST
  /platform/billing/ledger/recognize`, `/ledger/period-close`,
  `/ledger/backfill`, `/settlements` and `/write-offs`.
- Legal review sign-off: read by `OWNER`, `COMPLIANCE`, `AUDITOR` — `GET
  /platform/compliance/reviews/status` returns `NO_SIGNOFF`,
  `SIGNED_CURRENT` or `PENDING_REVIEW`, the current wording hash and the
  append-only history; `GET /{signoffId}/document` downloads the signed
  document. `POST /platform/compliance/reviews` (multipart: reviewerName,
  organisation, reviewDate, versionReviewed, document) is **Owner-only** with
  step-up, stores the document, audits `COMPLIANCE_REVIEW_SIGNED` and returns
  the record. A later change to the legal notice wording or breach-clock
  settings changes the hash and returns the status to `PENDING_REVIEW`.
- Lock/lifecycle: an ACTIVE paid subscription stays unlocked until
  `currentPeriodEnd` (IST), then evaluates as `PAST_DUE` with 7 days' grace and
  locks with `403 SUBSCRIPTION_REQUIRED` after grace. The state is computed on
  each request; scheduled downgrades are applied on the first request at or
  after the effective date. Paid-period reminders at 7/3/1 days use the
  existing `SUBSCRIPTION_TRIAL_REMINDER` job (`SUBSCRIPTION_PAYMENT_REMINDER_{n}`).

### Auto-pay endpoints (V145)

- `GET /api/v1/tenant/billing/autopay` returns the feature flag, active
  mandate (status, method, max amount, frequency, consent actor/time), next
  debit, recent debits, consent text and cancel instructions.
- `POST /api/v1/tenant/billing/autopay/enable` (permission
  `TENANT_SETTINGS_MANAGE`) requires explicit `consent=true`, monthly plan and
  TEST keys. It creates a gateway customer and a Rs 1 authorisation order and
  stores a `PENDING` mandate. Charges above Rs 15,000 including tax are
  refused. LIVE keys are refused with `409 AUTOPAY_TEST_MODE_ONLY`.
- `POST /api/v1/tenant/billing/autopay/cancel` cancels future debits under
  the mandate immediately, requests gateway token cancel and keeps the
  subscription unchanged.
- `GET /api/v1/platform/billing/mandates` lists mandates for the platform.
- `GET /api/v1/platform/billing/autopay-debits` lists auto-pay debits and
  failed debits.
- `POST /api/v1/platform/billing/autopay-debits/{debitId}/refund-late` records
  an owner-reviewed full refund with a credit note for a late auto-pay success
  after a manual payment.
- Webhooks `token.confirmed`, `token.rejected`, `token.paused`,
  `token.cancelled` and `token.expired` update the mandate state; duplicate
  and out-of-order events are idempotent and cannot reopen a terminal state.
