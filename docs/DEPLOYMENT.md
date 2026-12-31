# Deployment

This guide covers the initial production release of Polar HRMS: one Spring
Boot backend, one React/Vite frontend, and one PostgreSQL 17 database. The
architecture is a modular monolith; there is no Kubernetes, Helm, cloud
template, cache, or message broker in this release.

## Prerequisites

- Java 21
- Node.js 22 for building the frontend
- PostgreSQL 17 with `pg_dump` and `pg_restore` on the operator host
- A reverse proxy that terminates TLS (recommended) or certificate/key files
  for Spring TLS
- SMTP credentials for transactional email
- A strong `APP_PLATFORM_ADMIN_PASSWORD` supplied as a runtime secret

## Database roles

Two roles are required:

- `polar_app` - Flyway and administrative migration role. It owns the
  schemas and seeds reference data.
- `polar_runtime` - the application connection. It is `NOSUPERUSER
  NOBYPASSRLS`; forced row-level security applies to every tenant table.

`APP_DB_RUNTIME_PASSWORD` must match the password set for `polar_runtime` by
the migrations and must not be reused for `polar_app`.

## Configuration

The canonical environment templates are:

- Root `.env.example` - settings shared by the backend and database:
  `DB_USERNAME`, `DB_PASSWORD`, `APP_DB_RUNTIME_USERNAME`,
  `APP_DB_RUNTIME_PASSWORD`, `APP_STORAGE_ROOT`, `DB_PORT`, `BACKEND_PORT`,
  `FRONTEND_PORT` and `MANAGEMENT_PORT`. Copy it to `.env`. Approved isolated
  defaults are `5440`, `18080`, `15173` and `19090` respectively.
- `backend/.env.example` - backend-only runtime settings: core, `DB_URL`,
  auth and encryption, platform admin and MFA, mail, retention, scheduler,
  rate limit, monitoring/TLS, billing and demo. Required variables are active
  and empty or placeholders; optional variables are commented out with their
  real default. Copy it to `backend/.env`.
- `database/.env.example` - database-only and backup/restore tooling settings
  (`PGHOST`, `PGDATABASE`, `BACKUP_DIR`, `RESTORE_STORAGE_DIR`). Copy it to
  `database/.env`. `PGPORT` is derived from the shared `DB_PORT`;
  `PGPASSWORD` and `PGUSER` are derived from the shared `DB_PASSWORD` and
  `DB_USERNAME`; do not store copies.
- `frontend/.env.example` - browser build variables only (`VITE_*`, no secrets).
  Set `VITE_API_BASE_URL` to the deployed API base URL before building. Copy
  it to `frontend/.env`.

