#!/usr/bin/env bash
# API-005: OpenAPI contract gate.
#
# Regenerates docs/audit/openapi.json from the running application's
# /v3/api-docs endpoint and fails when the contract changed without a matching
# docs/API_DESIGN.md update. Requires Docker for the Testcontainers database.
#
# Usage:
#   scripts/check-openapi-contract.sh
#   OPENAPI_BASE_REF=origin/main scripts/check-openapi-contract.sh
#
# README §16 API path deviations are accounted for in docs/API_DESIGN.md
# ("README §16 Deviations"). Update that table when adding or changing an
# endpoint that maps a README §16 proposal path.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"

SNAPSHOT="docs/audit/openapi.json"
API_DESIGN="docs/API_DESIGN.md"

# CI-safe defaults. The integration test provisions its own database through
# Testcontainers, but the Spring context still validates these required
# variables. Real environments override them with their own values.
export SPRING_PROFILES_ACTIVE="${SPRING_PROFILES_ACTIVE:-dev}"
export JWT_SECRET="${JWT_SECRET:-ci-only-test-jwt-secret-0123456789abcdef}"
export APP_ENCRYPTION_MASTER_KEY="${APP_ENCRYPTION_MASTER_KEY:-cG9sYXItaHJtcy10ZXN0LW9ubHktYWVzLWtleS0zMmI=}"
export APP_PLATFORM_ADMIN_PASSWORD="${APP_PLATFORM_ADMIN_PASSWORD:-CiOnlyPlatformAdmin#2026}"

BASE_REF="${OPENAPI_BASE_REF:-}"
PUSH_BEFORE="${OPENAPI_PUSH_BEFORE:-}"

# On push events `github.event.before` is the exact previous tip of the pushed
# branch. Prefer it when available so a multi-commit push that updates both the
# contract and docs/API_DESIGN.md is recognized even when the branch is the
# base branch itself. Pull request runs have no push "before" and keep using
# the target base branch.
if [ -n "$PUSH_BEFORE" ] \
    && [ "$PUSH_BEFORE" != "0000000000000000000000000000000000000000" ] \
    && git rev-parse --verify --quiet "${PUSH_BEFORE}^{commit}" >/dev/null 2>&1; then
  BASE_REF="$PUSH_BEFORE"
fi

if [ -n "$BASE_REF" ] && ! git rev-parse --verify --quiet "${BASE_REF}^{commit}" >/dev/null 2>&1; then
  echo "::warning::Base ref ${BASE_REF} is not available in this checkout; falling back to a local base ref."
  BASE_REF=""
fi
if [ -z "$BASE_REF" ]; then
  if git rev-parse --verify --quiet origin/main >/dev/null 2>&1; then
    BASE_REF="origin/main"
  elif git rev-parse --verify --quiet HEAD~1 >/dev/null 2>&1; then
    BASE_REF="HEAD~1"
  fi
fi

# When the base ref points at HEAD (for example a push to main), inspect the
# previous commit instead of producing an empty comparison range.
if [ -n "$BASE_REF" ] \
    && [ "$(git rev-parse "$BASE_REF")" = "$(git rev-parse HEAD)" ] \
    && git rev-parse --verify --quiet HEAD~1 >/dev/null 2>&1; then
  BASE_REF="HEAD~1"
fi

echo "Regenerating ${SNAPSHOT} from /v3/api-docs ..."
(
  cd backend
  mvn -B -ntp -q \
    -Dopenapi.snapshot.write=true \
    -Dtest=OpenApiContractIT \
    -Dsurefire.failIfNoSpecifiedTests=false \
    test
)

if [ ! -s "$SNAPSHOT" ]; then
  echo "::error::${SNAPSHOT} was not generated; the OpenAPI export test failed."
  exit 1
fi

# Normalize CRLF to LF without relying on a GNU-only `sed -i`. The Java test
# already writes LF, but a Windows checkout or a future generator change must
# never turn the line-ending policy into a contract failure.
SNAPSHOT_TMP="$(mktemp)"
trap 'rm -f "$SNAPSHOT_TMP"' EXIT
sed 's/\r$//' "$SNAPSHOT" > "$SNAPSHOT_TMP"
cat "$SNAPSHOT_TMP" > "$SNAPSHOT"
if [ -n "$(tail -c 1 "$SNAPSHOT")" ]; then
  printf '\n' >> "$SNAPSHOT"
fi

if ! git ls-files --error-unmatch "$SNAPSHOT" >/dev/null 2>&1; then
  echo "::error::${SNAPSHOT} is not tracked; commit the baseline with this change."
  exit 1
fi

# Compare the working tree (including staged changes) with HEAD, and ignore
# CR-at-EOL so platform line endings alone can never fail the gate.
if git diff --quiet --ignore-cr-at-eol HEAD -- "$SNAPSHOT"; then
  echo "OpenAPI snapshot matches the committed contract."
  exit 0
fi

CHANGED="$(
  {
    git diff HEAD --name-only
    if [ -n "$BASE_REF" ]; then
      git diff --name-only "${BASE_REF}...HEAD" || true
    fi
  } | sort -u
)"

# Here-string instead of a pipe: `grep -q` exits at the first match, which
# gives the writer SIGPIPE, and `pipefail` would turn that into a false
# contract failure on large diffs.
if grep -Fxq "$API_DESIGN" <<< "$CHANGED"; then
  echo "OpenAPI contract changed and ${API_DESIGN} was updated in the same change."
  git --no-pager diff --stat HEAD -- "$SNAPSHOT"
  exit 0
fi

cat >&2 <<MSG
::error::The OpenAPI schema changed but ${API_DESIGN} was not updated.
Regenerate and review the contract:
  backend: mvn -Dopenapi.snapshot.write=true -Dtest=OpenApiContractIT test
  frontend clients must be updated against the new schema.
Then document the change in ${API_DESIGN} and commit both files together.
MSG

git --no-pager diff --stat HEAD -- "$SNAPSHOT" >&2 || true
exit 1
