#!/usr/bin/env bash
# Polar HRMS database and stored-file backup.
#
# Produces a compressed custom-format dump, verifies it can be listed, and
# archives APP_STORAGE_ROOT so employee document files are recoverable too.
# Retention and encryption are operator responsibilities; see
# docs/OPERATIONS.md.
#
# Required environment (process environment, database/.env, or root .env):
#   DB_PASSWORD (PGPASSWORD is derived from it) or PGPASSWORD directly
#   APP_STORAGE_ROOT (persistent file storage root; must exist)
# Precedence: process environment, then database/.env, then root ../.env.
# Optional environment (defaults shown):
#   PGHOST=localhost PGPORT=DB_PORT (5440) PGDATABASE=polar_hrms
#   PGUSER (derived from DB_USERNAME; default polar_app)
#   BACKUP_DIR=./backups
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

: "${PGHOST:=localhost}"
: "${PGPORT:=${DB_PORT:-5440}}"
: "${PGDATABASE:=polar_hrms}"
: "${PGPASSWORD:=${DB_PASSWORD:-}}"
: "${PGUSER:=${DB_USERNAME:-polar_app}}"
: "${BACKUP_DIR:=./backups}"
export PGPASSWORD PGUSER

if [[ -z "${PGPASSWORD:-}" ]]; then
  echo "PGPASSWORD (or DB_PASSWORD) must be set (or configure ~/.pgpass)." >&2
  exit 1
fi
if [[ -z "${APP_STORAGE_ROOT:-}" || ! -d "${APP_STORAGE_ROOT}" ]]; then
  echo "APP_STORAGE_ROOT must be set to the existing stored-file root." >&2
  exit 1
fi

mkdir -p "$BACKUP_DIR"
STAMP="$(date -u +%Y%m%d-%H%M%S)"
FILE="$BACKUP_DIR/backup-$STAMP.dump"
STORAGE_FILE="$BACKUP_DIR/storage-$STAMP.tar.gz"

echo "Backing up $PGDATABASE to $FILE"
pg_dump \
  --host="$PGHOST" \
  --port="$PGPORT" \
  --username="$PGUSER" \
  --dbname="$PGDATABASE" \
  --format=custom \
  --compress=9 \
  --file="$FILE"

echo "Verifying backup readability"
pg_restore --list "$FILE" > /dev/null

echo "Archiving stored files from $APP_STORAGE_ROOT to $STORAGE_FILE"
tar -C "$APP_STORAGE_ROOT" -czf "$STORAGE_FILE" .
tar -tzf "$STORAGE_FILE" > /dev/null

echo "Backup complete: $FILE"
echo "Stored-file archive: $STORAGE_FILE"
