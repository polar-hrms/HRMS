#!/usr/bin/env bash
# =============================================================================
# polar-hrms-start.sh - Polar HRMS Universal Launcher (Linux/macOS)
# =============================================================================
# Menu-driven management for the Polar HRMS development stack. Provides the
# same actions as polar-hrms-start.ps1:
#   * start/stop/status for database, backend and frontend
#   * start-all / stop-all / restart-all
#   * backup / list / restore
#   * standalone Flyway migrations (menu option 21)
#
# The launcher is safe to run repeatedly: migrations run before the backend,
# the restricted runtime role is created/repaired automatically, runtime grants
# are re-applied after a restore, and secrets never appear on Java's argv.
#
# Exit codes: 0 ok, 1 error, 2 usage, 3 config, 4 dependency, 5 timeout, 6 port.
# =============================================================================

set -Eeuo pipefail

# -----------------------------------------------------------------------------
# Colors and logging
# -----------------------------------------------------------------------------
if [[ -t 1 ]]; then
    C_RESET='\033[0m'; C_RED='\033[31m'; C_GREEN='\033[32m'; C_YELLOW='\033[33m'
    C_BLUE='\033[34m'; C_CYAN='\033[36m'; C_GRAY='\033[90m'; C_BOLD='\033[1m'
else
    C_RESET=''; C_RED=''; C_GREEN=''; C_YELLOW=''; C_BLUE=''
    C_CYAN=''; C_GRAY=''; C_BOLD=''
fi

log() {
    local comp="$1" msg="$2" level="${3:-INFO}" color="$C_GREEN"
    case "$level" in
        WARN)  color="$C_YELLOW" ;;
        ERROR) color="$C_RED" ;;
        DEBUG) color="$C_GRAY" ;;
    esac
    printf '%b%s [polar][%s] %s%b\n' "$color" "$(date '+%H:%M:%S')" "$comp" "$msg" "$C_RESET"
}

section() {
    printf '\n%b  %s%b\n' "$C_YELLOW" "${1^^}" "$C_RESET"
    printf '%b  ----------------------------------------------------%b\n' "$C_GRAY" "$C_RESET"
}

rule() {
    local text="$1" color="${2:-$C_CYAN}"
    printf '%b%s%b\n' "$color" "$text" "$C_RESET"
}

fail() {
    local message="$1" code="${2:-1}"
    log "error" "$message" "ERROR"
    exit "$code"
}

# -----------------------------------------------------------------------------
# Paths and constants
# -----------------------------------------------------------------------------
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"
BACKEND_DIR="$REPO_ROOT/backend"
DATABASE_DIR="$REPO_ROOT/database"
FRONTEND_DIR="$REPO_ROOT/frontend"

ROOT_ENV="$REPO_ROOT/.env"
ROOT_ENV_EXAMPLE="$REPO_ROOT/.env.example"
DB_ENV="$DATABASE_DIR/.env"
DB_ENV_EXAMPLE="$DATABASE_DIR/.env.example"
BE_ENV="$BACKEND_DIR/.env"
BE_ENV_EXAMPLE="$BACKEND_DIR/.env.example"
FE_ENV="$FRONTEND_DIR/.env"
FE_ENV_EXAMPLE="$FRONTEND_DIR/.env.example"

PID_DIR="$REPO_ROOT/tmp/pids"
LOG_DIR="$REPO_ROOT/tmp/logs"
BACKUP_DIR="$REPO_ROOT/backups"
mkdir -p "$PID_DIR" "$LOG_DIR" "$BACKUP_DIR"

CONTAINER="polar-hrms-postgres"
DB_NAME="polar_hrms"
DB_PORT=""
BACKEND_PORT=""
FRONTEND_PORT=""
MANAGEMENT_PORT=""
COMPROMISED_ENCRYPTION_KEY="drDuw5vrRXypvq7KfKilnNKxFMxn5g+tCHPNdaUe/Kc="
IN_MENU=0
MIGRATIONS_RAN=0
MISSING_ROOT_KEYS=()
MISSING_BACKEND_KEYS=()
declare -A LOADED_FILE_KEYS=()
OPT_BACKUP_FILE=""
BACKEND_JAR=""
RESTORE_FILE=""

pid_file() { printf '%s' "$PID_DIR/$1.pid"; }
log_file() { printf '%s' "$LOG_DIR/$1.log"; }

# -----------------------------------------------------------------------------
# Process and port helpers
# -----------------------------------------------------------------------------
save_pid() {
    printf '%s\n' "$2" > "$(pid_file "$1")"
}

load_pid() {
    local file
    file="$(pid_file "$1")"
    [[ -f "$file" ]] || return 0
    local value
    value="$(head -n 1 "$file" 2>/dev/null | tr -dc '0-9' || true)"
    [[ -n "$value" ]] && printf '%s' "$value"
}

remove_pid() { rm -f "$(pid_file "$1")"; }

is_running() {
    local pid="${1:-}"
    [[ -n "$pid" ]] && kill -0 "$pid" 2>/dev/null
}

stop_by_pid() {
    local name="$1" pid t=0
    pid="$(load_pid "$name")"
    if [[ -n "$pid" ]] && is_running "$pid"; then
        if ! is_polar_process "$name" "$pid"; then
            log "$name" "PID $pid from the PID file is not the Polar $name process; not stopping it." "WARN"
            remove_pid "$name"
            return 0
        fi
        kill -TERM "$pid" 2>/dev/null || true
        while is_running "$pid" && [[ $t -lt 10 ]]; do sleep 1; t=$((t + 1)); done
        if is_running "$pid"; then kill -KILL "$pid" 2>/dev/null || true; fi
        log "$name" "Stopped (PID $pid)"
    fi
    remove_pid "$name"
}

port_owner() {
    local port="$1" pid=""
    if command -v ss >/dev/null 2>&1; then
        pid="$(ss -ltnpH "sport = :$port" 2>/dev/null | sed -n 's/.*pid=\([0-9]\+\).*/\1/p' | head -1 || true)"
    fi
    if [[ -z "$pid" ]] && command -v lsof >/dev/null 2>&1; then
        pid="$(lsof -tiTCP:"$port" -sTCP:LISTEN 2>/dev/null | head -1 || true)"
    fi
    if [[ -z "$pid" ]] && command -v fuser >/dev/null 2>&1; then
        pid="$(fuser -n tcp "$port" 2>/dev/null | tr -dc '0-9' || true)"
    fi
    local netstat_bin=""
    if command -v netstat >/dev/null 2>&1; then
        netstat_bin="netstat"
    elif [[ -x /c/windows/system32/netstat ]]; then
        netstat_bin="/c/windows/system32/netstat"
    elif [[ -n "${WINDIR:-}" && -x "${WINDIR//\\//}/System32/netstat.exe" ]]; then
        netstat_bin="${WINDIR//\\//}/System32/netstat.exe"
    fi
    if [[ -z "$pid" && -n "$netstat_bin" ]]; then
        # Windows/Git Bash netstat format: TCP addr:port addr:0 LISTENING pid
        pid="$("$netstat_bin" -ano 2>/dev/null | awk -v p=":$port" '$1 == "TCP" && $4 == "LISTENING" { n = split($2, a, ":"); if (a[n] == substr(p, 2)) { print $5; exit } }' || true)"
        if [[ -z "$pid" ]]; then
            # Linux netstat format: tcp ... addr:port ... LISTEN pid/name
            pid="$("$netstat_bin" -ltnp 2>/dev/null | awk -v p=":$port" '$6 == "LISTEN" { n = split($4, a, ":"); if (a[n] == substr(p, 2)) { split($7, b, "/"); print b[1]; exit } }' || true)"
        fi
    fi
    printf '%s' "$pid"
}

wait_port_free() {
    local port="$1" timeout="${2:-20}" t=0
    while [[ $t -lt $timeout ]]; do
        [[ -z "$(port_owner "$port")" ]] && return 0
        sleep 1
        t=$((t + 1))
    done
    [[ -z "$(port_owner "$port")" ]]
}

