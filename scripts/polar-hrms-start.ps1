<#
.SYNOPSIS
    Polar HRMS Universal Launcher - management for database, backend, frontend.

.DESCRIPTION
    Manages the complete Polar HRMS development stack on Windows PowerShell.
    Every menu action is also available non-interactively through -Action.

    The launcher is safe to run repeatedly:
      * database migrations run before the backend starts;
      * the restricted runtime role is created/repaired automatically;
      * runtime grants are re-applied after a restore;
      * healthy services already holding a port are adopted, not killed;
      * secrets are passed to Java through environment variables, not argv.

.NOTES
    Version: 1.1.0
    Exit codes:
      0 success
      1 generic error
      2 bad usage / unknown action
      3 missing or invalid configuration
      4 missing dependency / Docker not running
      5 health-check timeout
      6 port held by an unrelated process
#>

[CmdletBinding()]
param(
    [switch]$NoMenu,
    [string]$Action,
    [string]$BackupFile,
    [switch]$Help
)

Set-StrictMode -Version Latest
# Windows PowerShell 5.1 turns native-command stderr into terminating errors
# when ErrorActionPreference is Stop (even with redirection). Every external
# command is checked through its exit code instead, so Continue is safe here.
$ErrorActionPreference = 'Continue'
$LASTEXITCODE = 0

Add-Type -AssemblyName System.IO.Compression.FileSystem -ErrorAction SilentlyContinue

# ---------------------------------------------------------------------------
# Colors and logging
# ---------------------------------------------------------------------------
try { $script:IsTTY = -not [System.Console]::IsOutputRedirected } catch { $script:IsTTY = $false }

$Color = @{
    RESET  = 'White'
    RED    = 'Red'
    GREEN  = 'Green'
    YELLOW = 'Yellow'
    BLUE   = 'Blue'
    CYAN   = 'Cyan'
    GRAY   = 'DarkGray'
    WHITE  = 'White'
    BOLD   = 'White'
}

function Log {
    param([string]$Component, [string]$Message, [string]$Level = 'INFO')
    $ts = Get-Date -Format 'HH:mm:ss'
    $prefix = "[polar][$Component]"
    $consoleColor = switch ($Level) {
        'ERROR' { $Color.RED }
        'WARN'  { $Color.YELLOW }
        'DEBUG' { $Color.GRAY }
        default { $Color.GREEN }
    }
    if ($script:IsTTY) {
        Write-Host "$ts $prefix $Message" -ForegroundColor $consoleColor
    } else {
        Write-Host "$ts $prefix [$Level] $Message"
    }
}

function Write-Section {
    param([string]$Title)
    Write-Host ''
    Write-Host ("  " + $Title.ToUpperInvariant()) -ForegroundColor $Color.YELLOW
    Write-Host ("  " + ('-' * 52)) -ForegroundColor $Color.GRAY
}

function Write-Rule {
    param([string]$Text, [string]$ColorName = 'CYAN')
    $c = $Color[$ColorName]
    if (-not $c) { $c = 'Cyan' }
    Write-Host $Text -ForegroundColor $c
}

# ---------------------------------------------------------------------------
# Action failure handling
# ---------------------------------------------------------------------------
function Fail-Action {
    param([string]$Message, [int]$Code = 1)
    Log 'error' $Message 'ERROR'
    $ex = New-Object System.Exception($Message)
    $ex.Data['PolarExitCode'] = $Code
    $ex.Data['PolarLogged'] = $true
    throw $ex
}

function Get-ErrorExitCode {
    param($ErrorRecord)
    try {
        if ($ErrorRecord.Exception.Data.Contains('PolarExitCode')) {
            return [int]$ErrorRecord.Exception.Data['PolarExitCode']
        }
    } catch { }
    return 1
}

function Test-ErrorWasLogged {
    param($ErrorRecord)
    try {
        return [bool]$ErrorRecord.Exception.Data.Contains('PolarLogged')
    } catch {
        return $false
    }
}

# ---------------------------------------------------------------------------
# Paths
# ---------------------------------------------------------------------------
$ScriptsDir = $PSScriptRoot
$RepoRoot = (Resolve-Path (Join-Path $ScriptsDir '..')).Path
$BackendDir = Join-Path $RepoRoot 'backend'
$DatabaseDir = Join-Path $RepoRoot 'database'
$FrontendDir = Join-Path $RepoRoot 'frontend'

$ROOT_ENV = Join-Path $RepoRoot '.env'
$ROOT_ENV_EXAMPLE = Join-Path $RepoRoot '.env.example'
$DB_ENV = Join-Path $DatabaseDir '.env'
$DB_ENV_EXAMPLE = Join-Path $DatabaseDir '.env.example'
$BE_ENV = Join-Path $BackendDir '.env'
$BE_ENV_EXAMPLE = Join-Path $BackendDir '.env.example'
$FE_ENV = Join-Path $FrontendDir '.env'
$FE_ENV_EXAMPLE = Join-Path $FrontendDir '.env.example'

$PID_DIR = Join-Path $RepoRoot 'tmp\pids'
$LOG_DIR = Join-Path $RepoRoot 'tmp\logs'
$BACKUP_DIR = Join-Path $RepoRoot 'backups'
foreach ($dir in @($PID_DIR, $LOG_DIR, $BACKUP_DIR)) {
    if (-not (Test-Path -LiteralPath $dir)) {
        New-Item -ItemType Directory -Path $dir -Force | Out-Null
    }
}

$script:ContainerName = 'polar-hrms-postgres'
$script:DatabaseName = 'polar_hrms'
$script:InMenu = $false
$script:MigrationsRan = $false
$script:OptBackupFile = $BackupFile
$script:RootEnvMissing = @()
$script:BackendEnvMissing = @()
$script:LoadedEnvKeys = @{}
$script:DbPort = 5440
$script:BackendPort = 18080
$script:FrontendPort = 15173
$script:ManagementPort = 19090
$script:CompromisedEncryptionKey = 'drDuw5vrRXypvq7KfKilnNKxFMxn5g+tCHPNdaUe/Kc='

function Get-PidFile { param([string]$Name) Join-Path $PID_DIR "$Name.pid" }
function Get-LogFile { param([string]$Name) Join-Path $LOG_DIR "$Name.log" }

# ---------------------------------------------------------------------------
# Process and port helpers
# ---------------------------------------------------------------------------
function Save-Pid {
    param([string]$Name, [int]$ProcessId)
    if (-not (Test-Path -LiteralPath $PID_DIR)) {
        New-Item -ItemType Directory -Path $PID_DIR -Force | Out-Null
    }
    Set-Content -LiteralPath (Get-PidFile $Name) -Value $ProcessId -Encoding ASCII
}

function Load-Pid {
    param([string]$Name)
    $file = Get-PidFile $Name
    if (-not (Test-Path -LiteralPath $file)) { return $null }
    try {
        $text = Get-Content -LiteralPath $file -ErrorAction Stop | Select-Object -First 1
        $value = 0
        if ([int]::TryParse("$text".Trim(), [ref]$value) -and $value -gt 0) {
            return $value
        }
    } catch { }
    Remove-Item -LiteralPath $file -Force -ErrorAction SilentlyContinue
    return $null
}

function Remove-Pid {
    param([string]$Name)
    Remove-Item -LiteralPath (Get-PidFile $Name) -Force -ErrorAction SilentlyContinue
}

function Test-ProcessRunning {
    param([int]$ProcessId)
    if ($ProcessId -le 0) { return $false }
    $process = Get-Process -Id $ProcessId -ErrorAction SilentlyContinue
    return ($null -ne $process)
}

function Get-PortOwnerPid {
    param([int]$Port)
    try {
        $connection = Get-NetTCPConnection -LocalPort $Port -State Listen -ErrorAction Stop |
            Select-Object -First 1
        if ($connection -and [int]$connection.OwningProcess -gt 0) {
            return [int]$connection.OwningProcess
        }
    } catch { }

    try {
        $lines = & netstat.exe -ano 2>$null
        foreach ($line in @($lines)) {
            if ($line -match "^\s*TCP\s+\S+:$Port\s+\S+\s+LISTENING\s+(\d+)\s*$") {
                return [int]$Matches[1]
            }
        }
    } catch { }
    return $null
}

function Test-JavaListenerOnPort {
    param([int]$Port)
    $ownerPid = Get-PortOwnerPid $Port
    if (-not $ownerPid) { return $false }
    $process = Get-Process -Id $ownerPid -ErrorAction SilentlyContinue
    return ($process -and @('java', 'javaw') -contains $process.ProcessName)
}

function Wait-PortFree {
    param([int]$Port, [int]$TimeoutSec = 20)
    $deadline = (Get-Date).AddSeconds($TimeoutSec)
    while ((Get-Date) -lt $deadline) {
        if (-not (Get-PortOwnerPid $Port)) { return $true }
        Start-Sleep -Milliseconds 500
    }
    return (-not (Get-PortOwnerPid $Port))
}

function Get-ProcessCommandLine {
    param([int]$ProcessId)
    try {
        $info = Get-CimInstance Win32_Process -Filter "ProcessId=$ProcessId" -ErrorAction Stop
        return $info.CommandLine
    } catch {
        return $null
    }
}

