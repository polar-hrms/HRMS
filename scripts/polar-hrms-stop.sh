#!/usr/bin/env bash
# Stops the isolated Polar HRMS development stack.
#
# Stops only the frontend and backend PIDs recorded by the Polar launcher
# (after verifying their command lines belong to this repository) and the
# PostgreSQL container owned by the Polar HRMS Compose project. Foreign
# processes and containers on the configured ports are never stopped.
#
# Equivalent to:
#   scripts/polar-hrms-start.sh --no-menu --action stop-all
set -Eeuo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
exec bash "$SCRIPT_DIR/polar-hrms-start.sh" --no-menu --action stop-all
