<#
.SYNOPSIS
    Stops the isolated Polar HRMS development stack.

.DESCRIPTION
    Stops only the frontend and backend PIDs recorded by the Polar launcher
    (after verifying their command lines belong to this repository) and the
    PostgreSQL container owned by the Polar HRMS Compose project. Foreign
    processes and containers on the configured ports are never stopped.

    Equivalent to:
      .\scripts\polar-hrms-start.ps1 -NoMenu -Action stop-all
#>

[CmdletBinding()]
param()

$ErrorActionPreference = 'Continue'
$startScript = Join-Path $PSScriptRoot 'polar-hrms-start.ps1'
if (-not (Test-Path -LiteralPath $startScript)) {
    Write-Error "Missing launcher script: $startScript"
    exit 1
}

& $startScript -NoMenu -Action stop-all
$code = $LASTEXITCODE
if ($null -eq $code) { $code = 0 }
exit $code
