# Polar HRMS — Universal Launcher Scripts

This directory contains matching start and stop scripts for the isolated Polar HRMS stack:

| Script | Platform |
|--------|----------|
| `polar-hrms-start.ps1` | Windows (PowerShell 5.1+) |
| `polar-hrms-start.sh` | Linux/macOS (bash) |
| `polar-hrms-stop.ps1` | Windows (PowerShell 5.1+) |
| `polar-hrms-stop.sh` | Linux/macOS (bash) |

Both start scripts provide **identical functionality** — a universal menu-driven launcher to manage the complete Polar HRMS stack (Database, Backend, Frontend). The stop wrappers run the matching start script with the `stop-all` action and stop only Polar-owned resources.

---

## Quick Start

### Windows (PowerShell)
```powershell
# Interactive menu (default)
.\scripts\polar-hrms-start.ps1

# Non-interactive actions
.\scripts\polar-hrms-start.ps1 -Action start-all
.\scripts\polar-hrms-start.ps1 -Action stop-all
.\scripts\polar-hrms-start.ps1 -Action status
.\scripts\polar-hrms-start.ps1 -Action start-db
.\scripts\polar-hrms-start.ps1 -Action start-backend
.\scripts\polar-hrms-start.ps1 -Action start-frontend

# Stop only the Polar HRMS stack
.\scripts\polar-hrms-stop.ps1
```

### Linux/macOS (bash)
```bash
# Interactive menu (default)
./scripts/polar-hrms-start.sh

# Non-interactive actions
./scripts/polar-hrms-start.sh --action start-all
./scripts/polar-hrms-start.sh --action stop-all
./scripts/polar-hrms-start.sh --action status
./scripts/polar-hrms-start.sh --action start-db
./scripts/polar-hrms-start.sh --action start-backend
./scripts/polar-hrms-start.sh --action start-frontend

# Stop only the Polar HRMS stack
./scripts/polar-hrms-stop.sh
```

---

## Prerequisites

| Tool | Version |
|------|---------|
| Docker | 20.10+ |
| Java | 21 (OpenJDK/Temurin) |
| Maven | 3.9+ |
| Node.js | 20+ (LTS) |
| npm | 10+ |

---

## First-Time Setup

All four local env files (`.env`, `backend/.env`, `database/.env`, `frontend/.env`)
are required. The launchers never copy templates or create missing env files; if
one is missing they fail with a clear message.

### 1. Shared Configuration (root)
```bash
cd <repo-root>
cp .env.example .env
# Edit root .env with the shared backend/database variables:
#   DB_USERNAME, DB_PASSWORD,
#   APP_DB_RUNTIME_USERNAME, APP_DB_RUNTIME_PASSWORD, APP_STORAGE_ROOT,
#   DB_PORT, BACKEND_PORT, FRONTEND_PORT, MANAGEMENT_PORT
```

The four port variables are defined only in the root `.env`. Approved isolated
defaults are `DB_PORT=5440`, `BACKEND_PORT=18080`, `FRONTEND_PORT=15173` and
`MANAGEMENT_PORT=19090`.

### 2. Database Configuration
```bash
cd database
cp .env.example .env
# Edit database/.env only for database-only and backup settings
#   (PGHOST, PGDATABASE, BACKUP_DIR, RESTORE_STORAGE_DIR).
# PGPORT is derived from DB_PORT in the root .env; PGPASSWORD and PGUSER are
# derived from DB_PASSWORD and DB_USERNAME. Do not store copies.
```

### 3. Backend Configuration
```bash
cd backend
cp .env.example .env
# Edit backend/.env with backend-only variables:
#   DB_URL, JWT_SECRET, APP_ENCRYPTION_MASTER_KEY
#   (plus optional: APP_PLATFORM_ADMIN_PASSWORD, FRONTEND_BASE_URL, CORS_ALLOWED_ORIGINS)
#
# Generate JWT_SECRET (must be >= 32 bytes):
#   Linux/macOS:  openssl rand -base64 48
#   PowerShell:   $b = New-Object byte[] 48; [Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($b); [Convert]::ToBase64String($b)
#
# Generate APP_ENCRYPTION_MASTER_KEY (base64-encoded 32-byte AES key, required in every profile):
#   Linux/macOS:  openssl rand -base64 32
#   PowerShell:   $b = New-Object byte[] 32; [Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($b); [Convert]::ToBase64String($b)
```

