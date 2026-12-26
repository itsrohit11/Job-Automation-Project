# Loads KEY=VALUE lines from .env into the CURRENT PowerShell process.
# Usage (dot-source so the variables stay in your session):   . .\scripts\load-env.ps1
param([string]$EnvFile = (Join-Path (Split-Path -Parent $PSScriptRoot) '.env'))

if (-not (Test-Path $EnvFile)) {
    throw ".env not found at $EnvFile. Copy .env.example to .env and change every value."
}

Get-Content $EnvFile | ForEach-Object {
    $line = $_.Trim()
    if ($line -and -not $line.StartsWith('#')) {
        $i = $line.IndexOf('=')
        if ($i -gt 0) {
            $name  = $line.Substring(0, $i).Trim()
            $value = $line.Substring($i + 1).Trim()
            [Environment]::SetEnvironmentVariable($name, $value, 'Process')
        }
    }
}
Write-Host "Loaded environment from $EnvFile"