Each variable lives in exactly one file. The launchers, `LocalEnvLoader`,
`check-env`, Docker Compose (through the launcher's `--env-file` flags),
`database/backup.sh` and `database/restore.sh` load the root `.env` as the
fallback. Precedence is: process environment, then the module file
(`backend/.env`, `database/.env` or `frontend/.env`), then root `.env`.
If a shared variable appears in two files with different values, the check
fails and names only the variable, never its value.

Copy the templates to untracked `.env` files, or supply values in
an orchestrator/secret manager. Do not commit any real `.env` file, CSV key
export or secret. Startup fails fast when a required variable is missing or
invalid and names the variable without its value. `APP_ENCRYPTION_MASTER_KEY`
is mandatory in every profile and the committed development encryption key is
refused everywhere. Under `prod`, documented placeholders are also refused for
`JWT_SECRET`, `DB_PASSWORD`, `APP_DB_RUNTIME_PASSWORD`,
`APP_PLATFORM_ADMIN_PASSWORD`, `MAIL_PASSWORD` and
`APP_ENCRYPTION_MASTER_KEY`.

Required production values (shared database/storage values belong in root `.env`;
the remaining values belong in `backend/.env`):

```text
SPRING_PROFILES_ACTIVE=prod      # required; see the SEC-005 precondition below
DB_URL=jdbc:postgresql://<host>:5440/polar_hrms?stringtype=unspecified&TimeZone=Asia%2FKolkata
DB_USERNAME=polar_app
DB_PASSWORD=<migration-role-password>
APP_DB_RUNTIME_USERNAME=polar_runtime
APP_DB_RUNTIME_PASSWORD=<runtime-password>
JWT_SECRET=<at-least-32-bytes-of-random-material>
APP_ENCRYPTION_MASTER_KEY=<base64-encoded-32-byte-key>
APP_PLATFORM_ADMIN_PASSWORD=<strong-secret>
APP_STORAGE_ROOT=/var/lib/polar-hrms/storage  # persistent, not empty or /tmp
CORS_ALLOWED_ORIGINS=https://hrms.example.com
FRONTEND_BASE_URL=https://hrms.example.com
MAIL_FROM=no-reply@example.com
MAIL_HOST=smtp.example.com
MAIL_PORT=587
MAIL_USERNAME=<smtp-user>
MAIL_PASSWORD=<smtp-password>
```

Optional values (full list and defaults in `backend/.env.example`):

```text
TLS_ENABLED=false                 # true only when Spring terminates TLS
TLS_CERT_PATH=/etc/polar/tls/fullchain.pem
TLS_KEY_PATH=/etc/polar/tls/privkey.pem
APP_PLATFORM_ADMIN_EMAIL=platform.admin@example.com  # default: platform.admin@polar.local
APP_PLATFORM_ADMIN_FORCE_SYNC=false  # one-restart break-glass only: re-syncs the seeded email/password from env and audits it
APP_PLATFORM_MFA_REQUIRED=true   # platform operators only; false skips forced MFA enrolment and logs a startup warning + PLATFORM_MFA_OPTIONAL audit event
SCHEDULER_ENABLED=false           # enable after a verified backup
SCHEDULER_RETENTION_CRON="0 0 3 * * *"
AUDIT_RETENTION_DAYS=365          # audit window default; 0 disables purge; minimum positive value 180 (CERT-In floor)
APP_STORAGE_MAX_BYTES=5242880     # max document file size in bytes (5 MB)
OFFBOARDING_PURGE_ENABLED=false  # permanent tenant purge stays disabled unless explicitly enabled
SCHEDULER_DOCUMENT_EXPIRY_CRON="0 0 7 * * *"
RATE_LIMIT_ENABLED=true
RATE_LIMIT_TRUSTED_PROXIES=       # comma-separated reverse-proxy IPs allowed to set X-Forwarded-For
MANAGEMENT_PORT=19090              # metrics listener (prod only)
MANAGEMENT_ADDRESS=127.0.0.1      # keep loopback; see OPERATIONS.md
```

**Precondition — the profile name is load-bearing (SEC-005).** The hardening
baseline (HSTS, CSP, `X-Tenant-ID` rejection, `Secure` refresh cookie, required
SMTP settings) is selected by the literal active profile `prod`. Launching with
`SPRING_PROFILES_ACTIVE=staging`, with a typo, or with no profile serves real
traffic without that baseline. `StartupConfigValidator` now fails startup when
`server.ssl.enabled=true` or `app.auth.refresh-cookie-secure=true` is set
without the `prod` profile, and logs a warning when `prod` runs without them
(TLS may terminate at the proxy). Every deployment must still assert
`SPRING_PROFILES_ACTIVE=prod` before the process starts.

The `prod` profile rejects `X-Tenant-ID` and `X-Test-Tenant-Id`, disables API
docs, sets `Secure` on the refresh cookie, requires SMTP settings, and emits
HSTS. If TLS terminates at the proxy, keep `TLS_ENABLED=false` and ensure the
proxy sets `X-Forwarded-Proto: https`; `forward-headers-strategy=framework` is
already configured.

## Build

Backend:

```bash
cd backend
mvn -DskipTests package
```

Frontend:

```bash
cd frontend
npm ci
npm run build
```

Serve `frontend/dist` as static files through the reverse proxy and proxy
`/api` to the backend. The frontend contains no secrets.

## Migrations

Flyway runs on application startup using the `DB_*` migration credentials.
Migrations V1–V145 must apply in order on an empty PostgreSQL 17 database.
Never edit an applied migration; add a new one. Reversal is forward-fix only:
see the expand/contract policy in [OPERATIONS.md](OPERATIONS.md#migration-reversal).
Before V79, the `beforeMigrate.sql` callback checks for duplicate active tenant
emails and stops with an actionable message; resolve them using
[Duplicate tenant user emails (PA-18)](OPERATIONS.md#duplicate-tenant-user-emails-pa-18).

Before the first production start:

1. Create the database and roles.
2. Take a baseline backup if the database is not empty.
3. Start the backend once with `SCHEDULER_ENABLED=false`.
4. Confirm `flyway_schema_history` shows V145 as the latest successful version.
5. Sign in as the platform administrator (email from `APP_PLATFORM_ADMIN_EMAIL`,
   password from `APP_PLATFORM_ADMIN_PASSWORD`). With
   `APP_PLATFORM_MFA_REQUIRED=true` (default), mandatory MFA enrollment is
   required before any platform API is usable: complete TOTP enrollment
   (QR code or manual key, code confirmation, recovery codes), then verify the
   platform dashboard. With `APP_PLATFORM_MFA_REQUIRED=false`, platform
   operators skip forced enrollment and step-up asks for the account password
   when no MFA is enrolled; the backend logs a startup warning and writes a
   `PLATFORM_MFA_OPTIONAL` audit event. Tenant MFA behaviour is unchanged.
   Subsequent restarts do
   not overwrite a password changed in the app; use `APP_PLATFORM_ADMIN_FORCE_SYNC=true`
   for one audited break-glass restart only when the bootstrap credential must
   be re-synced.

## First-run checklist

- [ ] `/actuator/health` returns `UP`
- [ ] Platform administrator login succeeds
- [ ] Tenant registration/login succeeds
- [ ] A test employee can be created
- [ ] SMTP delivers a registration or onboarding email
- [ ] Audit log shows the test changes at `/dashboard/audit-log`
- [ ] `database/backup.sh` produces a dump and `pg_restore --list` succeeds
- [ ] Metrics are reachable only through the authenticated/proxied path
- [ ] One instance, **or** an edge/shared per-IP rate limiter is recorded and
      enabled before a second instance receives traffic (SEC-003)
- [ ] `SPRING_PROFILES_ACTIVE=prod` is set and startup did not fail the
      SEC-005 profile assertion
- [ ] Scheduler remains disabled until the restore drill passes
- [ ] `AUDIT_RETENTION_DAYS` matches the retention policy agreed for the
      deployment, and the audit-retention job is understood as the only delete
      path for audit rows

## Rollout

1. Put the application behind the proxy with TLS.
2. Deploy the backend with the production environment.
3. Deploy the frontend build.
4. Run the first-run checklist.
5. Enable `SCHEDULER_ENABLED=true` only after a verified backup and restore
   drill. The manual trigger remains available regardless.
6. Monitor logs by `requestId` and the Prometheus counters for the first day.

## Rollback

- Application rollback: redeploy the previous backend JAR and frontend build.
- Database rollback: Flyway migrations are forward-only. Restore the last
  verified dump into a fresh database, point `DB_URL` at it, and restart.
- Do not delete audit or job-run rows to "fix" a rollback; they are append-only
  evidence.

## Billing and legal review configuration

- Set Razorpay **test-mode** keys only in the environment:
  `RAZORPAY_KEY_ID`, `RAZORPAY_KEY_SECRET`, `RAZORPAY_WEBHOOK_SECRET`
  (optional `RAZORPAY_API_BASE`, default `https://api.razorpay.com/v1`).
  Never commit or log them. Placeholders are in `backend/.env.example`. The
  launcher loads the root `.env`, `backend/.env`, `database/.env` and
  `frontend/.env` into the process; precedence is process environment, then
  the module file, then root `.env`. Direct runs (`java -jar`, IDE,
  `mvn spring-boot:run`) load the optional root `.env` and `backend/.env` at
  startup from the repository root, the `backend/` directory or a subfolder;
  existing environment variables and system properties always win, and a
  conflicting shared variable fails with the variable name only. Automated
  tests do not read local `.env` files.
- Simulated payments are disabled by default (`BILLING_SIMULATION_ENABLED=false`).
  Set `BILLING_SIMULATION_ENABLED=true` only in local/test environments and
  supply an explicit `BILLING_SIMULATED_SECRET` (there is no default secret).
  Startup refuses simulation under the `prod` profile. Without gateway keys and
  without simulation, tenants can pay only by offline bank transfer recorded
  by the platform. Live keys (`rzp_live_`) are refused outside `prod` or without
  the owner switch `app.billing.live-enabled=true`; in `prod` they are accepted
  only after LIVE mode, confirmed real supplier settings with dummy values
  removed and the owner switch are set. This release keeps LIVE off.
- Live payments remain disabled until the Owner sets the billing settings
  (`billing.gst_rate_percent`, `billing.sac_code`, `billing.supplier_*`,
  `billing.invoice_prefix`) and `billing.settings_confirmed=true` through
  Platform → Settings, with a CA-confirmed GSTIN, address and rate.
- Before go-live, register `https://<api-host>/api/v1/billing/webhooks/razorpay`
  with the webhook secret in the Razorpay dashboard.
- PADM-018 legal sign-off is recorded in Platform → Compliance after counsel
  review; the signed document is stored in `compliance_review_signoffs` and
  the record is append-only. PADM-018 stays BLOCKED until that real review is
  recorded.

See [OPERATIONS.md](OPERATIONS.md) for backup, restore, scheduling, and incident
procedures.
