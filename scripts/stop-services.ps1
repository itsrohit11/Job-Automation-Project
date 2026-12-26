# Stops the Java services started by start-services.ps1 (infrastructure containers keep running).
#   .\scripts\stop-services.ps1          # services only
#   docker compose down                  # also stop MySQL + RabbitMQ (data is kept)
$names = 'discovery-server', 'api-gateway', 'skeleton-service', 'user-profile-service', 'job-discovery-service', 'scheduler-service', 'ai-analysis-service'
$found = $false
Get-CimInstance Win32_Process -Filter "Name = 'java.exe'" | ForEach-Object {
    foreach ($n in $names) {
        if ($_.CommandLine -match [regex]::Escape("$n-0.1.0-SNAPSHOT.jar")) {
            Stop-Process -Id $_.ProcessId -Force
            Write-Host "Stopped $n (pid $($_.ProcessId))"
            $found = $true
        }
    }
}
if (-not $found) { Write-Host 'No services were running.' }