process_args() {
    local pid="$1"
    ps -p "$pid" -o args= 2>/dev/null || true
}

process_name() {
    local pid="$1" name
    name="$(ps -p "$pid" -o comm= 2>/dev/null || true)"
    if [[ -n "$name" ]]; then
        basename "$name" 2>/dev/null || printf '%s' "$name"
    fi
}

is_polar_process() {
    local name="$1" pid="$2" args norm_args root_candidate norm_root
    [[ -n "$pid" ]] || return 1
    args="$(process_args "$pid")"
    [[ -n "$args" ]] || return 1
    norm_args="$(printf '%s' "$args" | tr '\\' '/' | tr '[:upper:]' '[:lower:]')"
    local roots=("$REPO_ROOT")
    if command -v cygpath >/dev/null 2>&1; then
        roots+=("$(cygpath -m "$REPO_ROOT" 2>/dev/null || true)")
    fi
    for root_candidate in "${roots[@]}"; do
        [[ -n "$root_candidate" ]] || continue
        norm_root="$(printf '%s' "$root_candidate" | tr '\\' '/' | tr '[:upper:]' '[:lower:]')"
        case "$name" in
            backend)
                [[ "$norm_args" == *"$norm_root/backend/"* && "$norm_args" == *"polar-hrms"* ]] && return 0
                ;;
            frontend)
                [[ "$norm_args" == *"$norm_root/frontend/"* ]] && return 0
                ;;
        esac
    done
    return 1
}

# -----------------------------------------------------------------------------
# Environment loading
# -----------------------------------------------------------------------------
# Export one env file. File values replace leftover process environment
# values; module files are loaded before the root .env so the module file
# wins over the root fallback.
export_env_file() {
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
        [[ -z "${LOADED_FILE_KEYS[$key]:-}" ]] || continue
        export "$key=$value"
        LOADED_FILE_KEYS["$key"]=1
    done < "$file"
}

