# Starts MySQL and RabbitMQ (Docker Compose) and waits until both are healthy and the RabbitMQ
# topology (infra/rabbitmq/definitions.json) has been imported.
#   .\scripts\start-infra.ps1
# 'Continue' on purpose: Windows PowerShell 5.1 turns any text a native program writes to stderr (docker plugin
# warnings, docker compose progress) into a terminating error under 'Stop'. Failures are caught by the exit-code checks below.
$ErrorActionPreference = 'Continue'
$root = Split-Path -Parent $PSScriptRoot
Set-Location $root

if (-not (Test-Path '.env') -or (Select-String -Path '.env' -Pattern '^\s*[A-Za-z_][A-Za-z0-9_]*\s*=.*change-me' -Quiet)) {
    Write-Host ".env is missing or still contains 'change-me' placeholders. Generate strong secrets first:" -ForegroundColor Yellow
    Write-Host "    node scripts\generate-secrets.mjs" -ForegroundColor Yellow
    exit 1
}

docker info *> $null
if ($LASTEXITCODE -ne 0) { throw 'Docker is not running. Start Docker Desktop and try again.' }

docker compose up -d
if ($LASTEXITCODE -ne 0) { throw 'docker compose up failed (see output above).' }

function Wait-Healthy([string]$container, [int]$timeoutSeconds = 180) {
    $deadline = (Get-Date).AddSeconds($timeoutSeconds)
    while ((Get-Date) -lt $deadline) {
        $status = docker inspect --format '{{.State.Health.Status}}' $container 2>$null
        if ($status -eq 'healthy') { Write-Host "$container is healthy" -ForegroundColor Green; return }
        Start-Sleep -Seconds 3
    }
    throw "$container did not become healthy within $timeoutSeconds seconds. Run: docker logs $container"
}
Wait-Healthy 'ja-mysql'
Wait-Healthy 'ja-rabbitmq'

# The one-shot import job must have finished successfully (exit code 0).
$deadline = (Get-Date).AddSeconds(60)
do {
    $state = docker inspect --format '{{.State.Status}} {{.State.ExitCode}}' 'ja-rabbitmq-init' 2>$null
    if ($state -eq 'exited 0') { break }
    Start-Sleep -Seconds 2
} while ((Get-Date) -lt $deadline)
if ($state -ne 'exited 0') { throw "RabbitMQ topology import did not finish (state: $state). Run: docker logs ja-rabbitmq-init" }
Write-Host 'RabbitMQ topology imported.' -ForegroundColor Green
Write-Host 'Infrastructure is ready. RabbitMQ console: http://localhost:15672'