The previously committed development AES key is refused everywhere. Always
generate a fresh unique key for each installation and never reuse a key from
source control or documentation.

Each variable lives in exactly one env file. Precedence is process environment,
then the module file (`backend/.env`, `database/.env` or `frontend/.env`), then
root `.env`. The launchers, `LocalEnvLoader`, `check-env`, Docker Compose
(through the launcher's `--env-file` flags), `database/backup.sh` and
`database/restore.sh` load root `.env` as fallback and work from subfolders.
If a shared variable appears in two files with different values, they fail and
name only the variable. Direct Compose use from `database/` is
`docker compose --env-file ../.env --env-file .env ...`.

### 4. Frontend Configuration
```bash
cd frontend
cp .env.example .env
```

---

## Required Environment Variables

The backend validates these **seven required variables** at startup (fail-fast).
Shared database/storage variables belong in root `.env`; `DB_URL`, `JWT_SECRET`
and `APP_ENCRYPTION_MASTER_KEY` belong in `backend/.env`.

| Variable | Role | Description |
|----------|------|-------------|
| `DB_URL` | both | JDBC connection URL using `DB_PORT` from root `.env` |
| `DB_USERNAME` | `polar_app` | Migration owner username |
| `DB_PASSWORD` | `polar_app` | Migration owner password |
| `APP_DB_RUNTIME_USERNAME` | `polar_runtime` | Runtime role username |
| `APP_DB_RUNTIME_PASSWORD` | `polar_runtime` | Runtime role password |
| `JWT_SECRET` | application | HS256 signing secret (≥ 32 bytes) |
| `APP_ENCRYPTION_MASTER_KEY` | application | Base64-encoded 32-byte AES-256 master key (required in every profile) |

**Credential Split Enforced**: `DB_USERNAME` (migration owner `polar_app`) **must differ** from `APP_DB_RUNTIME_USERNAME` (runtime role `polar_runtime`).

---

## Available Actions

| Action | Description |
|--------|-------------|
| `start-all` | Start Database + Backend + Frontend |
| `stop-all` | Stop all services |
| `restart-all` | Restart all services |
| `status` | Show status of all components |
| `start-db` | Start PostgreSQL 17 (Docker) |
| `stop-db` | Stop PostgreSQL |
| `remove-db` | Remove database container + volumes |
| `db-status` | Show database status |
| `start-backend` | Build JAR + start Spring Boot (dev profile) |
| `stop-backend` | Stop backend |
| `backend-status` | Show backend status + health |
| `start-frontend` | Start Vite dev server |
| `stop-frontend` | Stop frontend |
| `frontend-status` | Show frontend status |
| `backup-db` | Create a verified pg_dump backup |
| `list-backups` | List available backups |
| `restore-db` | Restore from a backup (latest by default; use `-BackupFile`/`--backup-file` to choose) |
| `migrate-db` | Run pending Flyway migrations without starting the web server |
| `repair-db` | Explicitly run Flyway repair to realign schema-history checksums (backup and verify first; then run `migrate-db`) |
| `check-env` | Validate the four env files, shared variables, ports and encryption key without printing secret values |
| `check-ports` | Fail with exit code 6 when a configured Polar port is held by a process that is not the Polar stack |

### Database backups

Use menu options 18/19/20, or `-Action backup-db` / `-Action restore-db` /
`--action backup-db` / `--action restore-db`. Backups are written inside the
PostgreSQL container, copied out with `docker cp`, and verified with
`pg_restore --list`. Never redirect `pg_dump` with `>` from Windows PowerShell:
PowerShell 5.1 treats native stdout as text and rewrites CR/LF bytes, silently
corrupting the binary custom-format archive.

Non-interactive restores use the newest backup by default. To choose a specific
file:

```powershell
.\scripts\polar-hrms-start.ps1 -Action restore-db -BackupFile backups\polar_hrms_20260101-120000.dump
```

```bash
./scripts/polar-hrms-start.sh --action restore-db --backup-file backups/polar_hrms_20260101-120000.dump
```

Restores are validated before anything is changed and run with
`--single-transaction`, so a bad or truncated dump leaves the live database
untouched. The launcher stops a running backend during the restore, re-creates
or repairs `polar_runtime`, re-applies runtime grants (a restore uses
`--no-privileges`), applies any newer migrations, and restarts the backend when
it was running before.

### Manual migrations

Menu option **21** (or `-Action migrate-db` / `--action migrate-db`) runs Flyway
through the standalone `FlywayMigrator` class in the backend JAR. It does not
start Tomcat, so it is safe to run while the backend is stopped and useful after
a restore or when the database is at an unknown schema version. `start-backend`
and `start-all` also run pending migrations automatically.

`repair-db` (non-interactive only) runs Flyway `repair` through the same
standalone JAR to realign the schema history after an intentionally corrected
migration checksum or a rolled-back failed migration. It is not a substitute
for fixing a broken migration: take a verified backup, confirm the live schema
matches the corrected migration, run `repair-db`, and then run `migrate-db`.
See the checksum-mismatch procedure in `docs/OPERATIONS.md`.

---

## Interactive Menu Mode

Run without arguments to launch the interactive menu:

```powershell
# Windows
.\scripts\polar-hrms-start.ps1
```

```bash
# Linux/macOS
./scripts/polar-hrms-start.sh
```

**Menu Options (1-21):**
```
Database:
  1. Start Database          2. Stop Database
  3. Remove Database + Vols  4. Database Status

Backend:
  5. Start Backend           6. Stop Backend
  7. Backend Status          8. Follow Backend Logs
  9. Follow Backend Error Logs

Frontend:
 10. Start Frontend         11. Stop Frontend
 12. Frontend Status        13. Follow Frontend Logs

Full Stack:
 14. Start All              15. Stop All
 16. Restart All            17. Show Full Status

Database Management:
 18. Backup Database        19. List Backups
 20. Restore Database       21. Run Database Migrations (Flyway)

  0. Exit
```

---

## URLs After `start-all`

| Service | URL |
|---------|-----|
| Backend API | http://localhost:18080/api/v1 |
| Swagger UI | http://localhost:18080/swagger-ui.html |
| Actuator Health | http://localhost:18080/actuator/health |
| API Health | http://localhost:18080/api/v1/health |
| Frontend | http://localhost:15173 |
| Database | localhost:5440 (container: `polar-hrms-postgres`, compose project `polar-hrms`) |
| Management (prod profile) | http://localhost:19090 |

All four URLs follow `BACKEND_PORT`, `FRONTEND_PORT`, `DB_PORT` and
`MANAGEMENT_PORT` from the root `.env`.

---

## Architecture Notes

### Credential Split (Enforced)
- `DB_USERNAME` = `polar_app` → **Flyway migrations only**
- `APP_DB_RUNTIME_USERNAME` = `polar_runtime` → **Application runtime** (RLS enforced)

### Timezone Handling
- The launcher starts Java with `-Duser.timezone=Asia/Kolkata` on both platforms.
- The JDBC URL also uses `TimeZone=Asia/Kolkata`, so database sessions match.

### Health Gates
- `/api/v1/health` → `{"status":"UP","service":"polar-hrms"}`
- `/actuator/health` → `{"status":"UP"}`

### Startup safety
- `start-backend` and `start-all` wait for PostgreSQL to be healthy.
- Pending Flyway migrations run before the JVM starts.
- `polar_runtime` is created if missing, its password is repaired when it no
  longer matches `APP_DB_RUNTIME_PASSWORD`, and grants are re-applied to every
  `polar_*` schema.
- Passwords are inherited through the process environment; they are no longer
  placed on the Java command line.
- All four env files must already exist; startup never copies a template.
- Busy configured ports stop startup with exit code 6; the launcher never kills
  a foreign process or silently switches to another port.
- `stop-all` and the stop wrappers stop only PID-tracked Polar backend/frontend
  processes after verifying their command lines belong to this repository, plus
  the PostgreSQL container labeled with the `polar-hrms` Compose project.

---

## Backup & Restore

Backups stored in `backups/` directory (auto-created):
```bash
# Create backup
./scripts/polar-hrms-start.sh --action backup-db

# List backups
./scripts/polar-hrms-start.sh --action list-backups

# Restore (newest backup; add --backup-file to choose one)
./scripts/polar-hrms-start.sh --action restore-db
```

---

## Troubleshooting

### Missing required env vars

If startup stops with `Missing required environment variables: ...`:

1. Generate missing secrets locally:
   ```powershell
   # JWT_SECRET: at least 32 bytes
   $jwt = New-Object byte[] 48
   [Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($jwt)
   [Convert]::ToBase64String($jwt)

   # APP_ENCRYPTION_MASTER_KEY: base64-encoded 32-byte key, required in every profile
   $key = New-Object byte[] 32
   [Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($key)
   [Convert]::ToBase64String($key)
   ```
2. Add them to `backend/.env`:
   ```dotenv
   JWT_SECRET=<generated-value>
   APP_ENCRYPTION_MASTER_KEY=<generated-base64-32-byte-key>
   ```
   Never use the previously committed development AES key; the launcher and
   backend reject it everywhere.
3. Confirm the shared variables live only in root `.env` (no conflicting copy), then rerun the launcher.
   Missing env files are not created automatically; copy the four `.env.example`
   templates first.

### Database password authentication failed

PostgreSQL only applies `DB_PASSWORD` the first time the data volume is initialized.
If you change `DB_PASSWORD` later, the running container keeps the old password and
the backend fails with `password authentication failed for user "polar_app"`.

Choose one:

1. Restore the previous `DB_PASSWORD` in root `.env` (do not add copies to `backend/.env` or `database/.env`).
2. Reset the roles to the new password (requires the current/old password or a
   superuser connection; running `psql` inside the container uses the local
   trusted socket):
   ```bash
   docker exec -it polar-hrms-postgres psql -U polar_app -d polar_hrms \
     -c "ALTER ROLE polar_app WITH PASSWORD '<new-password>';" \
     -c "ALTER ROLE polar_runtime WITH PASSWORD '<new-runtime-password>';"
   ```
3. Recreate the development database (menu option 3, or `--action remove-db`).
   **This deletes all local data.**

### Port Conflicts
```bash
# Check what's using the configured ports (defaults 18080, 15173, 5440, 19090)
netstat -ano | findstr ":18080\|:15173\|:5440\|:19090"
```

Before starting a service, the scripts check `BACKEND_PORT` (default `18080`),
`FRONTEND_PORT` (default `15173`) and `DB_PORT` (default `5440`) from root `.env`:
- If the Polar service is already running and healthy, `start` adopts its PID and is a safe no-op.
- If an **unrelated** process holds the port, the script stops with exit code `6` and prints its owner without killing it or switching ports.
- `stop-all` and the stop wrappers stop only PID-tracked Polar Java/Node processes after ownership verification, plus the Polar Compose database container. Foreign processes and containers are never stopped.

### Docker Not Running
```bash
# Start Docker Desktop (Windows) or docker service (Linux)
```

### Frontend PID Tracking
The scripts store the **actual listener PID** after startup:
- Windows: the Node.js process behind `npm.cmd` (not the transient `cmd.exe` parent).
- Linux: the `npm`/Node process bound to `FRONTEND_PORT` (default `15173`).

`frontend-status` and `stop-frontend` therefore remain accurate even though `npm` spawns child processes.

### Runtime role missing after a restore

A custom-format restore uses `--no-privileges`, so the `polar_runtime` role
and its grants may not exist in the target database. The launcher repairs both
automatically after a restore and before every backend start. To do it by hand:

```bash
docker exec -i polar-hrms-postgres psql -U polar_app -d polar_hrms <<'SQL'
CREATE ROLE polar_runtime LOGIN PASSWORD '<APP_DB_RUNTIME_PASSWORD>'
  NOSUPERUSER NOCREATEDB NOCREATEROLE NOBYPASSRLS;
GRANT USAGE ON SCHEMA polar_tenant, polar_iam, polar_sys TO polar_runtime;
GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA polar_tenant, polar_iam, polar_sys TO polar_runtime;
SQL
```

### Migration state after a restore

If the restored backup is older than the backend, run menu option **21** (or
`-Action migrate-db` / `--action migrate-db`) to apply the missing migrations.
`restore-db` already attempts this automatically.

---

## Exit Codes

| Code | Meaning |
|------|---------|
| 0 | Success |
| 1 | Generic error |
| 2 | Bad usage / unknown action |
| 3 | Missing/invalid configuration |
| 4 | Missing dependency |
| 5 | Health check timeout |
| 6 | Port held by an unrelated process |

---

## Files in This Directory

| File | Platform |
|------|----------|
| `polar-hrms-start.ps1` | Windows PowerShell 5.1+ |
| `polar-hrms-start.sh` | Linux/macOS bash |
| `polar-hrms-stop.ps1` | Windows PowerShell 5.1+ (calls `stop-all`) |
| `polar-hrms-stop.sh` | Linux/macOS bash (calls `stop-all`) |

Both start scripts implement **identical functionality** — choose based on your platform.