check_env_conflicts() {
    local files=("$ROOT_ENV" "$BE_ENV" "$DB_ENV" "$FE_ENV")
    local shared=(DB_USERNAME DB_PASSWORD APP_DB_RUNTIME_USERNAME APP_DB_RUNTIME_PASSWORD APP_STORAGE_ROOT
        DB_PORT BACKEND_PORT FRONTEND_PORT MANAGEMENT_PORT)
    local i j file_i file_j key value_i value_j
    local count=${#files[@]}
    for key in "${shared[@]}"; do
        for ((i = 0; i < count; i++)); do
            file_i="${files[$i]}"
            [[ -f "$file_i" ]] || continue
            value_i="$(read_env_value "$file_i" "$key")"
            [[ -n "$value_i" ]] || continue
            for ((j = i + 1; j < count; j++)); do
                file_j="${files[$j]}"
                [[ -f "$file_j" ]] || continue
                value_j="$(read_env_value "$file_j" "$key")"
                if [[ -n "$value_j" && "$value_i" != "$value_j" ]]; then
                    fail "Conflicting values for shared variable $key across env files." 3
                fi
            done
        done
    done
}

# Return one value from an env file without exporting or logging it.
read_env_value() {
    local file="$1" key="$2" line
    [[ -f "$file" ]] || return 0
    while IFS= read -r line || [[ -n "$line" ]]; do
        line="${line%$'\r'}"
        line="${line#"${line%%[![:space:]]*}"}"
        [[ -z "$line" || "$line" == \#* ]] && continue
        [[ "$line" =~ ^(export[[:space:]]+)?([A-Za-z_][A-Za-z0-9_]*)[[:space:]]*=(.*)$ ]] || continue
        [[ "${BASH_REMATCH[2]}" == "$key" ]] || continue
        local value="${BASH_REMATCH[3]}"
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

env_file_defines() {
    local value
    value="$(read_env_value "$1" "$2")"
    [[ -n "$value" ]]
}

require_env_file() {
    local path="$1" name="$2" example="$3"
    [[ -f "$path" ]] || fail "Missing required env file $name. Copy $example to $name and fill in real values." 3
}

validate_port_number() {
    local name="$1" value="$2"
    [[ "$value" =~ ^[0-9]+$ ]] && ((10#$value >= 1 && 10#$value <= 65535)) \
        || fail "$name must be a TCP port number between 1 and 65535." 3
}

update_port_settings() {
    local name value numeric
    local ports=()
    for name in DB_PORT BACKEND_PORT FRONTEND_PORT MANAGEMENT_PORT; do
        value="$(read_env_value "$ROOT_ENV" "$name")"
        validate_port_number "$name" "$value"
        numeric=$((10#$value))
        export "$name=$numeric"
        ports+=("$numeric")
    done
    if [[ "${ports[0]}" == "${ports[1]}" || "${ports[0]}" == "${ports[2]}" || "${ports[0]}" == "${ports[3]}" \
        || "${ports[1]}" == "${ports[2]}" || "${ports[1]}" == "${ports[3]}" || "${ports[2]}" == "${ports[3]}" ]]; then
        fail "DB_PORT, BACKEND_PORT, FRONTEND_PORT and MANAGEMENT_PORT must be distinct." 3
    fi
}

load_env_files() {
    require_env_file "$ROOT_ENV" ".env" ".env.example"
    require_env_file "$BE_ENV" "backend/.env" "backend/.env.example"
    require_env_file "$DB_ENV" "database/.env" "database/.env.example"
    require_env_file "$FE_ENV" "frontend/.env" "frontend/.env.example"

    check_env_conflicts

    # Detect missing required entries directly in the files so a value
    # inherited from the process environment cannot hide an incomplete file.
    MISSING_ROOT_KEYS=()
    MISSING_BACKEND_KEYS=()
    local key
    for key in DB_USERNAME DB_PASSWORD APP_DB_RUNTIME_USERNAME APP_DB_RUNTIME_PASSWORD APP_STORAGE_ROOT \
        DB_PORT BACKEND_PORT FRONTEND_PORT MANAGEMENT_PORT; do
        env_file_defines "$ROOT_ENV" "$key" || MISSING_ROOT_KEYS+=("$key")
    done
    for key in DB_URL JWT_SECRET APP_ENCRYPTION_MASTER_KEY; do
        env_file_defines "$BE_ENV" "$key" || MISSING_BACKEND_KEYS+=("$key")
    done

    # Module files first, root .env last: module values beat root values and
    # file values replace any stale process environment value.
    LOADED_FILE_KEYS=()
    export_env_file "$BE_ENV"
    export_env_file "$DB_ENV"
    export_env_file "$FE_ENV"
    export_env_file "$ROOT_ENV"
    update_port_settings
}

log_billing_key_status() {
    local key_id="${RAZORPAY_KEY_ID:-}" key_secret="${RAZORPAY_KEY_SECRET:-}" webhook="${RAZORPAY_WEBHOOK_SECRET:-}"
    if [[ -z "$key_id" || -z "$key_secret" ]]; then
        log "billing" "Razorpay keys are missing; online checkout is unavailable (offline bank transfer only)." "WARN"
    elif [[ "$key_id" == rzp_live_* ]]; then
        log "billing" "Razorpay live keys (rzp_live_) are refused; startup will fail." "WARN"
    elif [[ "$key_id" == rzp_test_* ]]; then
        log "billing" "Razorpay test-mode keys loaded; orders and documents will be marked TEST."
    else
        log "billing" "RAZORPAY_KEY_ID is not a test-mode key; startup will fail." "WARN"
    fi
    if [[ -z "$webhook" ]]; then
        log "billing" "RAZORPAY_WEBHOOK_SECRET is missing; webhooks are rejected until it is set." "WARN"
    fi
}

require_env() {
    local missing=() name
    for name in "$@"; do
        [[ -n "${!name:-}" ]] || missing+=("$name")
    done
    if [[ ${#missing[@]} -gt 0 ]]; then
        fail "Missing required environment variables: ${missing[*]}. Edit .env, backend/.env and database/.env." 3
    fi
}

owner_user() { printf '%s' "${DB_USERNAME:-polar_app}"; }
runtime_user() { printf '%s' "${APP_DB_RUNTIME_USERNAME:-polar_runtime}"; }

assert_encryption_key() {
    local key="${APP_ENCRYPTION_MASTER_KEY:-}" decoded_len=""
    [[ "$key" != "$COMPROMISED_ENCRYPTION_KEY" ]] \
        || fail "APP_ENCRYPTION_MASTER_KEY is set to the compromised development key that was previously committed; generate a new base64-encoded 32-byte key." 3
    [[ "$key" =~ ^[A-Za-z0-9+/]+={0,2}$ ]] \
        || fail "APP_ENCRYPTION_MASTER_KEY must be valid base64 encoding of a 32-byte key." 3
    if printf '%s' "$key" | base64 -d >/dev/null 2>&1; then
        decoded_len="$(printf '%s' "$key" | base64 -d 2>/dev/null | wc -c | tr -d ' ')"
    elif printf '%s' "$key" | base64 -D >/dev/null 2>&1; then
        decoded_len="$(printf '%s' "$key" | base64 -D 2>/dev/null | wc -c | tr -d ' ')"
    else
        fail "APP_ENCRYPTION_MASTER_KEY must be valid base64 encoding of a 32-byte key." 3
    fi
    [[ "$decoded_len" == "32" ]] || fail "APP_ENCRYPTION_MASTER_KEY must decode to exactly 32 bytes." 3
}

assert_backend_env() {
    if [[ ${#MISSING_ROOT_KEYS[@]} -gt 0 ]]; then
        fail "Root .env is missing required environment variables: ${MISSING_ROOT_KEYS[*]}. Add them to .env." 3
    fi
    if [[ ${#MISSING_BACKEND_KEYS[@]} -gt 0 ]]; then
        fail "backend/.env is missing required environment variables: ${MISSING_BACKEND_KEYS[*]}. Add them to backend/.env." 3
    fi
    require_env DB_URL DB_USERNAME DB_PASSWORD APP_DB_RUNTIME_USERNAME APP_DB_RUNTIME_PASSWORD JWT_SECRET APP_ENCRYPTION_MASTER_KEY APP_STORAGE_ROOT

    local jwt_len
    jwt_len=$(printf '%s' "$JWT_SECRET" | wc -c | tr -d ' ')
    [[ $jwt_len -ge 32 ]] || fail "JWT_SECRET must contain at least 32 bytes." 3

    assert_encryption_key

    local owner runtime
    owner="$(owner_user)"
    runtime="$(runtime_user)"
    [[ "$owner" != "$runtime" ]] || fail "SECURITY: DB_USERNAME and APP_DB_RUNTIME_USERNAME must differ." 3
    [[ "$owner" =~ ^[A-Za-z_][A-Za-z0-9_]*$ ]] || fail "DB_USERNAME '$owner' is not a valid PostgreSQL identifier." 3
    [[ "$runtime" =~ ^[A-Za-z_][A-Za-z0-9_]*$ ]] || fail "APP_DB_RUNTIME_USERNAME '$runtime' is not a valid PostgreSQL identifier." 3
    [[ "$APP_STORAGE_ROOT" == /* || "$APP_STORAGE_ROOT" =~ ^[A-Za-z]:[\\/] ]] || fail "APP_STORAGE_ROOT must be an absolute path." 3
}

check_env() {
    assert_backend_env
    log "init" "Environment configuration passed all launcher checks."
}

# -----------------------------------------------------------------------------
# Dependency checks
# -----------------------------------------------------------------------------
require_cmd() {
    command -v "$1" >/dev/null 2>&1 || fail "Required command '$1' was not found in PATH." 4
}

assert_java21() {
    require_cmd java
    local out major
    out="$(java -version 2>&1 || true)"
    [[ "$out" =~ version\ \"([0-9]+) ]] || fail "Could not determine the Java version: $out" 4
    major="${BASH_REMATCH[1]}"
    [[ $major -ge 21 ]] || fail "Java 21 or newer is required (found $major)." 4
}

assert_docker() {
    require_cmd docker
    docker info >/dev/null 2>&1 || fail "Docker daemon is not running. Start Docker and retry." 4
}

assert_node() {
    require_cmd node
    require_cmd npm
}

# -----------------------------------------------------------------------------
# Database
# -----------------------------------------------------------------------------
db_state() {
    docker inspect --format '{{.State.Status}}|{{if .State.Health}}{{.State.Health.Status}}{{else}}none{{end}}' "$CONTAINER" 2>/dev/null || true
}

container_owned() {
    command -v docker >/dev/null 2>&1 || return 1
    local project
    project="$(docker inspect --format '{{index .Config.Labels "com.docker.compose.project"}}' "$CONTAINER" 2>/dev/null || true)"
    [[ "$project" == "polar-hrms" ]]
}

db_healthy() {
    [[ "$(db_state)" == "running|healthy" ]] && container_owned
}

wait_db_healthy() {
    local timeout="${1:-120}" t=0
    while [[ $t -lt $timeout ]]; do
        db_healthy && return 0
        sleep 2
        t=$((t + 2))
    done
    return 1
}

start_database() {
    assert_docker
    require_env DB_PASSWORD
    if db_healthy; then
        log "db" "PostgreSQL is already running and healthy."
        return 0
    fi
    local db_owner
    db_owner="$(port_owner "$DB_PORT")"
    if [[ -n "$db_owner" ]]; then
        fail "Port $DB_PORT is already in use by PID $db_owner, but it is not the healthy Polar database container. Stop that service or process first." 6
    fi
    if [[ "${DB_PASSWORD:-}" == "change-me" || "${DB_PASSWORD:-}" == "your_secure_password_here" ]]; then
        log "db" "DB_PASSWORD still contains the example placeholder." "WARN"
    fi

    log "db" "Starting PostgreSQL 17..."
    if ! ( cd "$DATABASE_DIR" && docker compose --env-file "$ROOT_ENV" --env-file "$DB_ENV" up -d --remove-orphans ); then
        fail "docker compose up failed." 1
    fi
    log "db" "Waiting for the PostgreSQL healthcheck..."
    if ! wait_db_healthy 120; then
        ( cd "$DATABASE_DIR" && docker compose --env-file "$ROOT_ENV" --env-file "$DB_ENV" logs --tail 60 postgres ) || true
        fail "Database healthcheck timeout." 5
    fi
    log "db" "PostgreSQL 17 is healthy."
}

ensure_database() {
    db_healthy && return 0
    local state
    state="$(db_state)"
    if [[ -z "$state" || "$state" != running* ]]; then
        log "db" "Database is not running; starting it first."
        start_database
        return 0
    fi
    log "db" "Waiting for the PostgreSQL healthcheck..."
    if ! wait_db_healthy 120; then
        ( cd "$DATABASE_DIR" && docker compose --env-file "$ROOT_ENV" --env-file "$DB_ENV" logs --tail 60 postgres ) || true
        fail "Database is running but not healthy." 5
    fi
}

stop_database() {
    command -v docker >/dev/null 2>&1 || { log "db" "Docker is not installed; nothing to stop." "WARN"; return 0; }
    local state
    state="$(db_state)"
    if [[ -z "$state" ]]; then
        if ! docker info >/dev/null 2>&1; then
            log "db" "Docker daemon is not running; no database container is active." "WARN"
            return 0
        fi
        log "db" "Database container does not exist."
        return 0
    fi
    if ! container_owned; then
        log "db" "Container $CONTAINER is not owned by the Polar HRMS Compose project; not stopping it." "WARN"
        return 0
    fi
    [[ "$state" == running* ]] || { log "db" "Database is already stopped."; return 0; }

    log "db" "Stopping PostgreSQL..."
    if ! ( cd "$DATABASE_DIR" && docker compose --env-file "$ROOT_ENV" --env-file "$DB_ENV" stop ); then
        fail "docker compose stop failed." 1
    fi
    log "db" "PostgreSQL stopped."
}

remove_database() {
    assert_docker
    if [[ -n "$(db_state)" ]] && ! container_owned; then
        fail "Container $CONTAINER is not owned by the Polar HRMS Compose project; refusing to remove it." 1
    fi
    local pid
    pid="$(load_pid backend)"
    if { [[ -n "$pid" ]] && is_running "$pid"; } || [[ -n "$(port_owner "$BACKEND_PORT")" ]]; then
        log "db" "Stopping the backend before removing its database..."
        stop_backend quiet
    fi
    log "db" "Removing the database container and volume..."
    if ! ( cd "$DATABASE_DIR" && docker compose --env-file "$ROOT_ENV" --env-file "$DB_ENV" down -v --remove-orphans ); then
        fail "docker compose down failed." 1
    fi
    remove_pid backend
    MIGRATIONS_RAN=0
    log "db" "Database container and volume removed. The next start creates an empty database."
}

database_status() {
    command -v docker >/dev/null 2>&1 || { log "db" "Docker is not installed." "WARN"; return 0; }
    local state
    state="$(db_state)"
    if [[ -z "$state" ]]; then
        log "db" "Not created / not running (container missing)." "WARN"
        return 0
    fi
    local status health
    status="${state%%|*}"
    health="${state#*|}"
    log "db" "Container: $status (health: $health)"
}

# -----------------------------------------------------------------------------
# PostgreSQL role and grant repair
# -----------------------------------------------------------------------------
psql_stdin() {
    local user="$1" sql="$2"
    printf '%s\n' "$sql" | docker exec -i "$CONTAINER" \
        psql -U "$user" -d "$DB_NAME" -X -q -v ON_ERROR_STOP=1 -f - 2>&1
}

# Single-value query: strip the trailing newline and any surrounding spaces
# (tr -d '[:space:]' would also join multi-line results into one line).
psql_scalar() {
    local sql="$1" user="${2:-$(owner_user)}" out
    out="$(docker exec -i "$CONTAINER" psql -U "$user" -d "$DB_NAME" -X -tA -v ON_ERROR_STOP=1 -c "$sql" 2>/dev/null)" || return 1
    out="${out//$'\r'/}"
    out="${out//$'\n'/}"
    printf '%s' "$out" | sed -e 's/^[[:space:]]*//' -e 's/[[:space:]]*$//'
}

# Multi-row query (one row per line, fields joined by the query itself).
psql_rows() {
    local sql="$1" user="${2:-$(owner_user)}" out
    out="$(docker exec -i "$CONTAINER" psql -U "$user" -d "$DB_NAME" -X -tA -v ON_ERROR_STOP=1 -c "$sql" 2>/dev/null)" || return 1
    printf '%s' "${out//$'\r'/}"
}

runtime_login_ok() {
    local user="$1" pass="$2"
    PGPASSWORD="$pass" docker exec -e PGPASSWORD "$CONTAINER" \
        psql -h 127.0.0.1 -U "$user" -d "$DB_NAME" -X -tAc 'SELECT 1;' >/dev/null 2>&1
}

ensure_runtime_role() {
    local runtime pass escaped exists out grant_sql
    runtime="$(runtime_user)"
    pass="${APP_DB_RUNTIME_PASSWORD:-}"
    [[ -n "$pass" ]] || fail "APP_DB_RUNTIME_PASSWORD is required to create/repair the runtime role." 3
    [[ "$runtime" =~ ^[A-Za-z_][A-Za-z0-9_]*$ ]] || fail "Invalid runtime role name '$runtime'." 3

    exists="$(psql_scalar "SELECT 1 FROM pg_roles WHERE rolname = '$runtime';")" || fail "Could not query pg_roles." 1
    escaped="${pass//\'/\'\'}"

    if [[ "$exists" != "1" ]]; then
        log "db" "Creating runtime role '$runtime'..."
        out="$(psql_stdin "$(owner_user)" "CREATE ROLE $runtime LOGIN PASSWORD '$escaped' NOSUPERUSER NOCREATEDB NOCREATEROLE NOBYPASSRLS;")" \
            || { printf '%s\n' "$out"; fail "Could not create runtime role '$runtime'." 1; }
        log "db" "Runtime role '$runtime' created."
    elif ! runtime_login_ok "$runtime" "$pass"; then
        log "db" "Runtime role '$runtime' exists but the password does not match; repairing..." "WARN"
        out="$(psql_stdin "$(owner_user)" "ALTER ROLE $runtime WITH PASSWORD '$escaped';")" \
            || { printf '%s\n' "$out"; fail "Could not repair the password for '$runtime'." 1; }
        runtime_login_ok "$runtime" "$pass" || fail "Runtime role '$runtime' still cannot log in." 1
        log "db" "Runtime role '$runtime' password repaired."
    else
        log "db" "Runtime role '$runtime' exists and the password is valid."
    fi

    grant_sql=$(cat <<'SQL'
DO $$
DECLARE
    schema_name text;
BEGIN
    FOR schema_name IN
        SELECT nspname FROM pg_namespace WHERE nspname LIKE 'polar_%'
    LOOP
        EXECUTE format('GRANT USAGE ON SCHEMA %I TO __RUNTIME__', schema_name);
        EXECUTE format('GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA %I TO __RUNTIME__', schema_name);
        EXECUTE format('GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA %I TO __RUNTIME__', schema_name);
        EXECUTE format('GRANT EXECUTE ON ALL FUNCTIONS IN SCHEMA %I TO __RUNTIME__', schema_name);
        EXECUTE format('ALTER DEFAULT PRIVILEGES IN SCHEMA %I GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO __RUNTIME__', schema_name);
        EXECUTE format('ALTER DEFAULT PRIVILEGES IN SCHEMA %I GRANT USAGE, SELECT ON SEQUENCES TO __RUNTIME__', schema_name);
        EXECUTE format('ALTER DEFAULT PRIVILEGES IN SCHEMA %I GRANT EXECUTE ON FUNCTIONS TO __RUNTIME__', schema_name);
    END LOOP;
END
$$;
SQL
)
    grant_sql="${grant_sql//__RUNTIME__/$runtime}"
    out="$(psql_stdin "$(owner_user)" "$grant_sql")" \
        || { printf '%s\n' "$out"; fail "Could not apply runtime grants to '$runtime'." 1; }
}

# -----------------------------------------------------------------------------
# Migrations
# -----------------------------------------------------------------------------
find_backend_jar() {
    ls -1t "$BACKEND_DIR"/target/polar-hrms-*.jar 2>/dev/null \
        | grep -v -E '(sources|javadoc|original)' | head -1 || true
}

jar_has_migrator() {
    local jar="$1"
    [[ -n "$jar" && -f "$jar" ]] || return 1
    jar tf "$jar" 2>/dev/null | grep -q 'FlywayMigrator.class'
}

jar_has_launcher() {
    local jar="$1" entries
    [[ -n "$jar" && -f "$jar" ]] || return 1
    entries="$(jar tf "$jar" 2>/dev/null)" || return 1
    grep -q 'org/springframework/boot/loader/launch/JarLauncher.class' <<< "$entries" &&
        grep -q 'org/springframework/boot/loader/launch/PropertiesLauncher.class' <<< "$entries"
}

build_backend() {
    assert_java21
    require_cmd mvn
    local logf errf
    logf="$(log_file backend-build)"
    errf="$(log_file backend-build-error)"
    log "api" "Building the backend JAR (mvn -DskipTests clean package)..."
    if ! ( cd "$BACKEND_DIR" && mvn -DskipTests clean package >"$logf" 2>"$errf" ); then
        tail -40 "$logf" 2>/dev/null || true
        tail -40 "$errf" 2>/dev/null || true
        fail "Backend build failed." 1
    fi
    BACKEND_JAR="$(find_backend_jar)"
    [[ -n "$BACKEND_JAR" ]] || fail "Backend build finished but no runnable JAR was found." 1
    log "api" "Built: $(basename "$BACKEND_JAR")"
}

resolve_backend_jar() {
    local require_migrator="${1:-0}"
    BACKEND_JAR="$(find_backend_jar)"
    [[ -n "$BACKEND_JAR" ]] || build_backend
    if ! jar_has_launcher "$BACKEND_JAR"; then
        log "api" "The backend JAR does not contain the Spring Boot launcher; rebuilding..." "WARN"
        build_backend
        jar_has_launcher "$BACKEND_JAR" || fail "Rebuilt JAR still does not contain the Spring Boot launcher. Check backend/pom.xml and rebuild." 1
    fi
    if [[ "$require_migrator" -eq 1 ]] && ! jar_has_migrator "$BACKEND_JAR"; then
        log "api" "The JAR does not contain the standalone migration runner; rebuilding..." "WARN"
        build_backend
        jar_has_migrator "$BACKEND_JAR" || fail "Rebuilt JAR still does not contain FlywayMigrator." 1
    fi
}

run_database_migrations() {
    assert_docker
    ensure_database
    require_env DB_URL DB_USERNAME DB_PASSWORD APP_DB_RUNTIME_PASSWORD APP_ENCRYPTION_MASTER_KEY
    assert_java21
    resolve_backend_jar 1

    local logf errf
    logf="$(log_file flyway)"
    errf="$(log_file flyway-error)"
    log "migrate" "Running Flyway migrations (standalone, no web server)..."
    if ! java -Duser.timezone=Asia/Kolkata \
        -Dloader.main=com.polar.hrms.platform.tools.FlywayMigrator \
        -cp "$BACKEND_JAR" \
        org.springframework.boot.loader.launch.PropertiesLauncher >"$logf" 2>"$errf"; then
        tail -40 "$logf" 2>/dev/null || true
        tail -40 "$errf" 2>/dev/null || true
        fail "Database migration failed." 1
    fi

    grep '^\[flyway\]' "$logf" 2>/dev/null | while IFS= read -r line; do
        log "migrate" "$line"
    done || true
    grep -q '^\[flyway\]' "$logf" 2>/dev/null || log "migrate" "Flyway completed successfully."

    ensure_runtime_role
    MIGRATIONS_RAN=1
    log "migrate" "Database migrations completed successfully."
}

run_database_repair() {
    assert_docker
    ensure_database
    require_env DB_URL DB_USERNAME DB_PASSWORD APP_DB_RUNTIME_PASSWORD APP_ENCRYPTION_MASTER_KEY
    assert_java21
    resolve_backend_jar 1

    local logf errf
    logf="$(log_file flyway)"
    errf="$(log_file flyway-error)"
    log "repair" "Running Flyway schema-history repair (standalone, no web server)..."
    if ! java -Duser.timezone=Asia/Kolkata \
        -Dloader.main=com.polar.hrms.platform.tools.FlywayMigrator \
        -cp "$BACKEND_JAR" \
        org.springframework.boot.loader.launch.PropertiesLauncher repair >"$logf" 2>"$errf"; then
        tail -40 "$logf" 2>/dev/null || true
        tail -40 "$errf" 2>/dev/null || true
        fail "Flyway schema-history repair failed." 1
    fi

    grep '^\[flyway\]' "$logf" 2>/dev/null | while IFS= read -r line; do
        log "repair" "$line"
    done || true
    grep -q '^\[flyway\]' "$logf" 2>/dev/null || log "repair" "Flyway schema-history repair completed successfully."
    log "repair" "Flyway schema-history repair completed. Run --action migrate-db next."
}

# -----------------------------------------------------------------------------
# Backend
# -----------------------------------------------------------------------------
backend_healthy() {
    local body
    body="$(http_get "http://localhost:$BACKEND_PORT/api/v1/health")" || return 1
    grep -Eq '"status"[[:space:]]*:[[:space:]]*"UP"' <<< "$body" &&
        grep -Eq '"service"[[:space:]]*:[[:space:]]*"polar-hrms"' <<< "$body"
}

assert_backend_startable() {
    local owner
    owner="$(port_owner "$BACKEND_PORT")"
    [[ -z "$owner" ]] && return 0

    if backend_healthy; then
        save_pid backend "$owner"
        log "api" "Backend is already running (PID $owner) and healthy."
        return 1
    fi
    fail "Port $BACKEND_PORT is already in use by PID $owner, but it is not a healthy Polar backend. Stop it first." 6
}

start_backend() {
    # Reload .env on every start so edits made while the menu is open (for
    # example adding DEMO_ADMIN_PASSWORD) reach the JVM instead of using the
    # stale environment loaded when the launcher process began.
    load_env_files
    log_billing_key_status

    require_env DB_URL DB_USERNAME DB_PASSWORD APP_DB_RUNTIME_USERNAME APP_DB_RUNTIME_PASSWORD JWT_SECRET APP_ENCRYPTION_MASTER_KEY
    assert_backend_startable || return 0
    assert_backend_env
    assert_docker
    ensure_database

    if [[ $MIGRATIONS_RAN -ne 1 ]]; then
        run_database_migrations
    else
        ensure_runtime_role
    fi

    resolve_backend_jar 0
    local logf errf profile pid t=0
    logf="$(log_file backend)"
    errf="$(log_file backend-error)"
    profile="${SPRING_PROFILES_ACTIVE:-dev}"

    # APP_PLATFORM_ADMIN_PASSWORD and DEMO_ADMIN_PASSWORD are exported from
    # backend/.env and inherited by the JVM; they are never placed on the Java
    # command line (see load_env_files).
    if [[ -z "${APP_PLATFORM_ADMIN_PASSWORD:-}" ]]; then
        log "api" "APP_PLATFORM_ADMIN_PASSWORD is not set; platform administrator login will be unavailable." "WARN"
    fi

    # Local demo tenant seeding is opt-in and on only through this launcher.
    if [[ "$profile" != "prod" ]]; then
        export DEMO_SEED_ENABLED="${DEMO_SEED_ENABLED:-true}"
        if [[ -z "${DEMO_ADMIN_PASSWORD:-}" ]]; then
            log "api" "DEMO_ADMIN_PASSWORD is not set; the demo tenant will not be seeded." "WARN"
        fi
    fi

    # Credentials are inherited from the exported .env values. They are not
    # placed on the command line.
    nohup java -Duser.timezone=Asia/Kolkata \
        -Dspring.profiles.active="$profile" \
        -Dspring.datasource.hikari.initialization-fail-timeout=30000 \
        -jar "$BACKEND_JAR" >"$logf" 2>"$errf" &
    pid=$!
    save_pid backend "$pid"
    log "api" "Started (PID $pid) - log: $logf"

    while [[ $t -lt 150 ]]; do
        if ! is_running "$pid"; then
            log "api" "The backend process exited during startup." "ERROR"
            tail -60 "$logf" 2>/dev/null || true
            tail -40 "$errf" 2>/dev/null || true
            fail "Backend failed to start." 1
        fi
        if backend_healthy; then
            local owner
            owner="$(port_owner "$BACKEND_PORT")"
            [[ -n "$owner" ]] && save_pid backend "$owner"
            log "api" "Health check passed."
            show_flyway_status || true
            return 0
        fi
        sleep 2
        t=$((t + 2))
    done

    log "api" "Backend did not pass its health check within 150 seconds." "ERROR"
    tail -60 "$logf" 2>/dev/null || true
    tail -40 "$errf" 2>/dev/null || true
    fail "Backend health-check timeout." 5
}

stop_backend() {
    local quiet="${1:-}"
    stop_by_pid backend
    if ! wait_port_free "$BACKEND_PORT" 20; then
        [[ -n "$quiet" ]] || log "api" "Port $BACKEND_PORT is still in use after stopping the backend." "WARN"
        return 0
    fi
    [[ -n "$quiet" ]] || log "api" "Backend stopped."
}

backend_status() {
    local pid owner
    pid="$(load_pid backend)"
    if [[ -n "$pid" ]] && is_running "$pid"; then
        if backend_healthy; then
            log "api" "Running (PID $pid) - healthy"
        else
            log "api" "Running (PID $pid) - health check failed" "WARN"
        fi
        return 0
    fi
    owner="$(port_owner "$BACKEND_PORT")"
    if [[ -n "$owner" ]]; then
        if backend_healthy; then
            log "api" "Running (PID $owner, untracked) - healthy"
        else
            log "api" "Port $BACKEND_PORT held by PID $owner (untracked) - health check failed" "WARN"
        fi
    else
        log "api" "Not running" "WARN"
    fi
}

follow_backend_logs() { tail -f "$(log_file backend)"; }
follow_backend_error_logs() { tail -f "$(log_file backend-error)"; }

# -----------------------------------------------------------------------------
# HTTP helper and frontend
# -----------------------------------------------------------------------------
http_get() {
    local url="$1"
    if command -v curl >/dev/null 2>&1; then
        curl -fsS --max-time 5 "$url" 2>/dev/null
    elif command -v wget >/dev/null 2>&1; then
        wget -q -O - --timeout=5 "$url" 2>/dev/null
    else
        return 1
    fi
}

frontend_ready() {
    http_get "http://localhost:$FRONTEND_PORT" >/dev/null 2>&1
}

port_is_repo_frontend() {
    local owner="$1"
    is_polar_process frontend "$owner"
}

assert_stack_ports_available() {
    local owner
    owner="$(port_owner "$DB_PORT")"
    if [[ -n "$owner" ]] && ! db_healthy; then
        fail "Port $DB_PORT is already in use by PID $owner, but it is not the healthy Polar database container. Stop that service or process first." 6
    fi
    owner="$(port_owner "$BACKEND_PORT")"
    if [[ -n "$owner" ]] && ! backend_healthy; then
        fail "Port $BACKEND_PORT is already in use by PID $owner, but it is not a healthy Polar backend. Stop that service or process first." 6
    fi
    owner="$(port_owner "$FRONTEND_PORT")"
    if [[ -n "$owner" ]] && { ! frontend_ready || ! port_is_repo_frontend "$owner"; }; then
        fail "Port $FRONTEND_PORT is already in use by PID $owner, but it is not the Polar frontend. Stop that service or process first." 6
    fi
    owner="$(port_owner "$MANAGEMENT_PORT")"
    if [[ -n "$owner" ]]; then
        fail "Port $MANAGEMENT_PORT is already in use by PID $owner, but it is not a Polar management listener. Stop that service or process first." 6
    fi
}

check_ports() {
    assert_stack_ports_available
    log "init" "Ports $FRONTEND_PORT, $BACKEND_PORT, $DB_PORT and $MANAGEMENT_PORT are free or owned by the Polar stack."
}

assert_frontend_startable() {
    local owner
    owner="$(port_owner "$FRONTEND_PORT")"
    [[ -z "$owner" ]] && return 0
    if frontend_ready && port_is_repo_frontend "$owner"; then
        save_pid frontend "$owner"
        log "web" "Frontend is already running (PID $owner)."
        return 1
    fi
    fail "Port $FRONTEND_PORT is already in use by PID $owner, but it is not the Polar frontend. Stop it first." 6
}

start_frontend() {
    assert_frontend_startable || return 0
    assert_node

    if [[ ! -d "$FRONTEND_DIR/node_modules" ]]; then
        log "web" "Installing npm dependencies (frontend/node_modules is missing)..."
        if ! ( cd "$FRONTEND_DIR" && npm install >"$(log_file frontend-install)" 2>"$(log_file frontend-install-error)" ); then
            tail -40 "$(log_file frontend-install)" 2>/dev/null || true
            tail -40 "$(log_file frontend-install-error)" 2>/dev/null || true
            fail "npm install failed." 1
        fi
    fi

    local logf errf pid t=0 vite
    logf="$(log_file frontend)"
    errf="$(log_file frontend-error)"
    vite="$FRONTEND_DIR/node_modules/vite/bin/vite.js"
    [[ -f "$vite" ]] || fail "Vite is not installed at $vite. Remove frontend/node_modules and start the frontend again to reinstall." 4

    cd "$FRONTEND_DIR" && nohup node "$vite" --port "$FRONTEND_PORT" --strictPort >"$logf" 2>"$errf" &
    pid=$!
    save_pid frontend "$pid"
    log "web" "Started (PID $pid) - log: $logf"

    while [[ $t -lt 120 ]]; do
        local owner
        owner="$(port_owner "$FRONTEND_PORT")"
        if frontend_ready; then
            [[ -n "$owner" ]] && save_pid frontend "$owner"
            log "web" "Vite dev server is ready on http://localhost:$FRONTEND_PORT"
            return 0
        fi
        if ! is_running "$pid" && [[ -z "$owner" ]]; then
            log "web" "The frontend process exited during startup." "ERROR"
            tail -50 "$logf" 2>/dev/null || true
            tail -50 "$errf" 2>/dev/null || true
            fail "Frontend failed to start." 1
        fi
        sleep 2
        t=$((t + 2))
    done

    log "web" "Frontend did not become ready within 120 seconds." "ERROR"
    tail -60 "$logf" 2>/dev/null || true
    tail -40 "$errf" 2>/dev/null || true
    fail "Frontend health-check timeout." 5
}

stop_frontend() {
    local quiet="${1:-}"
    stop_by_pid frontend
    if ! wait_port_free "$FRONTEND_PORT" 20; then
        [[ -n "$quiet" ]] || log "web" "Port $FRONTEND_PORT is still in use after stopping the frontend." "WARN"
        return 0
    fi
    [[ -n "$quiet" ]] || log "web" "Frontend stopped."
}

frontend_status() {
    local pid owner
    pid="$(load_pid frontend)"
    owner="$(port_owner "$FRONTEND_PORT")"
    if [[ -n "$pid" ]] && is_running "$pid"; then
        if frontend_ready; then log "web" "Running (PID $pid) - HTTP 200"
        else log "web" "Running (PID $pid) - not responding yet" "WARN"; fi
        return 0
    fi
    if [[ -n "$owner" ]]; then
        if frontend_ready; then log "web" "Running (PID $owner, untracked) - HTTP 200"
        else log "web" "Port $FRONTEND_PORT held by PID $owner (untracked) - not responding" "WARN"; fi
        return 0
    fi
    log "web" "Not running" "WARN"
}

follow_frontend_logs() { tail -f "$(log_file frontend)"; }

# -----------------------------------------------------------------------------
# Combined actions and status
# -----------------------------------------------------------------------------
start_all() {
    log "init" "Starting the full stack..."
    assert_backend_env
    assert_java21
    assert_docker
    assert_node
    assert_stack_ports_available
    start_database
    run_database_migrations
    start_backend
    start_frontend
    show_summary
}

stop_all() {
    log "init" "Stopping all services..."
    stop_frontend quiet
    stop_backend quiet
    stop_database
    log "init" "All services stopped."
}

restart_all() {
    stop_all
    sleep 2
    start_all
}

show_flyway_status() {
    db_healthy || return 0
    local sql rows line
    sql="SELECT installed_rank || ' | ' || version || ' | ' || description || ' | ' || CASE WHEN success THEN 'OK' ELSE 'FAILED' END || ' | ' || to_char(installed_on, 'YYYY-MM-DD HH24:MI') FROM flyway_schema_history ORDER BY installed_rank DESC LIMIT 5;"
    rows="$(psql_rows "$sql")" || {
        log "db" "Flyway history is not available yet (no migrations applied)." "WARN"
        return 0
    }
    [[ -n "$rows" ]] || { log "db" "Flyway history is empty." "WARN"; return 0; }

    printf '\n'
    rule "  DATABASE MIGRATION STATUS" "$C_CYAN"
    rule "  ----------------------------------------------------------" "$C_GRAY"
    printf '%b  rank | version | description | state | installed%b\n' "$C_GRAY" "$C_RESET"
    while IFS= read -r line; do
        [[ -n "$line" ]] && printf '%b  %s%b\n' "$C_GRAY" "$line" "$C_RESET"
    done <<< "$rows"
    rule "  ----------------------------------------------------------" "$C_GRAY"
}

show_full_status() {
    database_status
    backend_status
    frontend_status
    db_healthy && show_flyway_status || true
}

show_summary() {
    local b f
    b="$(port_owner "$BACKEND_PORT")"; [[ -z "$b" ]] && b="$(load_pid backend)"
    f="$(port_owner "$FRONTEND_PORT")"; [[ -z "$f" ]] && f="$(load_pid frontend)"

    printf '\n'
    rule "================================================================" "$C_CYAN"
    printf '%b  POLAR HRMS - STACK READY%b\n' "$C_BOLD" "$C_RESET"
    rule "================================================================" "$C_CYAN"
    log "init" "Backend API:      http://localhost:$BACKEND_PORT/api/v1"
    log "init" "Swagger UI:       http://localhost:$BACKEND_PORT/swagger-ui.html"
    log "init" "Actuator Health:  http://localhost:$BACKEND_PORT/actuator/health"
    log "init" "API Health:       http://localhost:$BACKEND_PORT/api/v1/health"
    log "init" "Frontend:         http://localhost:$FRONTEND_PORT"
    log "init" "Database:         localhost:$DB_PORT (container: $CONTAINER)"
    log "init" "Management:       http://localhost:$MANAGEMENT_PORT (prod profile)"
    [[ -n "$b" ]] && log "init" "Backend PID:      $b"
    [[ -n "$f" ]] && log "init" "Frontend PID:     $f"
    show_flyway_status || true
    rule "================================================================" "$C_CYAN"
    log "init" "Stop everything later with menu option 15, --action stop-all, or scripts/polar-hrms-stop.sh."
}

# -----------------------------------------------------------------------------
# Backup and restore
# -----------------------------------------------------------------------------
list_backup_files() {
    # Newest first. The glob keeps paths with spaces safe.
    local files=("$BACKUP_DIR"/*.dump)
    [[ -e "${files[0]}" ]] || return 0
    ls -1t "${files[@]}" 2>/dev/null
}

backup_database() {
    assert_docker
    ensure_database

    local ts name file remote container_path size
    ts="$(date '+%Y%m%d-%H%M%S')"
    name="polar_hrms_$ts.dump"
    file="$BACKUP_DIR/$name"
    remote="/tmp/$name"
    container_path="$CONTAINER:$remote"

    log "db" "Backing up the database to $file ..."
    # MSYS_NO_PATHCONV keeps Git Bash on Windows from rewriting /tmp paths
    # into Windows paths before Docker sees them.
    if ! MSYS_NO_PATHCONV=1 docker exec "$CONTAINER" pg_dump -U "$(owner_user)" -d "$DB_NAME" -Fc -f "$remote"; then
        MSYS_NO_PATHCONV=1 docker exec "$CONTAINER" rm -f "$remote" 2>/dev/null || true
        fail "pg_dump failed." 1
    fi

    if ! MSYS_NO_PATHCONV=1 docker exec "$CONTAINER" pg_restore -l "$remote" >/dev/null 2>&1; then
        MSYS_NO_PATHCONV=1 docker exec "$CONTAINER" rm -f "$remote" 2>/dev/null || true
        fail "The new dump cannot be read by pg_restore." 1
    fi

    if ! docker cp "$container_path" "$file"; then
        MSYS_NO_PATHCONV=1 docker exec "$CONTAINER" rm -f "$remote" 2>/dev/null || true
        rm -f "$file"
        fail "Could not copy the dump out of the container." 1
    fi
    MSYS_NO_PATHCONV=1 docker exec "$CONTAINER" rm -f "$remote" 2>/dev/null || true

    [[ -s "$file" ]] || { rm -f "$file"; fail "The backup file is missing or empty." 1; }
    size="$(du -h "$file" | cut -f1)"
    log "db" "Backup complete and verified: $file ($size)"
}

list_backups() {
    local file size when
    local files=()
    while IFS= read -r file; do files+=("$file"); done < <(list_backup_files)
    if [[ ${#files[@]} -eq 0 ]]; then
        log "db" "No backups found in $BACKUP_DIR" "WARN"
        return 0
    fi
    log "db" "Backups in $BACKUP_DIR (newest first):"
    for file in "${files[@]}"; do
        size="$(du -h "$file" | cut -f1)"
        when="$(date -r "$file" '+%Y-%m-%d %H:%M:%S' 2>/dev/null || stat -c '%y' "$file" 2>/dev/null | cut -d. -f1 || stat -f '%Sm' -t '%Y-%m-%d %H:%M:%S' "$file" 2>/dev/null || true)"
        log "db" "  $(basename "$file") - $size - $when"
    done
}

select_backup_file() {
    RESTORE_FILE=""
    if [[ -n "$OPT_BACKUP_FILE" ]]; then
        RESTORE_FILE="$OPT_BACKUP_FILE"
        if [[ "$RESTORE_FILE" != /* && ! -f "$RESTORE_FILE" ]]; then
            RESTORE_FILE="$BACKUP_DIR/$OPT_BACKUP_FILE"
        fi
        [[ -f "$RESTORE_FILE" ]] || fail "Backup file not found: $OPT_BACKUP_FILE" 3
        return 0
    fi

    local files=() file
    while IFS= read -r file; do files+=("$file"); done < <(list_backup_files)
    [[ ${#files[@]} -gt 0 ]] || fail "No backups found in $BACKUP_DIR. Create one with menu option 18 first." 1

    if [[ $IN_MENU -eq 0 ]]; then
        RESTORE_FILE="${files[0]}"
        log "db" "No --backup-file supplied; restoring the newest backup: $(basename "$RESTORE_FILE")"
        return 0
    fi

    printf '\nAvailable backups (newest first):\n'
    local i
    for i in "${!files[@]}"; do
        printf '  %d. %s - %s\n' "$((i + 1))" "$(basename "${files[i]}")" "$(du -h "${files[i]}" | cut -f1)"
    done
    local choice
    read -r -p "Select a backup number (1-${#files[@]}) or 0 to cancel: " choice
    if [[ ! "$choice" =~ ^[0-9]+$ ]] || [[ "$choice" -lt 1 || "$choice" -gt ${#files[@]} ]]; then
        fail "Restore cancelled." 1
    fi
    RESTORE_FILE="${files[$((choice - 1))]}"
}

restore_database() {
    assert_docker
    ensure_database
    select_backup_file

    local remote container_path version backend_was_running=0 bpid
    remote="/tmp/polar_restore.dump"
    container_path="$CONTAINER:$remote"

    bpid="$(load_pid backend)"
    if { [[ -n "$bpid" ]] && is_running "$bpid"; } || [[ -n "$(port_owner "$BACKEND_PORT")" ]]; then
        backend_was_running=1
    fi

    log "db" "Restoring from $RESTORE_FILE ..."
    if ! docker cp "$RESTORE_FILE" "$container_path"; then
        fail "Could not copy the backup into the container." 1
    fi

    if ! MSYS_NO_PATHCONV=1 docker exec "$CONTAINER" pg_restore -l "$remote" >/dev/null 2>&1; then
        MSYS_NO_PATHCONV=1 docker exec "$CONTAINER" rm -f "$remote" 2>/dev/null || true
        fail "Backup '$(basename "$RESTORE_FILE")' is corrupt or truncated." 1
    fi

    if [[ $backend_was_running -eq 1 ]]; then
        log "db" "Stopping the backend so it cannot hold locks during the restore..."
        stop_backend quiet
    fi

    if ! MSYS_NO_PATHCONV=1 docker exec "$CONTAINER" pg_restore -U "$(owner_user)" -d "$DB_NAME" \
        --clean --if-exists --no-owner --no-privileges --single-transaction "$remote"; then
        MSYS_NO_PATHCONV=1 docker exec "$CONTAINER" rm -f "$remote" 2>/dev/null || true
        log "db" "Restore failed; the transaction was rolled back and the database is unchanged." "ERROR"
        if [[ $backend_was_running -eq 1 ]]; then
            log "db" "Restarting the backend after the failed restore..."
            start_backend || true
        fi
        fail "Database restore failed." 1
    fi
    MSYS_NO_PATHCONV=1 docker exec "$CONTAINER" rm -f "$remote" 2>/dev/null || true

    version="$(psql_scalar "SELECT version FROM public.flyway_schema_history WHERE success ORDER BY installed_rank DESC LIMIT 1;" || echo unknown)"
    log "db" "Restore complete: $(basename "$RESTORE_FILE") (Flyway schema version $version)"

    ensure_runtime_role
    MIGRATIONS_RAN=1
    if ! run_database_migrations; then
        fail "Restore completed, but post-restore migrations failed. Run menu option 21 after fixing the error." 1
    fi

    if [[ $backend_was_running -eq 1 ]]; then
        log "db" "Restarting the backend after the restore..."
        start_backend
    fi
    log "db" "Database restore completed successfully."
}

# -----------------------------------------------------------------------------
# Menu
# -----------------------------------------------------------------------------
show_banner() {
    [[ -t 1 ]] && clear 2>/dev/null || true
    rule "================================================================" "$C_CYAN"
    printf '%b  POLAR HRMS LAUNCHER  v1.1.0%b\n' "$C_BOLD" "$C_RESET"
    printf '%b  Multi-tenant SaaS HR platform for India%b\n' "$C_CYAN" "$C_RESET"
    rule "================================================================" "$C_CYAN"
}

show_menu() {
    show_banner
    section "Database"
    echo "    1. Start Database"
    echo "    2. Stop Database"
    echo "    3. Remove Database + Volumes (deletes local data)"
    echo "    4. Database Status"

    section "Backend"
    echo "    5. Start Backend"
    echo "    6. Stop Backend"
    echo "    7. Backend Status"
    echo "    8. Follow Backend Logs"
    echo "    9. Follow Backend Error Logs"

    section "Frontend"
    echo "   10. Start Frontend"
    echo "   11. Stop Frontend"
    echo "   12. Frontend Status"
    echo "   13. Follow Frontend Logs"

    section "Full Stack"
    echo "   14. Start All (Database + Backend + Frontend)"
    echo "   15. Stop All"
    echo "   16. Restart All"
    echo "   17. Show Full Status"

    section "Database Management"
    echo "   18. Backup Database"
    echo "   19. List Backups"
    echo "   20. Restore Database"
    echo "   21. Run Database Migrations (Flyway)"

    echo ""
    printf '%b    0. Exit%b\n\n' "$C_RED" "$C_RESET"
}

run_action() {
    case "$1" in
        1)  start_database ;;
        2)  stop_database ;;
        3)  remove_database ;;
        4)  database_status ;;
        5)  start_backend ;;
        6)  stop_backend ;;
        7)  backend_status ;;
        8)  follow_backend_logs ;;
        9)  follow_backend_error_logs ;;
        10) start_frontend ;;
        11) stop_frontend ;;
        12) frontend_status ;;
        13) follow_frontend_logs ;;
        14) start_all ;;
        15) stop_all ;;
        16) restart_all ;;
        17) show_full_status ;;
        18) backup_database ;;
        19) list_backups ;;
        20) restore_database ;;
        21) run_database_migrations ;;
        *)  fail "Invalid menu choice: $1" 2 ;;
    esac
}

run_named_action() {
    case "$1" in
        start-all)       start_all ;;
        stop-all)        stop_all ;;
        restart-all)     restart_all ;;
        status)          show_full_status ;;
        start-db)        start_database ;;
        stop-db)         stop_database ;;
        remove-db)       remove_database ;;
        db-status)       database_status ;;
        start-backend)   start_backend ;;
        stop-backend)    stop_backend ;;
        backend-status)  backend_status ;;
        start-frontend)  start_frontend ;;
        stop-frontend)   stop_frontend ;;
        frontend-status) frontend_status ;;
        backup-db)       backup_database ;;
        list-backups)    list_backups ;;
        restore-db)      restore_database ;;
        migrate-db)      run_database_migrations ;;
        repair-db)       run_database_repair ;;
        check-env)       check_env ;;
        check-ports)     check_ports ;;
        *)               fail "Unknown action '$1'. Use --help for the action list." 2 ;;
    esac
}

usage() {
    cat <<'EOF'
Usage:
  ./polar-hrms-start.sh                          Interactive menu
  ./polar-hrms-start.sh --action <action>        Run one action
  ./polar-hrms-start.sh --help                   Show this help

Actions:
  start-all, stop-all, restart-all, status
  start-db, stop-db, remove-db, db-status
  start-backend, stop-backend, backend-status
  start-frontend, stop-frontend, frontend-status
  backup-db, list-backups, restore-db, migrate-db, repair-db, check-env,
  check-ports

Options:
  --backup-file <path>   Backup used by restore-db (default: newest)
  --no-menu              Require an --action instead of opening the menu

Notes:
  start-backend and start-all run pending Flyway migrations, create/repair
  the polar_runtime role, and re-apply runtime grants before the JVM starts.
  restore-db stops the backend during the restore and restarts it afterwards.
  repair-db explicitly realigns Flyway checksums/history; take a verified
  backup and verify the schema before running it, then run migrate-db.
EOF
}

# -----------------------------------------------------------------------------
# Entry point
# -----------------------------------------------------------------------------
ACTION=""
NO_MENU=0

while [[ $# -gt 0 ]]; do
    case "$1" in
        --help|-h)
            usage
            exit 0
            ;;
        --no-menu)
            NO_MENU=1
            shift
            ;;
        --action|-a)
            [[ $# -ge 2 ]] || { usage >&2; exit 2; }
            ACTION="$2"
            shift 2
            ;;
        --action=*)
            ACTION="${1#*=}"
            shift
            ;;
        --backup-file)
            [[ $# -ge 2 ]] || { usage >&2; exit 2; }
            OPT_BACKUP_FILE="$2"
            shift 2
            ;;
        --backup-file=*)
            OPT_BACKUP_FILE="${1#*=}"
            shift
            ;;
        *)
            printf 'Unknown option: %s\n\n' "$1" >&2
            usage >&2
            exit 2
            ;;
    esac
done

if [[ $NO_MENU -eq 1 && -z "$ACTION" ]]; then
    usage >&2
    exit 2
fi

load_env_files

if [[ -n "$ACTION" ]]; then
    run_named_action "$ACTION"
    exit 0
fi

IN_MENU=1
while true; do
    show_menu
    if ! read -r -p "Select option (0-21): " choice; then
        break
    fi
    if [[ "$choice" == "0" ]]; then
        log "init" "Goodbye!"
        break
    fi
    if [[ "$choice" =~ ^[0-9]+$ ]]; then
        choice_number=$((10#$choice))
        if [[ $choice_number -ge 1 && $choice_number -le 21 ]]; then
            # Reload .env files before every menu action so edits made while the
            # menu is open (including shared DB credentials) take effect immediately.
            if ! ( load_env_files && run_action "$choice_number" ); then
                log "init" "Action failed. The menu is still available." "WARN"
            fi
        else
            log "init" "Invalid choice; enter a number from 0 to 21." "WARN"
        fi
    else
        log "init" "Invalid input; enter a number from 0 to 21." "WARN"
    fi
    echo ""
    read -r -p "Press Enter to continue..." _ || break
done
