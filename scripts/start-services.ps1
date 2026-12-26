# Starts Eureka, the user-profile, job-discovery and scheduler services, the skeleton service (unless -SkipSkeleton)
# ai-analysis-service (only when ANTHROPIC_API_KEY is filled in .env, and not with -SkipAI) and the API gateway,
# each in its own window.
# Prerequisites: .\scripts\start-infra.ps1 has succeeded and the jars are built:  mvn -q install
#   .\scripts\start-services.ps1                  # everything
#   .\scripts\start-services.ps1 -SkipSkeleton    # without the Phase 1 demo service: saves about 320 MB of RAM
#   .\scripts\start-services.ps1 -SkipAI          # without the AI analysis service (also skipped automatically when the key is empty)
#
# Least privilege: .env is read into a table, NOT into this session's environment. Each service is started
# with only the secrets it needs (set just before Start-Process, removed right after), so the gateway
# never sees database passwords and so on.
param([switch]$SkipSkeleton, [switch]$SkipAI)
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
Set-Location $root

$envFile = Join-Path $root '.env'
if (-not (Test-Path $envFile)) { throw ".env not found. Run:  node scripts\generate-secrets.mjs" }
$cfg = @{}
Get-Content $envFile | ForEach-Object {
    $line = $_.Trim()
    if ($line -and -not $line.StartsWith('#')) {
        $i = $line.IndexOf('=')
        if ($i -gt 0) { $cfg[$line.Substring(0, $i).Trim()] = $line.Substring($i + 1).Trim() }
    }
}
function Get-Cfg([string]$key, [string]$default = '') {
    if ($cfg.ContainsKey($key) -and $cfg[$key] -ne '') { return $cfg[$key] } else { return $default }
}

$logDir = Get-Cfg 'LOG_DIR' (Join-Path $root 'logs')
if (-not [System.IO.Path]::IsPathRooted($logDir)) { $logDir = Join-Path $root $logDir }
$logDir = (New-Item -ItemType Directory -Force -Path $logDir).FullName

# Small-laptop JVM settings (measured: about 15% less memory than plain -Xmx256m). Override with $env:JAVA_OPTS_LOCAL.
$javaOptions = if ($env:JAVA_OPTS_LOCAL) { $env:JAVA_OPTS_LOCAL -split ' ' } else {
    @('-Xmx160m', '-Xss512k', '-XX:MaxMetaspaceSize=128m', '-XX:ReservedCodeCacheSize=48m',
      '-XX:TieredStopAtLevel=1', '-XX:MaxDirectMemorySize=32m', '-XX:+UseSerialGC')
}

# Use the JDK that Maven used (JAVA_HOME) when it is set; a different "java" earlier on PATH is a common reason
# for a service window that closes at once. Services need Java 21.
$javaExe = 'java'
if ($env:JAVA_HOME -and (Test-Path (Join-Path $env:JAVA_HOME 'bin\java.exe'))) { $javaExe = Join-Path $env:JAVA_HOME 'bin\java.exe' }
$prevEap = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
$javaVersionText = (& $javaExe -version 2>&1 | Out-String)
$ErrorActionPreference = $prevEap
if ($javaVersionText -match 'version "(\d+)') {
    if ([int]$Matches[1] -lt 21) { throw "Java 21 or newer is required, but '$javaExe' is Java $($Matches[1]). Set JAVA_HOME to a JDK 21 and open a new PowerShell window." }
} else {
    throw "Could not run '$javaExe -version'. Install JDK 21 and set JAVA_HOME."
}
Write-Host "Using $javaExe" -ForegroundColor DarkGray

function Get-Jar([string]$service) {
    $jar = Join-Path $root "services\$service\target\$service-0.1.0-SNAPSHOT.jar"
    if (-not (Test-Path $jar)) { throw "$jar not found. Build first:  mvn -q install" }
    return $jar
}

