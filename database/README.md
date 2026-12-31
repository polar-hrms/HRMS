# Database Setup

## PostgreSQL 17 via Docker Compose

This directory contains the Docker Compose configuration for running PostgreSQL 17.
PostgreSQL 17 is the locked database version for Polar HRMS. Do not downgrade the
database image to work around Flyway or driver issues; update the compatible
dependencies instead.

### Prerequisites

- Docker Engine / Docker Desktop installed and running

### Environment Variables

Shared database settings (`DB_USERNAME`, `DB_PASSWORD`,
`APP_DB_RUNTIME_USERNAME`, `APP_DB_RUNTIME_PASSWORD`, `APP_STORAGE_ROOT`,
`DB_PORT`, `BACKEND_PORT`, `FRONTEND_PORT`, `MANAGEMENT_PORT`) live only in the
root `.env`. Copy its template from the repository root:

```bash
cd ..
cp .env.example .env
# Edit root .env with the shared database values and isolated ports
```

`database/.env` holds database-only and backup settings
(`PGHOST`, `PGDATABASE`, `BACKUP_DIR`, `RESTORE_STORAGE_DIR`). `PGPORT` is
derived from `DB_PORT` in the root `.env` (default `5440`):

```bash
cd database
cp .env.example .env
```

Both `.env` files are ignored by Git. Precedence is process environment, then
`database/.env`, then root `.env`. The launcher passes both files to Compose
with `--env-file ../.env --env-file .env`. If you run Compose directly from
this folder, pass the same flags (shown below). `backup.sh` and `restore.sh`
load `database/.env` and root `.env` as fallback from any subfolder; they
derive `PGPORT` from `DB_PORT`, `PGPASSWORD` from `DB_PASSWORD` and `PGUSER`
from `DB_USERNAME`, so do not store copies.

### Starting the Database

```bash
cd database
docker compose --env-file ../.env --env-file .env up -d
```

### Verifying the Database is Healthy

```bash
docker compose --env-file ../.env --env-file .env ps
docker exec polar-hrms-postgres psql -U polar_app -d polar_hrms -c "select version();"
```

The container should show `healthy` status and report PostgreSQL 17.

### Schema Migrations

Flyway is the only schema migration mechanism. Migrations live in
`backend/src/main/resources/db/migration/` and run automatically when the backend
starts. There is no manual `DatabaseInitializer` and Hibernate does not manage the
schema.

Phase 1 creates the module schemas only; it does not create HR business tables.

### Stopping the Database

```bash
cd database
docker compose --env-file ../.env --env-file .env down
```

### Data Persistence

Database data is persisted in the named volume `polar_hrms_pgdata` inside the
isolated `polar-hrms` Compose project. Data survives container restarts and
`docker compose down`. Use `docker compose down -v` only when you intentionally
want to delete the local development database.

### Connecting to the Database

```bash
# Using psql inside the container
docker exec -it polar-hrms-postgres psql -U polar_app -d polar_hrms

# Or from the host (if port 5440 is exposed)
psql -h localhost -U polar_app -d polar_hrms
```
