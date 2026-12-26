# Shows which parts of Job Automation are running, by trying each local port.
#   .\ja status      (or:  powershell -ExecutionPolicy Bypass -File scripts\status.ps1)
$root = Split-Path -Parent $PSScriptRoot
$cfg = @{}
$envFile = Join-Path $root '.env'
if (Test-Path $envFile) {
    Get-Content $envFile | ForEach-Object {
        $line = $_.Trim()
        if ($line -and -not $line.StartsWith('#')) {
            $i = $line.IndexOf('=')
            if ($i -gt 0) { $cfg[$line.Substring(0, $i).Trim()] = $line.Substring($i + 1).Trim() }
        }
    }
}
function Get-Port([string]$key, [int]$default) {
    if ($cfg.ContainsKey($key) -and $cfg[$key] -match '^\d+$') { return [int]$cfg[$key] } else { return $default }
}
function Test-Port([int]$port) {
    $client = New-Object System.Net.Sockets.TcpClient
    try {
        $task = $client.ConnectAsync('127.0.0.1', $port)
        return ($task.Wait(700) -and $client.Connected)
    } catch {
        return $false
    } finally {
        $client.Close()
    }
}

$hasKey = $cfg.ContainsKey('ANTHROPIC_API_KEY') -and $cfg['ANTHROPIC_API_KEY'] -ne ''
$parts = @(
    @{ Name = 'Database (MySQL)';          Port = (Get-Port 'DB_PORT' 3306);     Needed = $true },
    @{ Name = 'Message broker (RabbitMQ)'; Port = (Get-Port 'RABBIT_PORT' 5672); Needed = $true },
    @{ Name = 'Eureka';                    Port = 8761; Needed = $true },
    @{ Name = 'User profile service';      Port = 8081; Needed = $true },
    @{ Name = 'Job discovery service';     Port = 8082; Needed = $true },
    @{ Name = 'Scheduler service';         Port = 8090; Needed = $true },
    @{ Name = 'AI analysis service';       Port = 8084; Needed = $hasKey },
    @{ Name = 'API gateway';               Port = 8080; Needed = $true },
    @{ Name = 'Screen (localhost:4200)';   Port = 4200; Needed = $true }
)

Write-Host ''
$missing = 0
foreach ($p in $parts) {
    $label = ('  {0,-28} port {1,-6}' -f $p.Name, $p.Port)
    if (Test-Port $p.Port) {
        Write-Host "$label RUNNING" -ForegroundColor Green
    } elseif ($p.Needed) {
        Write-Host "$label stopped" -ForegroundColor Red
        $missing++
    } else {
        Write-Host "$label off (no Anthropic key in .env yet)" -ForegroundColor DarkGray
    }
}
Write-Host ''
if ($missing -eq 0) {
    Write-Host '  Everything is running. Open http://localhost:4200' -ForegroundColor Green
} elseif ($missing -eq @($parts | Where-Object { $_.Needed }).Count) {
    Write-Host '  Nothing is running. Start it with:  .\ja start'
} else {
    Write-Host "  $missing part(s) are not running. Right after a start, wait a minute and check again."
    Write-Host '  If it stays like this:  .\ja stop   and then   .\ja start'
}
Write-Host ''