# Starts a service with exactly the given environment variables, then removes them from this session.
function Start-JobService([string]$service, [string]$title, [hashtable]$serviceEnv = @{}) {
    $common = @{ LOG_DIR = $logDir; EUREKA_URL = (Get-Cfg 'EUREKA_URL' 'http://localhost:8761/eureka') }
    $all = $common + $serviceEnv
    foreach ($k in $all.Keys) { [Environment]::SetEnvironmentVariable($k, [string]$all[$k], 'Process') }
    try {
        # The jar path contains spaces on many machines; Start-Process does not quote array items, so quote it here.
        $jvmArgs = $javaOptions + @('-jar', ('"' + (Get-Jar $service) + '"'))
        $p = Start-Process -FilePath $javaExe -ArgumentList $jvmArgs -WorkingDirectory $root -PassThru
        Write-Host "Started $title (pid $($p.Id)); logs: $logDir\$service"
        Start-Sleep -Seconds 4
        if ($p.HasExited) { throw "$title stopped right after starting (exit code $($p.ExitCode)). Run this to see why:  & '$javaExe' -jar '$(Get-Jar $service)'" }
    } finally {
        foreach ($k in $all.Keys) { [Environment]::SetEnvironmentVariable($k, $null, 'Process') }
    }
}

function Wait-Url([string]$url, [string]$name, [int]$timeoutSeconds = 120) {
    $deadline = (Get-Date).AddSeconds($timeoutSeconds)
    while ((Get-Date) -lt $deadline) {
        try {
            $r = Invoke-RestMethod -Uri $url -TimeoutSec 3
            if ($r.status -eq 'UP') { Write-Host "$name is UP" -ForegroundColor Green; return }
        } catch { }
        Start-Sleep -Seconds 3
    }
    throw "$name did not become healthy within $timeoutSeconds seconds. Check $logDir\"
}

Start-JobService 'discovery-server' 'Eureka'
Wait-Url 'http://localhost:8761/actuator/health' 'Eureka'