function Test-PolarProcess {
    param([string]$Name, [int]$ProcessId)
    if (-not $ProcessId -or $ProcessId -le 0) { return $false }
    $cmd = Get-ProcessCommandLine $ProcessId
    if ([string]::IsNullOrWhiteSpace($cmd)) { return $false }
    $normalized = $cmd.ToLowerInvariant().Replace('\', '/')
    $root = $RepoRoot.ToLowerInvariant().Replace('\', '/')
    switch ($Name.ToLowerInvariant()) {
        'backend' {
            return ($normalized.Contains("$root/backend/") -and $normalized.Contains('polar-hrms'))
        }
        'frontend' {
            return ($normalized.Contains("$root/frontend/"))
        }
        default { return $false }
    }
}

function Test-RepoFrontendOwner {
    param([int]$OwnerPid)
    return (Test-PolarProcess 'frontend' $OwnerPid)
}

function Assert-StackPortsAvailable {
    $dbPort = $script:DbPort
    $backendPort = $script:BackendPort
    $frontendPort = $script:FrontendPort
    $dbOwner = Get-PortOwnerPid $dbPort
    if ($dbOwner -and -not (Test-DatabaseHealthy)) {
        Fail-Action "Port $dbPort is already in use by PID $dbOwner, but it is not the healthy Polar database container. Stop that service or process first." 6
    }
    $apiOwner = Get-PortOwnerPid $backendPort
    if ($apiOwner -and -not (Test-BackendHealthy)) {
        Fail-Action "Port $backendPort is already in use by PID $apiOwner, but it is not a healthy Polar backend. Stop that service or process first." 6
    }
    $webOwner = Get-PortOwnerPid $frontendPort
    if ($webOwner -and (-not (Test-FrontendReady) -or -not (Test-RepoFrontendOwner $webOwner))) {
        Fail-Action "Port $frontendPort is already in use by PID $webOwner, but it is not the Polar frontend. Stop that service or process first." 6
    }
    $managementOwner = Get-PortOwnerPid $script:ManagementPort
    if ($managementOwner) {
        Fail-Action "Port $($script:ManagementPort) is already in use by PID $managementOwner, but it is not a Polar management listener. Stop that service or process first." 6
    }
}

function Check-Ports {
    Assert-StackPortsAvailable
    Log 'init' "Ports $($script:FrontendPort), $($script:BackendPort), $($script:DbPort) and $($script:ManagementPort) are free or owned by the Polar stack."
}

function Stop-TrackedProcess {
    param([string]$Name)
    $processId = Load-Pid $Name
    if (-not $processId -or -not (Test-ProcessRunning $processId)) {
        Remove-Pid $Name
        return $false
    }
    if (-not (Test-PolarProcess $Name $processId)) {
        Log $Name "PID $processId from the PID file is not the Polar $Name process; not stopping it." 'WARN'
        Remove-Pid $Name
        return $false
    }

    # /T also stops children (npm.cmd -> node.exe).
    $null = & taskkill.exe /PID $processId /T /F 2>&1
    $deadline = (Get-Date).AddSeconds(15)
    while ((Get-Date) -lt $deadline) {
        if (-not (Test-ProcessRunning $processId)) { break }
        Start-Sleep -Milliseconds 300
    }
    if (Test-ProcessRunning $processId) {
        Stop-Process -Id $processId -Force -ErrorAction SilentlyContinue
    }
    Remove-Pid $Name
    Log $Name "Stopped (PID $processId)"
    return $true
}

# ---------------------------------------------------------------------------
# Native command helper (never throws on stderr in PowerShell 5.1)
# ---------------------------------------------------------------------------
function Invoke-Native {
    param(
        [Parameter(Mandatory = $true)][string]$FilePath,
        [string[]]$Arguments = @(),
        [string]$WorkingDirectory
    )
    $previous = (Get-Location).Path
    if ($WorkingDirectory) {
        Set-Location -LiteralPath $WorkingDirectory
    }
    try {
        $output = & $FilePath @Arguments 2>&1
        $code = $LASTEXITCODE
        return [pscustomobject]@{
            ExitCode = [int]$code
            Output   = @($output | ForEach-Object { $_.ToString() })
        }
    } finally {
        Set-Location -LiteralPath $previous
    }
}

function Show-OutputLines {
    param([string[]]$Lines, [int]$Tail = 40)
    if (-not $Lines) { return }
    @($Lines) | Select-Object -Last $Tail | ForEach-Object { Write-Host $_ }
}

function Show-LogTail {
    param([string]$Path, [int]$Lines = 40)
    if (Test-Path -LiteralPath $Path) {
        Get-Content -LiteralPath $Path -Tail $Lines | ForEach-Object { Write-Host $_ }
    }
}

# ---------------------------------------------------------------------------
# Environment loading
# ---------------------------------------------------------------------------
function Read-EnvFile {
    param([string]$Path)
    $result = @{}
    if (-not (Test-Path -LiteralPath $Path)) { return $result }

    foreach ($rawLine in (Get-Content -LiteralPath $Path -ErrorAction SilentlyContinue)) {
        $line = "$rawLine".Trim()
        if ($line -eq '' -or $line.StartsWith('#')) { continue }
        if ($line -notmatch '^(?:export\s+)?([A-Za-z_][A-Za-z0-9_]*)\s*=\s*(.*)$') { continue }

        $name = $Matches[1]
        $value = $Matches[2].Trim()

        if ($value.StartsWith('"')) {
            $end = $value.LastIndexOf('"')
            if ($end -gt 0) { $value = $value.Substring(1, $end - 1) } else { $value = $value.Substring(1) }
        } elseif ($value.StartsWith("'")) {
            $end = $value.LastIndexOf("'")
            if ($end -gt 0) { $value = $value.Substring(1, $end - 1) } else { $value = $value.Substring(1) }
        } else {
            $value = ($value -split '\s+#', 2)[0].Trim()
        }

        if ($value -ne '') { $result[$name] = $value }
    }
    return $result
}

function Assert-PortNumber {
    param([string]$Name, [string]$Value)
    $parsed = 0
    if ([string]::IsNullOrWhiteSpace($Value) -or
        -not [int]::TryParse($Value.Trim(), [ref]$parsed) -or
        $parsed -lt 1 -or $parsed -gt 65535) {
        Fail-Action "$Name must be a TCP port number between 1 and 65535." 3
    }
    return $parsed
}

function Update-PortSettings {
    param([hashtable]$RootEnv)
    $dbPort = Assert-PortNumber 'DB_PORT' ([string]$RootEnv['DB_PORT'])
    $backendPort = Assert-PortNumber 'BACKEND_PORT' ([string]$RootEnv['BACKEND_PORT'])
    $frontendPort = Assert-PortNumber 'FRONTEND_PORT' ([string]$RootEnv['FRONTEND_PORT'])
    $managementPort = Assert-PortNumber 'MANAGEMENT_PORT' ([string]$RootEnv['MANAGEMENT_PORT'])
    $ports = @($dbPort, $backendPort, $frontendPort, $managementPort)
    if (($ports | Select-Object -Unique).Count -ne 4) {
        Fail-Action 'DB_PORT, BACKEND_PORT, FRONTEND_PORT and MANAGEMENT_PORT must be distinct.' 3
    }
    $script:DbPort = $dbPort
    $script:BackendPort = $backendPort
    $script:FrontendPort = $frontendPort
    $script:ManagementPort = $managementPort
    [Environment]::SetEnvironmentVariable('DB_PORT', "$dbPort", 'Process')
    [Environment]::SetEnvironmentVariable('BACKEND_PORT', "$backendPort", 'Process')
    [Environment]::SetEnvironmentVariable('FRONTEND_PORT', "$frontendPort", 'Process')
    [Environment]::SetEnvironmentVariable('MANAGEMENT_PORT', "$managementPort", 'Process')
}

function Load-EnvFiles {
    $requiredFiles = @(
        @{ Path = $ROOT_ENV; Name = '.env'; Example = '.env.example' },
        @{ Path = $BE_ENV; Name = 'backend/.env'; Example = 'backend/.env.example' },
        @{ Path = $DB_ENV; Name = 'database/.env'; Example = 'database/.env.example' },
        @{ Path = $FE_ENV; Name = 'frontend/.env'; Example = 'frontend/.env.example' }
    )
    foreach ($entry in $requiredFiles) {
        if (-not (Test-Path -LiteralPath $entry.Path)) {
            Fail-Action "Missing required env file $($entry.Name). Copy $($entry.Example) to $($entry.Name) and fill in real values." 3
        }
    }

    $rootEnv = Read-EnvFile $ROOT_ENV
    $backendEnv = Read-EnvFile $BE_ENV
    $databaseEnv = Read-EnvFile $DB_ENV
    $frontendEnv = Read-EnvFile $FE_ENV

    $fileMaps = @(
        @{ Name = '.env'; Map = $rootEnv },
        @{ Name = 'backend/.env'; Map = $backendEnv },
        @{ Name = 'database/.env'; Map = $databaseEnv },
        @{ Name = 'frontend/.env'; Map = $frontendEnv }
    )
    $sharedKeys = @(
        'DB_USERNAME', 'DB_PASSWORD', 'APP_DB_RUNTIME_USERNAME', 'APP_DB_RUNTIME_PASSWORD',
        'APP_STORAGE_ROOT', 'DB_PORT', 'BACKEND_PORT', 'FRONTEND_PORT', 'MANAGEMENT_PORT'
    )
    for ($i = 0; $i -lt $fileMaps.Count; $i++) {
        for ($j = $i + 1; $j -lt $fileMaps.Count; $j++) {
            $mapI = $fileMaps[$i].Map
            $mapJ = $fileMaps[$j].Map
            foreach ($key in $sharedKeys) {
                if ($mapI.ContainsKey($key) -and $mapJ.ContainsKey($key)) {
                    $valueI = [string]$mapI[$key]
                    $valueJ = [string]$mapJ[$key]
                    if ($valueI -cne $valueJ) {
                        Fail-Action "Conflicting values for shared variable $key across env files." 3
                    }
                }
            }
        }
    }

    # Detect missing required entries directly in the files so a value
    # inherited from the process environment cannot hide an incomplete file.
    $script:RootEnvMissing = @()
    foreach ($key in @(
        'DB_USERNAME', 'DB_PASSWORD', 'APP_DB_RUNTIME_USERNAME', 'APP_DB_RUNTIME_PASSWORD',
        'APP_STORAGE_ROOT', 'DB_PORT', 'BACKEND_PORT', 'FRONTEND_PORT', 'MANAGEMENT_PORT')) {
        if (-not $rootEnv.ContainsKey($key)) { $script:RootEnvMissing += $key }
    }
    $script:BackendEnvMissing = @()
    foreach ($key in @('DB_URL', 'JWT_SECRET', 'APP_ENCRYPTION_MASTER_KEY')) {
        if (-not $backendEnv.ContainsKey($key)) { $script:BackendEnvMissing += $key }
    }

    # Module files first, root .env last: module values beat root values and
    # file values replace any stale process environment value.
    $script:LoadedEnvKeys = @{}
    foreach ($map in @($backendEnv, $databaseEnv, $frontendEnv, $rootEnv)) {
        foreach ($key in $map.Keys) {
            if ($script:LoadedEnvKeys.ContainsKey($key)) { continue }
            [Environment]::SetEnvironmentVariable($key, $map[$key], 'Process')
            $script:LoadedEnvKeys[$key] = $true
        }
    }
    Update-PortSettings $rootEnv
}

function Show-BillingKeyStatus {
    $keyId = Get-ProcessEnv 'RAZORPAY_KEY_ID'
    $keySecret = Get-ProcessEnv 'RAZORPAY_KEY_SECRET'
    $webhook = Get-ProcessEnv 'RAZORPAY_WEBHOOK_SECRET'
    if ([string]::IsNullOrWhiteSpace($keyId) -or [string]::IsNullOrWhiteSpace($keySecret)) {
        Log 'billing' 'Razorpay keys are missing; online checkout is unavailable (offline bank transfer only).' 'WARN'
    } elseif ($keyId.StartsWith('rzp_live_')) {
        Log 'billing' 'Razorpay live keys (rzp_live_) are refused; startup will fail.' 'WARN'
    } elseif ($keyId.StartsWith('rzp_test_')) {
        Log 'billing' 'Razorpay test-mode keys loaded; orders and documents will be marked TEST.'
    } else {
        Log 'billing' 'RAZORPAY_KEY_ID is not a test-mode key; startup will fail.' 'WARN'
    }
    if ([string]::IsNullOrWhiteSpace($webhook)) {
        Log 'billing' 'RAZORPAY_WEBHOOK_SECRET is missing; webhooks are rejected until it is set.' 'WARN'
    }
}

function Get-ProcessEnv {
    param([string]$Name)
    return [Environment]::GetEnvironmentVariable($Name, 'Process')
}

function Get-OwnerUser {
    $value = Get-ProcessEnv 'DB_USERNAME'
    if ([string]::IsNullOrWhiteSpace($value)) { return 'polar_app' }
    return $value
}

function Get-RuntimeUser {
    $value = Get-ProcessEnv 'APP_DB_RUNTIME_USERNAME'
    if ([string]::IsNullOrWhiteSpace($value)) { return 'polar_runtime' }
    return $value
}

function Assert-RequiredEnv {
    param([string[]]$Names)
    $missing = @()
    foreach ($name in $Names) {
        if ([string]::IsNullOrWhiteSpace((Get-ProcessEnv $name))) { $missing += $name }
    }
    if ($missing.Count -gt 0) {
        Fail-Action "Missing required environment variables: $($missing -join ', '). Edit backend/.env and database/.env." 3
    }
}

function Assert-BackendEnv {
    if ($script:RootEnvMissing.Count -gt 0) {
        Fail-Action "Root .env is missing required environment variables: $($script:RootEnvMissing -join ', '). Add them to .env." 3
    }
    if ($script:BackendEnvMissing.Count -gt 0) {
        Fail-Action "backend/.env is missing required environment variables: $($script:BackendEnvMissing -join ', '). Add them to backend/.env." 3
    }
    Assert-RequiredEnv @('DB_URL', 'DB_USERNAME', 'DB_PASSWORD', 'APP_DB_RUNTIME_USERNAME', 'APP_DB_RUNTIME_PASSWORD', 'JWT_SECRET', 'APP_ENCRYPTION_MASTER_KEY', 'APP_STORAGE_ROOT')

    $jwt = Get-ProcessEnv 'JWT_SECRET'
    if ([System.Text.Encoding]::UTF8.GetByteCount($jwt) -lt 32) {
        Fail-Action 'JWT_SECRET must contain at least 32 bytes.' 3
    }

    $encryptionKey = (Get-ProcessEnv 'APP_ENCRYPTION_MASTER_KEY').Trim()
    if ($encryptionKey -ceq $script:CompromisedEncryptionKey) {
        Fail-Action 'APP_ENCRYPTION_MASTER_KEY is set to the compromised development key that was previously committed; generate a new base64-encoded 32-byte key.' 3
    }
    try {
        $decodedKey = [Convert]::FromBase64String($encryptionKey)
    } catch {
        Fail-Action 'APP_ENCRYPTION_MASTER_KEY must be valid base64 encoding of a 32-byte key.' 3
    }
    if ($decodedKey.Length -ne 32) {
        Fail-Action 'APP_ENCRYPTION_MASTER_KEY must decode to exactly 32 bytes.' 3
    }

    $owner = Get-OwnerUser
    $runtime = Get-RuntimeUser
    if ($owner -eq $runtime) {
        Fail-Action "SECURITY: DB_USERNAME and APP_DB_RUNTIME_USERNAME must differ ($owner vs $runtime)." 3
    }
    if ($runtime -notmatch '^[A-Za-z_][A-Za-z0-9_]*$') {
        Fail-Action "APP_DB_RUNTIME_USERNAME '$runtime' is not a valid PostgreSQL identifier." 3
    }
    if ($owner -notmatch '^[A-Za-z_][A-Za-z0-9_]*$') {
        Fail-Action "DB_USERNAME '$owner' is not a valid PostgreSQL identifier." 3
    }

    $storageRoot = Get-ProcessEnv 'APP_STORAGE_ROOT'
    if (-not [System.IO.Path]::IsPathRooted($storageRoot)) {
        Fail-Action 'APP_STORAGE_ROOT must be an absolute path.' 3
    }
}

function Check-Env {
    Assert-BackendEnv
    Log 'init' 'Environment configuration passed all launcher checks.'
}

# ---------------------------------------------------------------------------
# Dependency checks
# ---------------------------------------------------------------------------
function Assert-Command {
    param([string]$Name, [string]$Friendly)
    if (-not (Get-Command $Name -ErrorAction SilentlyContinue)) {
        $label = if ($Friendly) { $Friendly } else { $Name }
        Fail-Action "Required command '$label' was not found in PATH." 4
    }
}

function Assert-Java21 {
    Assert-Command 'java' 'Java 21+'
    $result = Invoke-Native 'java' @('-version')
    $text = ($result.Output -join "`n")
    if ($text -notmatch 'version "(\d+)') {
        Fail-Action "Could not determine the Java version. Output: $text" 4
    }
    $major = [int]$Matches[1]
    if ($major -lt 21) {
        Fail-Action "Java 21 or newer is required (found $major). Update JAVA_HOME/PATH." 4
    }
}

function Assert-DockerRunning {
    Assert-Command 'docker' 'Docker'
    $result = Invoke-Native 'docker' @('info')
    if ($result.ExitCode -ne 0) {
        Fail-Action 'Docker daemon is not running. Start Docker Desktop and retry.' 4
    }
}

function Assert-Node {
    Assert-Command 'node' 'Node.js'
    Assert-Command 'npm' 'npm'
}

# ---------------------------------------------------------------------------
# Database helpers
# ---------------------------------------------------------------------------
function Invoke-Docker {
    param([string[]]$Arguments, [string]$WorkingDirectory)
    return Invoke-Native 'docker' $Arguments $WorkingDirectory
}

function Get-DatabaseState {
    if (-not (Get-Command docker -ErrorAction SilentlyContinue)) { return $null }
    $format = '{{.State.Status}}|{{if .State.Health}}{{.State.Health.Status}}{{else}}none{{end}}'
    $result = Invoke-Docker @('inspect', '--format', $format, $script:ContainerName)
    if ($result.ExitCode -ne 0) { return $null }

    $text = ($result.Output -join "`n").Trim()
    if ($text -eq '') { return $null }
    $parts = $text -split '\|', 2
    if ($parts.Count -lt 2) {
        return [pscustomobject]@{ Status = $text; Health = 'none' }
    }
    return [pscustomobject]@{ Status = $parts[0]; Health = $parts[1] }
}

function Test-PolarContainer {
    if (-not (Get-Command docker -ErrorAction SilentlyContinue)) { return $false }
    # Use json instead of a template containing quoted keys: Windows
    # PowerShell 5.1 strips inner double quotes when passing native args, which
    # made the compose-project ownership check fail for every container.
    $result = Invoke-Docker @('inspect', '--format', '{{json .Config.Labels}}', $script:ContainerName)
    if ($result.ExitCode -ne 0) { return $false }
    $text = ($result.Output -join "`n").Trim()
    if ($text -eq '' -or $text -eq 'null') { return $false }
    try {
        $labels = $text | ConvertFrom-Json -ErrorAction Stop
    } catch {
        return $false
    }
    if ($null -eq $labels) { return $false }
    $property = $labels.PSObject.Properties['com.docker.compose.project']
    return ($null -ne $property -and "$($property.Value)".Trim() -eq 'polar-hrms')
}

function Test-DatabaseHealthy {
    $state = Get-DatabaseState
    return ($null -ne $state -and $state.Status -eq 'running' -and $state.Health -eq 'healthy' -and (Test-PolarContainer))
}

function Test-BackendHealthy {
    try {
        $response = Invoke-RestMethod -Uri "http://localhost:$($script:BackendPort)/api/v1/health" -Method Get -TimeoutSec 3 -ErrorAction Stop
        $first = if ($response -is [array]) { $response[0] } else { $response }
        return ($first.status -eq 'UP' -and $first.service -eq 'polar-hrms')
    } catch {
        return $false
    }
}

function Test-FrontendReady {
    try {
        $response = Invoke-WebRequest -Uri "http://localhost:$($script:FrontendPort)" -UseBasicParsing -TimeoutSec 3 -ErrorAction Stop
        return ($response.StatusCode -eq 200)
    } catch {
        return $false
    }
}

function Wait-DatabaseHealthy {
    param([int]$TimeoutSec = 120)
    $deadline = (Get-Date).AddSeconds($TimeoutSec)
    while ((Get-Date) -lt $deadline) {
        if (Test-DatabaseHealthy) { return $true }
        Start-Sleep -Seconds 2
    }
    return $false
}

function Start-Database {
    Assert-DockerRunning
    Assert-RequiredEnv @('DB_PASSWORD')

    if (Test-DatabaseHealthy) {
        Log 'db' 'PostgreSQL is already running and healthy.'
        return
    }

    $dbOwner = Get-PortOwnerPid $script:DbPort
    if ($dbOwner) {
        Fail-Action "Port $($script:DbPort) is already in use by PID $dbOwner, but it is not the healthy Polar database container. Stop that service or process first." 6
    }

    $dbPassword = Get-ProcessEnv 'DB_PASSWORD'
    if ($dbPassword -in @('change-me', 'your_secure_password_here')) {
        Log 'db' 'DB_PASSWORD still contains the example placeholder. Set a real value in root .env.' 'WARN'
    }

    Log 'db' 'Starting PostgreSQL 17...'
    $result = Invoke-Docker @('compose', '--env-file', $ROOT_ENV, '--env-file', $DB_ENV, 'up', '-d', '--remove-orphans') $DatabaseDir
    if ($result.ExitCode -ne 0) {
        Show-OutputLines $result.Output 40
        Fail-Action 'docker compose up failed.' 1
    }

    Log 'db' 'Waiting for the PostgreSQL healthcheck...'
    if (-not (Wait-DatabaseHealthy 120)) {
        Log 'db' 'PostgreSQL did not become healthy within 120 seconds.' 'ERROR'
        $logs = Invoke-Docker @('compose', '--env-file', $ROOT_ENV, '--env-file', $DB_ENV, 'logs', '--tail', '60', 'postgres') $DatabaseDir
        Show-OutputLines $logs.Output 60
        Fail-Action 'Database healthcheck timeout.' 5
    }
    Log 'db' 'PostgreSQL 17 is healthy.'
}

function Ensure-Database {
    if (Test-DatabaseHealthy) { return }

    $state = Get-DatabaseState
    if ($null -eq $state -or $state.Status -ne 'running') {
        Log 'db' 'Database is not running; starting it first.'
        Start-Database
        return
    }

    Log 'db' 'Waiting for the PostgreSQL healthcheck...'
    if (-not (Wait-DatabaseHealthy 120)) {
        $logs = Invoke-Docker @('compose', '--env-file', $ROOT_ENV, '--env-file', $DB_ENV, 'logs', '--tail', '60', 'postgres') $DatabaseDir
        Show-OutputLines $logs.Output 60
        Fail-Action 'Database is running but not healthy.' 5
    }
}

function Stop-Database {
    if (-not (Get-Command docker -ErrorAction SilentlyContinue)) {
        Log 'db' 'Docker is not installed; nothing to stop.' 'WARN'
        return
    }
    $state = Get-DatabaseState
    if ($null -eq $state) {
        $info = Invoke-Docker @('info')
        if ($info.ExitCode -ne 0) {
            Log 'db' 'Docker daemon is not running; no database container is active.' 'WARN'
            return
        }
        Log 'db' 'Database container does not exist.'
        return
    }
    if (-not (Test-PolarContainer)) {
        Log 'db' "Container $($script:ContainerName) is not owned by the Polar HRMS Compose project; not stopping it." 'WARN'
        return
    }
    if ($state.Status -ne 'running') {
        Log 'db' 'Database is already stopped.'
        return
    }

    Log 'db' 'Stopping PostgreSQL...'
    $result = Invoke-Docker @('compose', '--env-file', $ROOT_ENV, '--env-file', $DB_ENV, 'stop') $DatabaseDir
    if ($result.ExitCode -ne 0) {
        Show-OutputLines $result.Output 40
        Fail-Action 'docker compose stop failed.' 1
    }
    Log 'db' 'PostgreSQL stopped.'
}

function Remove-Database {
    Assert-DockerRunning

    if ($null -ne (Get-DatabaseState) -and -not (Test-PolarContainer)) {
        Fail-Action "Container $($script:ContainerName) is not owned by the Polar HRMS Compose project; refusing to remove it." 1
    }

    $backendPid = Load-Pid 'backend'
    if (($backendPid -and (Test-ProcessRunning $backendPid)) -or (Get-PortOwnerPid $script:BackendPort)) {
        Log 'db' 'Stopping the backend before removing its database...'
        Stop-Backend -Quiet
    }

    Log 'db' 'Removing the database container and volume...'
    $result = Invoke-Docker @('compose', '--env-file', $ROOT_ENV, '--env-file', $DB_ENV, 'down', '-v', '--remove-orphans') $DatabaseDir
    if ($result.ExitCode -ne 0) {
        Show-OutputLines $result.Output 40
        Fail-Action 'docker compose down failed.' 1
    }

    Remove-Pid 'backend'
    $script:MigrationsRan = $false
    Log 'db' 'Database container and volume removed. The next start creates an empty database and applies all migrations.'
}

function Database-Status {
    if (-not (Get-Command docker -ErrorAction SilentlyContinue)) {
        Log 'db' 'Docker is not installed; database status unavailable.' 'WARN'
        return
    }
    $state = Get-DatabaseState
    if ($null -eq $state) {
        Log 'db' 'Not created / not running (container missing).' 'WARN'
        return
    }
    Log 'db' "Container: $($state.Status) (health: $($state.Health))"
}

# ---------------------------------------------------------------------------
# PostgreSQL role and grant repair
# ---------------------------------------------------------------------------
function Invoke-Psql {
    param(
        [Parameter(Mandatory = $true)][string]$Sql,
        [string]$User,
        [switch]$TuplesOnly
    )
    $psqlUser = if ($User) { $User } else { Get-OwnerUser }
    $dockerArgs = @(
        'exec', '-i', $script:ContainerName,
        'psql', '-U', $psqlUser, '-d', $script:DatabaseName,
        '-X', '-q', '-v', 'ON_ERROR_STOP=1'
    )
    if ($TuplesOnly) { $dockerArgs += @('-t', '-A') }
    $dockerArgs += @('-f', '-')

    $output = $Sql | & docker @dockerArgs 2>&1
    return [pscustomobject]@{
        ExitCode = [int]$LASTEXITCODE
        Output   = @($output | ForEach-Object { $_.ToString() })
    }
}

function Invoke-PsqlScalar {
    param([Parameter(Mandatory = $true)][string]$Sql)
    $result = Invoke-Psql -Sql $Sql -TuplesOnly
    if ($result.ExitCode -ne 0) {
        Show-OutputLines $result.Output 20
        Fail-Action 'PostgreSQL query failed.' 1
    }
    return (($result.Output -join "`n").Trim())
}

function Test-RuntimeLogin {
    param([string]$User, [string]$Password)
    $previous = $env:PGPASSWORD
    try {
        $env:PGPASSWORD = $Password
        $result = Invoke-Native 'docker' @(
            'exec', '-e', 'PGPASSWORD', $script:ContainerName,
            'psql', '-h', '127.0.0.1', '-U', $User, '-d', $script:DatabaseName,
            '-X', '-tA', '-c', 'SELECT 1;'
        )
        return ($result.ExitCode -eq 0 -and (($result.Output -join '').Trim() -eq '1'))
    } finally {
        if ($null -eq $previous) {
            Remove-Item Env:PGPASSWORD -ErrorAction SilentlyContinue
        } else {
            $env:PGPASSWORD = $previous
        }
    }
}

function Ensure-RuntimeRole {
    $runtimeUser = Get-RuntimeUser
    $runtimePassword = Get-ProcessEnv 'APP_DB_RUNTIME_PASSWORD'
    if ([string]::IsNullOrWhiteSpace($runtimePassword)) {
        Fail-Action 'APP_DB_RUNTIME_PASSWORD is required to create/repair the runtime role.' 3
    }
    if ($runtimeUser -notmatch '^[A-Za-z_][A-Za-z0-9_]*$') {
        Fail-Action "APP_DB_RUNTIME_USERNAME '$runtimeUser' is not a valid PostgreSQL identifier." 3
    }

    $exists = Invoke-PsqlScalar "SELECT 1 FROM pg_roles WHERE rolname = '$runtimeUser';"
    $escapedPassword = $runtimePassword.Replace("'", "''")

    if ($exists -ne '1') {
        Log 'db' "Creating runtime role '$runtimeUser'..."
        $sql = "CREATE ROLE $runtimeUser LOGIN PASSWORD '$escapedPassword' NOSUPERUSER NOCREATEDB NOCREATEROLE NOBYPASSRLS;"
        $result = Invoke-Psql $sql
        if ($result.ExitCode -ne 0) {
            Show-OutputLines $result.Output 20
            Fail-Action "Could not create runtime role '$runtimeUser'." 1
        }
        Log 'db' "Runtime role '$runtimeUser' created."
    } elseif (-not (Test-RuntimeLogin $runtimeUser $runtimePassword)) {
        Log 'db' "Runtime role '$runtimeUser' exists but the password does not match; repairing..." 'WARN'
        $sql = "ALTER ROLE $runtimeUser WITH PASSWORD '$escapedPassword';"
        $result = Invoke-Psql $sql
        if ($result.ExitCode -ne 0) {
            Show-OutputLines $result.Output 20
            Fail-Action "Could not repair the password for runtime role '$runtimeUser'." 1
        }
        if (-not (Test-RuntimeLogin $runtimeUser $runtimePassword)) {
            Fail-Action "Runtime role '$runtimeUser' still cannot log in after the password repair." 1
        }
        Log 'db' "Runtime role '$runtimeUser' password repaired."
    } else {
        Log 'db' "Runtime role '$runtimeUser' exists and the password is valid."
    }

    # Re-apply grants to every module schema. This is what makes a restore with
    # --no-privileges usable again, and it is idempotent on normal starts.
    $grantSql = @'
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
'@
    $grantSql = $grantSql.Replace('__RUNTIME__', $runtimeUser)
    $grantResult = Invoke-Psql $grantSql
    if ($grantResult.ExitCode -ne 0) {
        Show-OutputLines $grantResult.Output 30
        Fail-Action "Could not apply runtime grants to '$runtimeUser'." 1
    }
}

# ---------------------------------------------------------------------------
# Migrations
# ---------------------------------------------------------------------------
function Find-BackendJar {
    $target = Join-Path $BackendDir 'target'
    if (-not (Test-Path -LiteralPath $target)) { return $null }
    $jar = Get-ChildItem -LiteralPath $target -Filter 'polar-hrms-*.jar' -ErrorAction SilentlyContinue |
        Where-Object { $_.Name -notmatch '(sources|javadoc|original)' } |
        Sort-Object LastWriteTime -Descending |
        Select-Object -First 1
    return $jar
}

function Get-BackendBuildInputTime {
    # The timestamp of the newest file that Maven packages into the JAR.
    $paths = @(
        (Join-Path $BackendDir 'src\main'),
        (Join-Path $BackendDir 'pom.xml')
    )
    $newest = [datetime]::MinValue
    foreach ($path in $paths) {
        if (-not (Test-Path -LiteralPath $path)) { continue }
        $item = Get-Item -LiteralPath $path
        if ($item.PSIsContainer) {
            $latest = Get-ChildItem -LiteralPath $path -Recurse -File -ErrorAction SilentlyContinue |
                Sort-Object LastWriteTime -Descending |
                Select-Object -First 1
            if ($latest -and $latest.LastWriteTime -gt $newest) { $newest = $latest.LastWriteTime }
        } elseif ($item.LastWriteTime -gt $newest) {
            $newest = $item.LastWriteTime
        }
    }
    return $newest
}

function Test-BackendJarStale {
    param([System.IO.FileInfo]$Jar)
    if (-not $Jar) { return $true }
    return ((Get-BackendBuildInputTime) -gt $Jar.LastWriteTime)
}

function Test-BackendRebuildRequired {
    # A stale JAR can only be replaced after the running backend is stopped.
    $jar = Find-BackendJar
    if (-not $jar) { return $false }
    if (-not (Test-BackendJarStale $jar)) { return $false }
    return (Test-JavaListenerOnPort $script:BackendPort)
}

function Test-JarContains {
    param([string]$JarPath, [string]$EntryName)
    try {
        $zip = [System.IO.Compression.ZipFile]::OpenRead($JarPath)
        try {
            $entry = $zip.Entries | Where-Object { $_.FullName -like "*$EntryName" } | Select-Object -First 1
            return ($null -ne $entry)
        } finally {
            $zip.Dispose()
        }
    } catch {
        return $false
    }
}

function Test-SpringBootLauncher {
    param([string]$JarPath)
    return ((Test-JarContains $JarPath 'org/springframework/boot/loader/launch/JarLauncher.class') -and
            (Test-JarContains $JarPath 'org/springframework/boot/loader/launch/PropertiesLauncher.class'))
}

function Build-Backend {
    Assert-Java21
    $mvn = Get-Command 'mvn.cmd' -ErrorAction SilentlyContinue
    if (-not $mvn) { $mvn = Get-Command 'mvn' -ErrorAction SilentlyContinue }
    if (-not $mvn) { Fail-Action "Required command 'Maven (mvn)' was not found in PATH." 4 }

    $log = Get-LogFile 'backend-build'
    $err = Get-LogFile 'backend-build-error'
    Log 'api' 'Building the backend JAR (mvn -DskipTests clean package)...'
    $process = Start-Process -FilePath $mvn.Source `
        -ArgumentList @('-DskipTests', 'clean', 'package') `
        -WorkingDirectory $BackendDir `
        -RedirectStandardOutput $log -RedirectStandardError $err `
        -PassThru -WindowStyle Hidden -Wait

    if ($process.ExitCode -ne 0) {
        Log 'api' "Backend build failed (exit code $($process.ExitCode))." 'ERROR'
        Show-LogTail $log 40
        Show-LogTail $err 40
        Fail-Action 'Backend build failed.' 1
    }

    $jar = Find-BackendJar
    if (-not $jar) {
        Show-LogTail $log 40
        Fail-Action 'Backend build finished but no runnable JAR was found in backend/target.' 1
    }
    Log 'api' "Built: $($jar.Name)"
    return $jar
}

function Get-BackendJar {
    param([switch]$RequireMigrator)
    $jar = Find-BackendJar

    if ($jar -and (Test-BackendJarStale $jar)) {
        # The JAR is locked by a running JVM on Windows, so it must be stopped first.
        if (Test-JavaListenerOnPort $script:BackendPort) {
            Fail-Action 'The backend JAR is older than backend/src, so rebuilding is required but the JAR is locked by the running backend. Stop the backend (menu option 6) and retry.' 1
        }
        Log 'api' 'The backend JAR is older than backend sources or migrations; rebuilding...' 'WARN'
        $jar = $null
    }

    if (-not $jar) { $jar = Build-Backend }

    if (-not (Test-SpringBootLauncher $jar.FullName)) {
        if (Test-JavaListenerOnPort $script:BackendPort) {
            Fail-Action 'The backend JAR does not contain the Spring Boot launcher, so rebuilding is required but the JAR is locked by the running backend. Stop the backend (menu option 6) and retry.' 1
        }
        Log 'api' 'The backend JAR does not contain the Spring Boot launcher; rebuilding...' 'WARN'
        $jar = Build-Backend
        if (-not (Test-SpringBootLauncher $jar.FullName)) {
            Fail-Action 'Rebuilt JAR still does not contain the Spring Boot launcher. Check backend/pom.xml and rebuild.' 1
        }
    }

    if ($RequireMigrator -and -not (Test-JarContains $jar.FullName 'FlywayMigrator.class')) {
        Log 'api' 'The JAR does not contain the standalone migration runner; rebuilding...' 'WARN'
        $jar = Build-Backend
        if (-not (Test-JarContains $jar.FullName 'FlywayMigrator.class')) {
            Fail-Action 'Rebuilt JAR still does not contain FlywayMigrator. Check backend sources and rebuild.' 1
        }
    }
    return $jar
}

function Run-DatabaseMigrations {
    param([switch]$Repair)
    Assert-DockerRunning
    Ensure-Database
    Assert-RequiredEnv @('DB_URL', 'DB_USERNAME', 'DB_PASSWORD', 'APP_DB_RUNTIME_PASSWORD', 'APP_ENCRYPTION_MASTER_KEY')
    Assert-Java21

    $jar = Get-BackendJar -RequireMigrator
    $mode = if ($Repair) { 'repair' } else { 'migrate' }
    $log = Get-LogFile 'flyway'
    $err = Get-LogFile 'flyway-error'

    if ($Repair) {
        Log 'repair' 'Running Flyway schema-history repair (standalone, no web server)...'
    } else {
        Log 'migrate' 'Running Flyway migrations (standalone, no web server)...'
    }
    $arguments = @(
        '-Duser.timezone=Asia/Kolkata',
        '-Dloader.main=com.polar.hrms.platform.tools.FlywayMigrator',
        '-cp', "`"$($jar.FullName)`"",
        'org.springframework.boot.loader.launch.PropertiesLauncher'
    )
    if ($Repair) { $arguments += 'repair' }
    $process = Start-Process -FilePath 'java' -ArgumentList $arguments `
        -WorkingDirectory $BackendDir `
        -RedirectStandardOutput $log -RedirectStandardError $err `
        -PassThru -WindowStyle Hidden -Wait

    if ($process.ExitCode -ne 0) {
        Log $mode "Flyway failed (exit code $($process.ExitCode))." 'ERROR'
        Show-LogTail $log 40
        Show-LogTail $err 40
        if ($Repair) {
            Fail-Action 'Flyway schema-history repair failed.' 1
        }
        Fail-Action 'Database migration failed.' 1
    }

    $summary = @()
    if (Test-Path -LiteralPath $log) {
        $summary = @(Get-Content -LiteralPath $log | Where-Object { $_ -match '^\[flyway\]' })
    }
    if ($summary.Count -eq 0) {
        if ($Repair) {
            Log 'repair' 'Flyway schema-history repair completed successfully.'
        } else {
            Log 'migrate' 'Flyway completed successfully.'
        }
    } else {
        foreach ($line in $summary) { Log $mode $line }
    }

    if ($Repair) {
        Log 'repair' 'Flyway schema-history repair completed. Run migrate-db next.'
        return
    }

    # Guarantees the role/password/grants even when the schema history says the
    # V6 migration is already applied (for example after a restore).
    Ensure-RuntimeRole
    $script:MigrationsRan = $true
    Log 'migrate' 'Database migrations completed successfully.'
}

# ---------------------------------------------------------------------------
# Backend
# ---------------------------------------------------------------------------
function Assert-BackendStartable {
    $owner = Get-PortOwnerPid $script:BackendPort
    if (-not $owner) { return $true }

    if (Test-BackendHealthy) {
        Save-Pid 'backend' $owner
        Log 'api' "Backend is already running (PID $owner) and healthy."
        return $false
    }

    Fail-Action "Port $($script:BackendPort) is already in use by PID $owner, but it is not a healthy Polar backend. Stop it first (menu option 6 or 'stop-all')." 6
    return $false
}

function Start-Backend {
    param([switch]$SkipMigrations)

    # Reload .env on every start so edits made while the menu is open (for
    # example adding DEMO_ADMIN_PASSWORD) reach the JVM instead of using the
    # stale environment loaded when the launcher process began.
    Load-EnvFiles
    Show-BillingKeyStatus

    Assert-RequiredEnv @('DB_URL', 'DB_USERNAME', 'DB_PASSWORD', 'APP_DB_RUNTIME_USERNAME', 'APP_DB_RUNTIME_PASSWORD', 'JWT_SECRET', 'APP_ENCRYPTION_MASTER_KEY')
    Assert-BackendEnv

    if (Test-BackendRebuildRequired) {
        Log 'api' 'Backend sources or migrations changed since the last build; restarting to rebuild...' 'WARN'
        Stop-Backend -Quiet
    }

    if (-not (Assert-BackendStartable)) { return }

    Assert-DockerRunning
    Ensure-Database

    if (-not $SkipMigrations -and -not $script:MigrationsRan) {
        Run-DatabaseMigrations
    } else {
        Ensure-RuntimeRole
    }

    $jar = Get-BackendJar
    $log = Get-LogFile 'backend'
    $err = Get-LogFile 'backend-error'

    $profile = Get-ProcessEnv 'SPRING_PROFILES_ACTIVE'
    if ([string]::IsNullOrWhiteSpace($profile)) { $profile = 'dev' }

    # APP_PLATFORM_ADMIN_PASSWORD and DEMO_ADMIN_PASSWORD are loaded from
    # backend/.env into the process environment and inherited by the JVM; they
    # are never placed on the Java command line (see "Environment loading").
    if ([string]::IsNullOrWhiteSpace((Get-ProcessEnv 'APP_PLATFORM_ADMIN_PASSWORD'))) {
        Log 'api' 'APP_PLATFORM_ADMIN_PASSWORD is not set; platform administrator login will be unavailable.' 'WARN'
    }

    # Local demo tenant seeding is opt-in and on only through this launcher.
    if ($profile -ne 'prod') {
        if ([string]::IsNullOrWhiteSpace((Get-ProcessEnv 'DEMO_SEED_ENABLED'))) {
            [Environment]::SetEnvironmentVariable('DEMO_SEED_ENABLED', 'true', 'Process')
        }
        if ([string]::IsNullOrWhiteSpace((Get-ProcessEnv 'DEMO_ADMIN_PASSWORD'))) {
            Log 'api' 'DEMO_ADMIN_PASSWORD is not set; the demo tenant will not be seeded.' 'WARN'
        }
    }

    # Credentials stay in the child process environment (loaded from .env).
    # They must never appear on the Java command line.
    $arguments = @(
        '-Duser.timezone=Asia/Kolkata',
        "-Dspring.profiles.active=$profile",
        '-Dspring.datasource.hikari.initialization-fail-timeout=30000',
        '-jar', "`"$($jar.FullName)`""
    )

    $process = Start-Process -FilePath 'java' -ArgumentList $arguments `
        -WorkingDirectory $BackendDir `
        -RedirectStandardOutput $log -RedirectStandardError $err `
        -PassThru -WindowStyle Hidden

    Save-Pid 'backend' $process.Id
    Log 'api' "Started (PID $($process.Id)) - log: $log"

    $deadline = (Get-Date).AddSeconds(150)
    while ((Get-Date) -lt $deadline) {
        if (-not (Test-ProcessRunning $process.Id)) {
            Log 'api' 'The backend process exited during startup.' 'ERROR'
            Show-LogTail $log 60
            Show-LogTail $err 40
            Fail-Action 'Backend failed to start.' 1
        }

        if (Test-BackendHealthy) {
            $owner = Get-PortOwnerPid $script:BackendPort
            if ($owner) { Save-Pid 'backend' $owner }
            Log 'api' 'Health check passed.'
            Show-FlywayStatus | Out-Null
            return
        }
        Start-Sleep -Seconds 2
    }

    Log 'api' 'Backend did not pass its health check within 150 seconds.' 'ERROR'
    Show-LogTail $log 60
    Show-LogTail $err 40
    Fail-Action 'Backend health-check timeout.' 5
}

function Stop-Backend {
    param([switch]$Quiet)
    Stop-TrackedProcess 'backend' | Out-Null
    Remove-Pid 'backend'
    if (-not (Wait-PortFree $script:BackendPort 20)) {
        if (-not $Quiet) { Log 'api' "Port $($script:BackendPort) is still in use after stopping the backend." 'WARN' }
        return
    }
    if (-not $Quiet) { Log 'api' 'Backend stopped.' }
}

function Backend-Status {
    $processId = Load-Pid 'backend'
    if ($processId -and (Test-ProcessRunning $processId)) {
        if (Test-BackendHealthy) {
            Log 'api' "Running (PID $processId) - healthy"
        } else {
            Log 'api' "Running (PID $processId) - health check failed" 'WARN'
        }
        return
    }

    $owner = Get-PortOwnerPid $script:BackendPort
    if ($owner) {
        if (Test-BackendHealthy) {
            Log 'api' "Running (PID $owner, untracked) - healthy"
        } else {
            Log 'api' "Port $($script:BackendPort) held by PID $owner (untracked) - health check failed" 'WARN'
        }
    } else {
        Log 'api' 'Not running' 'WARN'
    }
}

function Follow-BackendLogs {
    $log = Get-LogFile 'backend'
    if (-not (Test-Path -LiteralPath $log)) { Fail-Action "Log file not found: $log" 1 }
    Get-Content -LiteralPath $log -Wait -Tail 50
}

function Follow-BackendErrorLogs {
    $log = Get-LogFile 'backend-error'
    if (-not (Test-Path -LiteralPath $log)) { Fail-Action "Log file not found: $log" 1 }
    Get-Content -LiteralPath $log -Wait -Tail 50
}

# ---------------------------------------------------------------------------
# Frontend
# ---------------------------------------------------------------------------
function Get-NpmCommand {
    $cmd = Get-Command 'npm.cmd' -ErrorAction SilentlyContinue
    if ($cmd) { return $cmd.Source }

    $cmd = Get-Command 'npm' -ErrorAction SilentlyContinue
    if (-not $cmd) { return $null }
    if ($cmd.Source -like '*.ps1') {
        $candidate = Join-Path (Split-Path -Parent $cmd.Source) 'npm.cmd'
        if (Test-Path -LiteralPath $candidate) { return $candidate }
    }
    return $cmd.Source
}

function Assert-FrontendStartable {
    $owner = Get-PortOwnerPid $script:FrontendPort
    if (-not $owner) { return $true }

    if ((Test-FrontendReady) -and (Test-RepoFrontendOwner $owner)) {
        Save-Pid 'frontend' $owner
        Log 'web' "Frontend is already running (PID $owner)."
        return $false
    }

    Fail-Action "Port $($script:FrontendPort) is already in use by PID $owner, but it is not the Polar frontend. Stop it first (menu option 11 or 'stop-all')." 6
    return $false
}

function Start-Frontend {
    if (-not (Assert-FrontendStartable)) { return }
    Assert-Node

    if (-not (Test-Path -LiteralPath (Join-Path $FrontendDir 'node_modules'))) {
        $npm = Get-NpmCommand
        if (-not $npm) { Fail-Action "npm was not found in PATH." 4 }
        Log 'web' 'Installing npm dependencies (frontend/node_modules is missing)...'
        $installLog = Get-LogFile 'frontend-install'
        $installErr = Get-LogFile 'frontend-install-error'
        $install = Start-Process -FilePath $npm -ArgumentList @('install') `
            -WorkingDirectory $FrontendDir `
            -RedirectStandardOutput $installLog -RedirectStandardError $installErr `
            -PassThru -WindowStyle Hidden -Wait
        if ($install.ExitCode -ne 0) {
            Show-LogTail $installLog 40
            Show-LogTail $installErr 40
            Fail-Action 'npm install failed.' 1
        }
    }

    $vite = Join-Path $FrontendDir 'node_modules\vite\bin\vite.js'
    if (-not (Test-Path -LiteralPath $vite)) {
        Fail-Action "Vite is not installed at $vite. Remove frontend/node_modules and start the frontend again to reinstall." 4
    }

    $log = Get-LogFile 'frontend'
    $err = Get-LogFile 'frontend-error'
    # Start node directly instead of `npm run dev`: npm spawns a cmd.exe
    # intermediary, which makes PID tracking and clean shutdown unreliable.
    $process = Start-Process -FilePath 'node' -ArgumentList @("`"$vite`"", '--port', "$($script:FrontendPort)", '--strictPort') `
        -WorkingDirectory $FrontendDir `
        -RedirectStandardOutput $log -RedirectStandardError $err `
        -PassThru -WindowStyle Hidden

    Save-Pid 'frontend' $process.Id
    Log 'web' "Started (PID $($process.Id)) - log: $log"

    $deadline = (Get-Date).AddSeconds(120)
    while ((Get-Date) -lt $deadline) {
        $owner = Get-PortOwnerPid $script:FrontendPort
        if (Test-FrontendReady) {
            $liveOwner = Get-PortOwnerPid $script:FrontendPort
            if ($liveOwner) { Save-Pid 'frontend' $liveOwner }
            Log 'web' "Vite dev server is ready on http://localhost:$($script:FrontendPort)"
            return
        }
        if (-not (Test-ProcessRunning $process.Id) -and -not $owner) {
            Log 'web' 'The frontend process exited during startup.' 'ERROR'
            Show-LogTail $log 50
            Show-LogTail $err 50
            Fail-Action 'Frontend failed to start.' 1
        }
        Start-Sleep -Seconds 2
    }

    Log 'web' 'Frontend did not become ready within 120 seconds.' 'ERROR'
    Show-LogTail $log 60
    Show-LogTail $err 40
    Fail-Action 'Frontend health-check timeout.' 5
}

function Stop-Frontend {
    param([switch]$Quiet)
    Stop-TrackedProcess 'frontend' | Out-Null
    Remove-Pid 'frontend'
    if (-not (Wait-PortFree $script:FrontendPort 20)) {
        if (-not $Quiet) { Log 'web' "Port $($script:FrontendPort) is still in use after stopping the frontend." 'WARN' }
        return
    }
    if (-not $Quiet) { Log 'web' 'Frontend stopped.' }
}

function Frontend-Status {
    $processId = Load-Pid 'frontend'
    $owner = Get-PortOwnerPid $script:FrontendPort
    $ready = Test-FrontendReady

    if ($processId -and (Test-ProcessRunning $processId)) {
        if ($ready) { Log 'web' "Running (PID $processId) - HTTP 200" }
        else { Log 'web' "Running (PID $processId) - not responding yet" 'WARN' }
        return
    }

    if ($owner) {
        if ($ready) { Log 'web' "Running (PID $owner, untracked) - HTTP 200" }
        else { Log 'web' "Port $($script:FrontendPort) held by PID $owner (untracked) - not responding" 'WARN' }
        return
    }

    Log 'web' 'Not running' 'WARN'
}

function Follow-FrontendLogs {
    $log = Get-LogFile 'frontend'
    if (-not (Test-Path -LiteralPath $log)) { Fail-Action "Log file not found: $log" 1 }
    Get-Content -LiteralPath $log -Wait -Tail 50
}

# ---------------------------------------------------------------------------
# Combined actions and status
# ---------------------------------------------------------------------------
function Start-All {
    Log 'init' 'Starting the full stack...'
    Assert-BackendEnv
    Assert-Java21
    Assert-DockerRunning
    Assert-Node
    Assert-StackPortsAvailable
    Start-Database

    if (Test-BackendRebuildRequired) {
        Log 'api' 'Backend sources or migrations changed since the last build; restarting to rebuild...' 'WARN'
        Stop-Backend -Quiet
    }

    Run-DatabaseMigrations
    Start-Backend -SkipMigrations
    Start-Frontend
    Show-Summary
}

function Stop-All {
    Log 'init' 'Stopping all services...'
    Stop-Frontend -Quiet
    Stop-Backend -Quiet
    Stop-Database
    Log 'init' 'All services stopped.'
}

function Restart-All {
    Stop-All
    Start-Sleep -Seconds 2
    Start-All
}

function Show-FlywayStatus {
    if (-not (Test-DatabaseHealthy)) { return $false }

    $sql = "SELECT installed_rank || ' | ' || version || ' | ' || description || ' | ' || CASE WHEN success THEN 'OK' ELSE 'FAILED' END || ' | ' || to_char(installed_on, 'YYYY-MM-DD HH24:MI') FROM flyway_schema_history ORDER BY installed_rank DESC LIMIT 5;"
    $result = Invoke-Psql -Sql $sql -TuplesOnly
    if ($result.ExitCode -ne 0) {
        Log 'db' 'Flyway history is not available yet (no migrations applied).' 'WARN'
        return $false
    }

    $rows = @($result.Output | Where-Object { "$_".Trim() -ne '' })
    if ($rows.Count -eq 0) {
        Log 'db' 'Flyway history is empty.' 'WARN'
        return $false
    }

    Write-Host ''
    Write-Rule '  DATABASE MIGRATION STATUS' 'CYAN'
    Write-Rule ('  ' + ('-' * 58)) 'GRAY'
    Write-Host '  rank | version | description | state | installed' -ForegroundColor $Color.GRAY
    foreach ($row in $rows) {
        Write-Host "  $row" -ForegroundColor $Color.GRAY
    }
    Write-Rule ('  ' + ('-' * 58)) 'GRAY'
    return $true
}

function Show-Full-Status {
    Database-Status
    Backend-Status
    Frontend-Status
    if (Test-DatabaseHealthy) {
        Show-FlywayStatus | Out-Null
    }
}

function Show-Summary {
    $backendPid = Get-PortOwnerPid $script:BackendPort
    if (-not $backendPid) { $backendPid = Load-Pid 'backend' }
    $frontendPid = Get-PortOwnerPid $script:FrontendPort
    if (-not $frontendPid) { $frontendPid = Load-Pid 'frontend' }

    Write-Host ''
    Write-Rule ('=' * 64) 'CYAN'
    Write-Host '  POLAR HRMS - STACK READY' -ForegroundColor $Color.BOLD
    Write-Rule ('=' * 64) 'CYAN'
    Log 'init' "Backend API:      http://localhost:$($script:BackendPort)/api/v1"
    Log 'init' "Swagger UI:       http://localhost:$($script:BackendPort)/swagger-ui.html"
    Log 'init' "Actuator Health:  http://localhost:$($script:BackendPort)/actuator/health"
    Log 'init' "API Health:       http://localhost:$($script:BackendPort)/api/v1/health"
    Log 'init' "Frontend:         http://localhost:$($script:FrontendPort)"
    Log 'init' "Database:         localhost:$($script:DbPort) (container: polar-hrms-postgres)"
    Log 'init' "Management:       http://localhost:$($script:ManagementPort) (prod profile)"
    if ($backendPid) { Log 'init' "Backend PID:      $backendPid" }
    if ($frontendPid) { Log 'init' "Frontend PID:     $frontendPid" }
    Show-FlywayStatus | Out-Null
    Write-Rule ('=' * 64) 'CYAN'
    Log 'init' "Stop everything later with menu option 15, -Action stop-all, or scripts\polar-hrms-stop.ps1."
}

# ---------------------------------------------------------------------------
# Backup and restore
# ---------------------------------------------------------------------------
function Get-SortedBackups {
    if (-not (Test-Path -LiteralPath $BACKUP_DIR)) { return @() }
    return @(
        Get-ChildItem -LiteralPath $BACKUP_DIR -Filter '*.dump' -File -ErrorAction SilentlyContinue |
            Sort-Object LastWriteTime -Descending
    )
}

function Backup-Database {
    Assert-DockerRunning
    Ensure-Database

    $timestamp = Get-Date -Format 'yyyyMMdd-HHmmss'
    $name = "polar_hrms_$timestamp.dump"
    $file = Join-Path $BACKUP_DIR $name
    $remote = "/tmp/$name"
    $containerPath = "$($script:ContainerName):$remote"

    Log 'db' "Backing up the database to $file ..."
    $dump = Invoke-Docker @(
        'exec', $script:ContainerName,
        'pg_dump', '-U', (Get-OwnerUser), '-d', $script:DatabaseName,
        '-Fc', '-f', $remote
    )
    if ($dump.ExitCode -ne 0) {
        Show-OutputLines $dump.Output 30
        $null = Invoke-Docker @('exec', $script:ContainerName, 'rm', '-f', $remote)
        Fail-Action 'pg_dump failed.' 1
    }

    # Verify the archive is readable before copying it out.
    $verify = Invoke-Docker @('exec', $script:ContainerName, 'pg_restore', '-l', $remote)
    if ($verify.ExitCode -ne 0) {
        Show-OutputLines $verify.Output 30
        $null = Invoke-Docker @('exec', $script:ContainerName, 'rm', '-f', $remote)
        Fail-Action 'The new dump cannot be read by pg_restore.' 1
    }

    $copy = Invoke-Docker @('cp', $containerPath, $file)
    $null = Invoke-Docker @('exec', $script:ContainerName, 'rm', '-f', $remote)
    if ($copy.ExitCode -ne 0) {
        Show-OutputLines $copy.Output 30
        Remove-Item -LiteralPath $file -Force -ErrorAction SilentlyContinue
        Fail-Action 'Could not copy the dump out of the container.' 1
    }

    if (-not (Test-Path -LiteralPath $file) -or (Get-Item -LiteralPath $file).Length -eq 0) {
        Remove-Item -LiteralPath $file -Force -ErrorAction SilentlyContinue
        Fail-Action 'The backup file is missing or empty.' 1
    }

    $sizeMb = [Math]::Round((Get-Item -LiteralPath $file).Length / 1MB, 2)
    Log 'db' "Backup complete and verified: $file ($sizeMb MB)"
}

function List-Backups {
    $files = @(Get-SortedBackups)
    if ($files.Count -eq 0) {
        Log 'db' "No backups found in $BACKUP_DIR" 'WARN'
        return
    }
    Log 'db' "Backups in $BACKUP_DIR (newest first):"
    foreach ($file in $files) {
        $sizeMb = [Math]::Round($file.Length / 1MB, 2)
        Log 'db' "  $($file.Name) - $sizeMb MB - $($file.LastWriteTime.ToString('yyyy-MM-dd HH:mm:ss'))"
    }
}

function Select-BackupFile {
    param([string]$RequestedFile)

    if ($RequestedFile) {
        $file = $RequestedFile
        if (-not [System.IO.Path]::IsPathRooted($file)) {
            $candidate = Join-Path $BACKUP_DIR $file
            if (Test-Path -LiteralPath $candidate) { $file = $candidate }
        }
        if (-not (Test-Path -LiteralPath $file)) {
            Fail-Action "Backup file not found: $RequestedFile" 3
        }
        return (Get-Item -LiteralPath $file)
    }

    $files = @(Get-SortedBackups)
    if ($files.Count -eq 0) {
        Fail-Action "No backups found in $BACKUP_DIR. Create one with menu option 18 first." 1
    }

    if (-not $script:InMenu) {
        Log 'db' "No -BackupFile supplied; restoring the newest backup: $($files[0].Name)"
        return $files[0]
    }

    Write-Host ''
    Write-Host 'Available backups (newest first):'
    for ($i = 0; $i -lt $files.Count; $i++) {
        $sizeMb = [Math]::Round($files[$i].Length / 1MB, 2)
        Write-Host ("  {0}. {1} - {2} MB - {3}" -f ($i + 1), $files[$i].Name, $sizeMb, $files[$i].LastWriteTime.ToString('yyyy-MM-dd HH:mm:ss'))
    }
    $choice = Read-Host "Select a backup number (1-$($files.Count)) or 0 to cancel"
    if ($choice -notmatch '^\d+$') { Fail-Action 'Restore cancelled.' 1 }
    $number = [int]$choice
    if ($number -eq 0) { Fail-Action 'Restore cancelled.' 1 }
    if ($number -lt 1 -or $number -gt $files.Count) { Fail-Action 'Invalid backup selection.' 2 }
    return $files[$number - 1]
}

function Restore-Database {
    param([string]$RequestedFile)

    Assert-DockerRunning
    Ensure-Database

    $file = Select-BackupFile -RequestedFile $RequestedFile
    $remote = '/tmp/polar_restore.dump'
    $containerPath = "$($script:ContainerName):$remote"

    $backendPid = Load-Pid 'backend'
    $portOwner = Get-PortOwnerPid $script:BackendPort
    $backendWasRunning = [bool](($backendPid -and (Test-ProcessRunning $backendPid)) -or $portOwner)

    Log 'db' "Restoring from $($file.FullName) ..."
    $copy = Invoke-Docker @('cp', $file.FullName, $containerPath)
    if ($copy.ExitCode -ne 0) {
        Show-OutputLines $copy.Output 30
        Fail-Action 'Could not copy the backup into the container.' 1
    }

    $verify = Invoke-Docker @('exec', $script:ContainerName, 'pg_restore', '-l', $remote)
    if ($verify.ExitCode -ne 0) {
        Show-OutputLines $verify.Output 30
        $null = Invoke-Docker @('exec', $script:ContainerName, 'rm', '-f', $remote)
        Fail-Action "Backup '$($file.Name)' is corrupt or truncated." 1
    }

    if ($backendWasRunning) {
        Log 'db' 'Stopping the backend so it cannot hold locks during the restore...'
        Stop-Backend -Quiet
    }

    $restore = Invoke-Docker @(
        'exec', $script:ContainerName,
        'pg_restore', '-U', (Get-OwnerUser), '-d', $script:DatabaseName,
        '--clean', '--if-exists', '--no-owner', '--no-privileges',
        '--single-transaction', $remote
    )
    $null = Invoke-Docker @('exec', $script:ContainerName, 'rm', '-f', $remote)

    if ($restore.ExitCode -ne 0) {
        Show-OutputLines $restore.Output 60
        if ($backendWasRunning) {
            Log 'db' 'Restarting the backend after the failed restore...'
            try { Start-Backend -SkipMigrations } catch { Log 'api' "Backend restart failed: $($_.Exception.Message)" 'WARN' }
        }
        Fail-Action 'Restore failed; the transaction was rolled back and the database is unchanged.' 1
    }

    $version = 'unknown'
    try {
        $version = Invoke-PsqlScalar "SELECT version FROM public.flyway_schema_history WHERE success ORDER BY installed_rank DESC LIMIT 1;"
    } catch { }
    Log 'db' "Restore complete: $($file.Name) (Flyway schema version $version)"

    # --no-privileges intentionally skips ACLs; repair the runtime role and
    # grants, then apply any migrations newer than the backup.
    Ensure-RuntimeRole
    $script:MigrationsRan = $true
    try {
        Run-DatabaseMigrations
    } catch {
        Fail-Action "Restore completed, but post-restore migrations failed. Run menu option 21 (or -Action migrate-db) after fixing the error. $($_.Exception.Message)" 1
    }

    if ($backendWasRunning) {
        Log 'db' 'Restarting the backend after the restore...'
        Start-Backend -SkipMigrations
    }
    Log 'db' 'Database restore completed successfully.'
}

# ---------------------------------------------------------------------------
# Menu
# ---------------------------------------------------------------------------
function Show-Banner {
    if ($script:IsTTY) { try { Clear-Host } catch { } }
    Write-Rule ('=' * 64) 'CYAN'
    Write-Host '  POLAR HRMS LAUNCHER  v1.1.0' -ForegroundColor $Color.BOLD
    Write-Host '  Multi-tenant SaaS HR platform for India' -ForegroundColor $Color.CYAN
    Write-Rule ('=' * 64) 'CYAN'
}

function Show-Menu {
    Show-Banner
    Write-Section 'Database'
    Write-Host '    1. Start Database'
    Write-Host '    2. Stop Database'
    Write-Host '    3. Remove Database + Volumes (deletes local data)'
    Write-Host '    4. Database Status'

    Write-Section 'Backend'
    Write-Host '    5. Start Backend'
    Write-Host '    6. Stop Backend'
    Write-Host '    7. Backend Status'
    Write-Host '    8. Follow Backend Logs'
    Write-Host '    9. Follow Backend Error Logs'

    Write-Section 'Frontend'
    Write-Host '   10. Start Frontend'
    Write-Host '   11. Stop Frontend'
    Write-Host '   12. Frontend Status'
    Write-Host '   13. Follow Frontend Logs'

    Write-Section 'Full Stack'
    Write-Host '   14. Start All (Database + Backend + Frontend)'
    Write-Host '   15. Stop All'
    Write-Host '   16. Restart All'
    Write-Host '   17. Show Full Status'

    Write-Section 'Database Management'
    Write-Host '   18. Backup Database'
    Write-Host '   19. List Backups'
    Write-Host '   20. Restore Database'
    Write-Host '   21. Run Database Migrations (Flyway)'

    Write-Host ''
    Write-Host '    0. Exit' -ForegroundColor $Color.RED
    Write-Host ''
}

function Invoke-MenuAction {
    param([int]$Choice)
    switch ($Choice) {
        1  { Start-Database }
        2  { Stop-Database }
        3  { Remove-Database }
        4  { Database-Status }
        5  { Start-Backend }
        6  { Stop-Backend }
        7  { Backend-Status }
        8  { Follow-BackendLogs }
        9  { Follow-BackendErrorLogs }
        10 { Start-Frontend }
        11 { Stop-Frontend }
        12 { Frontend-Status }
        13 { Follow-FrontendLogs }
        14 { Start-All }
        15 { Stop-All }
        16 { Restart-All }
        17 { Show-Full-Status }
        18 { Backup-Database }
        19 { List-Backups }
        20 { Restore-Database }
        21 { Run-DatabaseMigrations }
        default { Fail-Action "Invalid menu choice: $Choice" 2 }
    }
}

function Invoke-Action {
    param([string]$Name)
    switch ($Name.ToLowerInvariant()) {
        'start-all'      { Start-All }
        'stop-all'       { Stop-All }
        'restart-all'    { Restart-All }
        'status'         { Show-Full-Status }
        'start-db'       { Start-Database }
        'stop-db'        { Stop-Database }
        'remove-db'      { Remove-Database }
        'db-status'      { Database-Status }
        'start-backend'  { Start-Backend }
        'stop-backend'   { Stop-Backend }
        'backend-status' { Backend-Status }
        'start-frontend' { Start-Frontend }
        'stop-frontend'  { Stop-Frontend }
        'frontend-status'{ Frontend-Status }
        'backup-db'      { Backup-Database }
        'list-backups'   { List-Backups }
        'restore-db'     { Restore-Database -RequestedFile $script:OptBackupFile }
        'migrate-db'     { Run-DatabaseMigrations }
        'repair-db'      { Run-DatabaseMigrations -Repair }
        'check-env'      { Check-Env }
        'check-ports'    { Check-Ports }
        default          { Fail-Action "Unknown action '$Name'. Use -Help for the action list." 2 }
    }
}

function Show-Usage {
    @"
Usage:
  .\polar-hrms-start.ps1                      Interactive menu
  .\polar-hrms-start.ps1 -Action <action>     Run one action
  .\polar-hrms-start.ps1 -Help                Show this help

Actions:
  start-all, stop-all, restart-all, status
  start-db, stop-db, remove-db, db-status
  start-backend, stop-backend, backend-status
  start-frontend, stop-frontend, frontend-status
  backup-db, list-backups, restore-db, migrate-db, repair-db, check-env, check-ports

Options:
  -BackupFile <path>   Backup used by restore-db (default: newest backup)
  -NoMenu              Require an -Action instead of opening the menu

Notes:
  start-backend and start-all run pending Flyway migrations, create/repair
  the polar_runtime role, and re-apply runtime grants before the JVM starts.
  restore-db stops the backend during the restore and restarts it afterwards.
  repair-db explicitly realigns Flyway checksums/history; take a verified
  backup and verify the schema before running it, then run migrate-db.
"@ | Write-Host
}

# ---------------------------------------------------------------------------
# Entry point
# ---------------------------------------------------------------------------
function Main {
    if ($Help) {
        Show-Usage
        return
    }
    if ($NoMenu -and [string]::IsNullOrWhiteSpace($Action)) {
        Show-Usage
        exit 2
    }

    try {
        Load-EnvFiles
    } catch {
        $code = Get-ErrorExitCode $_
        if (-not (Test-ErrorWasLogged $_)) {
            Log 'init' "Could not load configuration: $($_.Exception.Message)" 'ERROR'
        }
        exit $code
    }

    if (-not [string]::IsNullOrWhiteSpace($Action)) {
        try {
            Invoke-Action $Action
            exit 0
        } catch {
            $code = Get-ErrorExitCode $_
            if (-not (Test-ErrorWasLogged $_)) {
                Log 'init' "Action failed: $($_.Exception.Message)" 'ERROR'
            }
            exit $code
        }
    }

    $script:InMenu = $true
    while ($true) {
        try {
            Show-Menu
        } catch {
            Log 'init' "Could not render the menu: $($_.Exception.Message)" 'WARN'
        }

        try {
            $choice = Read-Host 'Select option (0-21)'
        } catch {
            break
        }
        if ($null -eq $choice) { break }
        $choice = "$choice".Trim()

        if ($choice -eq '0') {
            Log 'init' 'Goodbye!'
            break
        }
        if ($choice -notmatch '^\d+$') {
            Log 'init' 'Invalid input; enter a number from 0 to 21.' 'WARN'
            continue
        }

        $number = [int]$choice
        if ($number -lt 1 -or $number -gt 21) {
            Log 'init' 'Invalid choice; enter a number from 0 to 21.' 'WARN'
            continue
        }

        try {
            # Reload .env files before every menu action so edits made while the
            # menu is open (including shared DB credentials) take effect immediately.
            Load-EnvFiles
            Invoke-MenuAction -Choice $number
        } catch {
            $code = Get-ErrorExitCode $_
            if (-not (Test-ErrorWasLogged $_)) {
                Log 'init' "Action failed: $($_.Exception.Message)" 'ERROR'
            } else {
                Log 'init' "Action failed with exit code $code. The menu is still available." 'WARN'
            }
        }

        Write-Host ''
        try {
            $null = Read-Host 'Press Enter to continue'
        } catch {
            break
        }
    }
}

if ($MyInvocation.InvocationName -ne '.') { Main }
