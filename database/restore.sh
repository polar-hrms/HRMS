#!/usr/bin/env bash
# Polar HRMS database and stored-file restore into a fresh database and
# empty storage directory.
#
# Usage: database/restore.sh /path/to/backup.dump [target_database] [storage_archive]
#
# Required environment (process environment, database/.env, or root .env):
#   DB_PASSWORD (PGPASSWORD is derived from it) or PGPASSWORD directly
# Precedence: process environment, then database/.env, then root ../.env.
# Optional environment (defaults shown):
#   PGHOST=localhost PGPORT=DB_PORT (5440)
#   PGUSER (derived from DB_USERNAME; default polar_app)
#   PGDATABASE=polar_hrms_restore
#   RESTORE_STORAGE_DIR=./restored-storage
set -euo pipefail

script_dir="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
repo_root="$(cd "$script_dir/.." && pwd)"
root_env="$repo_root/.env"
module_env="$script_dir/.env"

env_value_from_file() {
  local file="$1" wanted="$2" line key value
  [[ -f "$file" ]] || return 0
  while IFS= read -r line || [[ -n "$line" ]]; do
    line="${line%$'\r'}"
    line="${line#"${line%%[![:space:]]*}"}"
    [[ -z "$line" || "$line" == \#* ]] && continue
    [[ "$line" =~ ^(export[[:space:]]+)?([A-Za-z_][A-Za-z0-9_]*)[[:space:]]*=(.*)$ ]] || continue
    [[ "${BASH_REMATCH[2]}" == "$wanted" ]] || continue
    value="${BASH_REMATCH[3]}"
    value="${value#"${value%%[![:space:]]*}"}"
    value="${value%"${value##*[![:space:]]}"}"
    if [[ "$value" == \"*\" && ${#value} -ge 2 ]]; then
      value="${value:1:${#value}-2}"
    elif [[ "$value" == \'*\' && ${#value} -ge 2 ]]; then
      value="${value:1:${#value}-2}"
    else
      value="${value%%[[:space:]]#*}"
      value="${value%"${value##*[![:space:]]}"}"
    fi
    printf '%s' "$value"
    return 0
  done < "$file"
  return 0
}

env_nonblank_keys() {
  local file="$1" line key value
  [[ -f "$file" ]] || return 0
  while IFS= read -r line || [[ -n "$line" ]]; do
    line="${line%$'\r'}"
    line="${line#"${line%%[![:space:]]*}"}"
    [[ -z "$line" || "$line" == \#* ]] && continue
    [[ "$line" =~ ^(export[[:space:]]+)?([A-Za-z_][A-Za-z0-9_]*)[[:space:]]*=(.*)$ ]] || continue
    key="${BASH_REMATCH[2]}"
    value="${BASH_REMATCH[3]}"
    value="${value#"${value%%[![:space:]]*}"}"
    value="${value%"${value##*[![:space:]]}"}"
    if [[ "$value" == \"*\" && ${#value} -ge 2 ]]; then
      value="${value:1:${#value}-2}"
    elif [[ "$value" == \'*\' && ${#value} -ge 2 ]]; then
      value="${value:1:${#value}-2}"
    else
      value="${value%%[[:space:]]#*}"
      value="${value%"${value##*[![:space:]]}"}"
    fi
    [[ -n "$key" && -n "$value" ]] || continue
    printf '%s\n' "$key"
  done < "$file"
}

# Fail on conflicting shared values without printing either value.
if [[ -f "$root_env" && -f "$module_env" ]]; then
  for key in DB_USERNAME DB_PASSWORD APP_DB_RUNTIME_USERNAME APP_DB_RUNTIME_PASSWORD APP_STORAGE_ROOT DB_PORT BACKEND_PORT FRONTEND_PORT MANAGEMENT_PORT; do
    root_value="$(env_value_from_file "$root_env" "$key")"
    module_value="$(env_value_from_file "$module_env" "$key")"
    if [[ -n "$root_value" && -n "$module_value" && "$root_value" != "$module_value" ]]; then
      echo "Conflicting values for shared variable $key across env files." >&2
      exit 1
    fi
  done
fi

load_env_file_if_unset() {
  local file="$1" line key value
  [[ -f "$file" ]] || return 0
  while IFS= read -r line || [[ -n "$line" ]]; do
    line="${line%$'\r'}"
    line="${line#"${line%%[![:space:]]*}"}"
    [[ -z "$line" || "$line" == \#* ]] && continue
    [[ "$line" =~ ^(export[[:space:]]+)?([A-Za-z_][A-Za-z0-9_]*)[[:space:]]*=(.*)$ ]] || continue
    key="${BASH_REMATCH[2]}"
    value="${BASH_REMATCH[3]}"
    value="${value#"${value%%[![:space:]]*}"}"
    value="${value%"${value##*[![:space:]]}"}"
    if [[ "$value" == \"*\" && ${#value} -ge 2 ]]; then
      value="${value:1:${#value}-2}"
    elif [[ "$value" == \'*\' && ${#value} -ge 2 ]]; then
      value="${value:1:${#value}-2}"
    else
      value="${value%%[[:space:]]#*}"
      value="${value%"${value##*[![:space:]]}"}"
    fi
    [[ -n "$key" && -n "$value" ]] || continue
    if [[ -z "${!key:-}" ]]; then
      export "$key=$value"
    fi
  done < "$file"
}

# Module file first, root .env last; existing process environment values win.
load_env_file_if_unset "$module_env"
load_env_file_if_unset "$root_env"

DUMP_FILE="${1:-}"
TARGET_DB="${2:-${PGDATABASE:-polar_hrms_restore}}"
STORAGE_ARCHIVE="${3:-}"
: "${RESTORE_STORAGE_DIR:=./restored-storage}"

if [[ -z "$DUMP_FILE" || ! -f "$DUMP_FILE" ]]; then
  echo "Usage: $0 /path/to/backup.dump [target_database] [storage_archive]" >&2
  exit 1
fi
: "${PGHOST:=localhost}"
: "${PGPORT:=${DB_PORT:-5440}}"
: "${PGPASSWORD:=${DB_PASSWORD:-}}"
: "${PGUSER:=${DB_USERNAME:-polar_app}}"
export PGPASSWORD PGUSER
if [[ -z "${PGPASSWORD:-}" ]]; then
  echo "PGPASSWORD (or DB_PASSWORD) must be set (or configure ~/.pgpass)." >&2
  exit 1
fi

echo "Verifying backup readability"
pg_restore --list "$DUMP_FILE" > /dev/null

echo "Creating fresh database $TARGET_DB"
psql --host="$PGHOST" --port="$PGPORT" --username="$PGUSER" \
  --dbname=postgres -v ON_ERROR_STOP=1 \
  -c "DROP DATABASE IF EXISTS \"$TARGET_DB\";" \
  -c "CREATE DATABASE \"$TARGET_DB\";"

echo "Restoring into $TARGET_DB"
pg_restore \
  --host="$PGHOST" \
  --port="$PGPORT" \
  --username="$PGUSER" \
  --dbname="$TARGET_DB" \
  --no-owner \
  --exit-on-error \
  "$DUMP_FILE"

echo "Running smoke query"
psql --host="$PGHOST" --port="$PGPORT" --username="$PGUSER" \
  --dbname="$TARGET_DB" -v ON_ERROR_STOP=1 \
  -c "SELECT COUNT(*) AS tenant_users FROM polar_tenant.tenant_users;"

if [[ -n "$STORAGE_ARCHIVE" ]]; then
  if [[ ! -f "$STORAGE_ARCHIVE" ]]; then
    echo "Storage archive not found: $STORAGE_ARCHIVE" >&2
    exit 1
  fi
  if [[ -z "$RESTORE_STORAGE_DIR" || "$RESTORE_STORAGE_DIR" == "/" ]]; then
    echo "RESTORE_STORAGE_DIR must be a safe directory" >&2
    exit 1
  fi
  if [[ -d "$RESTORE_STORAGE_DIR" ]] && [[ -n "$(ls -A "$RESTORE_STORAGE_DIR")" ]]; then
    echo "RESTORE_STORAGE_DIR must be empty: $RESTORE_STORAGE_DIR" >&2
    exit 1
  fi
  echo "Verifying stored-file archive readability"
  tar -tzf "$STORAGE_ARCHIVE" > /dev/null
  echo "Restoring stored files into $RESTORE_STORAGE_DIR"
  mkdir -p "$RESTORE_STORAGE_DIR"
  tar -xzf "$STORAGE_ARCHIVE" -C "$RESTORE_STORAGE_DIR"
  echo "Stored files restored to: $RESTORE_STORAGE_DIR"
else
  echo "No storage archive supplied; stored files were not restored." >&2
fi

echo "Restore complete: $TARGET_DB"