Start-JobService 'user-profile-service' 'user-profile service' @{
    DB_HOST = (Get-Cfg 'DB_HOST' 'localhost'); DB_PORT = (Get-Cfg 'DB_PORT' '3306'); DB_PASSWORD = (Get-Cfg 'DB_PASSWORD_USER')
    JWT_SECRET = (Get-Cfg 'JWT_SECRET'); APP_ADMIN_USERNAME = (Get-Cfg 'APP_ADMIN_USERNAME' 'admin'); APP_ADMIN_PASSWORD = (Get-Cfg 'APP_ADMIN_PASSWORD')
}
# Optional test settings (used by verify-phase3-scenarios.mjs): point the board readers at a local fake server.
$discoveryExtra = @{}
foreach ($k in 'APP_SOURCES_GREENHOUSE_BASE', 'APP_SOURCES_LEVER_BASE', 'APP_SOURCES_LEVER_EU_BASE', 'APP_DISCOVERY_DETAIL_DELAY') {
    $v = [Environment]::GetEnvironmentVariable($k)
    if (-not $v) { $v = Get-Cfg $k }
    if ($v) { $discoveryExtra[$k] = $v }
}
Start-JobService 'job-discovery-service' 'job-discovery service' ($discoveryExtra + @{
    DB_HOST = (Get-Cfg 'DB_HOST' 'localhost'); DB_PORT = (Get-Cfg 'DB_PORT' '3306'); DB_PASSWORD = (Get-Cfg 'DB_PASSWORD_JOB')
    RABBIT_HOST = (Get-Cfg 'RABBIT_HOST' 'localhost'); RABBIT_PORT = (Get-Cfg 'RABBIT_PORT' '5672')
    RABBIT_USER = (Get-Cfg 'RABBITMQ_USER'); RABBIT_PASSWORD = (Get-Cfg 'RABBITMQ_PASSWORD'); JWT_SECRET = (Get-Cfg 'JWT_SECRET')
    USER_PROFILE_URL = (Get-Cfg 'USER_PROFILE_URL' 'http://localhost:8081')
})
Start-JobService 'scheduler-service' 'scheduler service' @{
    DB_HOST = (Get-Cfg 'DB_HOST' 'localhost'); DB_PORT = (Get-Cfg 'DB_PORT' '3306'); DB_PASSWORD = (Get-Cfg 'DB_PASSWORD_SCHEDULER')
    RABBIT_HOST = (Get-Cfg 'RABBIT_HOST' 'localhost'); RABBIT_PORT = (Get-Cfg 'RABBIT_PORT' '5672')
    RABBIT_USER = (Get-Cfg 'RABBITMQ_USER'); RABBIT_PASSWORD = (Get-Cfg 'RABBITMQ_PASSWORD'); JWT_SECRET = (Get-Cfg 'JWT_SECRET')
    USER_PROFILE_URL = (Get-Cfg 'USER_PROFILE_URL' 'http://localhost:8081')
}
# The walking skeleton only proves the platform (verify-phase1.mjs needs it).
if (-not $SkipSkeleton) {
    Start-JobService 'skeleton-service' 'skeleton service' @{
        DB_HOST = (Get-Cfg 'DB_HOST' 'localhost'); DB_PORT = (Get-Cfg 'DB_PORT' '3306'); DB_PASSWORD = (Get-Cfg 'DB_PASSWORD_SKELETON')
        RABBIT_HOST = (Get-Cfg 'RABBIT_HOST' 'localhost'); RABBIT_PORT = (Get-Cfg 'RABBIT_PORT' '5672')
        RABBIT_USER = (Get-Cfg 'RABBITMQ_USER'); RABBIT_PASSWORD = (Get-Cfg 'RABBITMQ_PASSWORD'); JWT_SECRET = (Get-Cfg 'JWT_SECRET')
    }
}
# AI analysis needs your Anthropic key. With an empty key it is skipped (the rest of the platform runs without AI).
$aiStarted = $false
# A value set in this PowerShell session (for example by a test) wins over the same key in .env.
$aiKey = if ($env:ANTHROPIC_API_KEY) { $env:ANTHROPIC_API_KEY } else { Get-Cfg 'ANTHROPIC_API_KEY' }
if ($SkipAI) {
    Write-Host '-SkipAI: ai-analysis-service not started.'
} elseif (-not $aiKey) {
    Write-Host 'ANTHROPIC_API_KEY is empty in .env: ai-analysis-service not started (nothing is sent to Anthropic).' -ForegroundColor Yellow
} else {
    $aiEnv = @{
        DB_HOST = (Get-Cfg 'DB_HOST' 'localhost'); DB_PORT = (Get-Cfg 'DB_PORT' '3306'); DB_PASSWORD = (Get-Cfg 'DB_PASSWORD_ANALYSIS')
        RABBIT_HOST = (Get-Cfg 'RABBIT_HOST' 'localhost'); RABBIT_PORT = (Get-Cfg 'RABBIT_PORT' '5672')
        RABBIT_USER = (Get-Cfg 'RABBITMQ_USER'); RABBIT_PASSWORD = (Get-Cfg 'RABBITMQ_PASSWORD'); JWT_SECRET = (Get-Cfg 'JWT_SECRET')
        ANTHROPIC_API_KEY = $aiKey; CLAUDE_MONTHLY_BUDGET_USD = $(if ($env:CLAUDE_MONTHLY_BUDGET_USD) { $env:CLAUDE_MONTHLY_BUDGET_USD } else { Get-Cfg 'CLAUDE_MONTHLY_BUDGET_USD' '10' })
        USER_PROFILE_URL = (Get-Cfg 'USER_PROFILE_URL' 'http://localhost:8081'); JOB_DISCOVERY_URL = (Get-Cfg 'JOB_DISCOVERY_URL' 'http://localhost:8082')
    }
    # Optional: another model / prices, and test settings (used by verify-phase4.mjs).
    foreach ($k in 'ANTHROPIC_BASE_URL', 'CLAUDE_MODEL', 'CLAUDE_INPUT_USD_PER_MTOK', 'CLAUDE_OUTPUT_USD_PER_MTOK', 'APP_AI_RETRYBACKOFF', 'APP_AI_POLLINTERVAL', 'APP_AI_AUTHPAUSE') {
        $v = [Environment]::GetEnvironmentVariable($k)
        if (-not $v) { $v = Get-Cfg $k }
        if ($v) { $aiEnv[$k] = $v }
    }
    Start-JobService 'ai-analysis-service' 'AI analysis service' $aiEnv
    $aiStarted = $true
}
Start-JobService 'api-gateway' 'API gateway' @{ JWT_SECRET = (Get-Cfg 'JWT_SECRET') }

Wait-Url 'http://localhost:8081/actuator/health' 'User profile service'
Wait-Url 'http://localhost:8082/actuator/health' 'Job discovery service'
Wait-Url 'http://localhost:8090/actuator/health' 'Scheduler service'
if (-not $SkipSkeleton) { Wait-Url 'http://localhost:8099/actuator/health' 'Skeleton service' }
if ($aiStarted) { Wait-Url 'http://localhost:8084/actuator/health' 'AI analysis service' }
Wait-Url 'http://localhost:8080/actuator/health' 'API gateway'
Write-Host 'All services are up. Registration in Eureka can take up to a minute. Then run: node scripts\verify-phase3.mjs' -ForegroundColor Green
