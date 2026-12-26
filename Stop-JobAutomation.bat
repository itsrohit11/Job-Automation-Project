@echo off
setlocal
cd /d "%~dp0"
title Job Automation - stopping
echo Stopping services...
powershell -NoProfile -ExecutionPolicy Bypass -File scripts\stop-services.ps1
echo Stopping the screen...
powershell -NoProfile -Command "Get-NetTCPConnection -LocalPort 4200 -State Listen -ErrorAction SilentlyContinue | ForEach-Object { Stop-Process -Id $_.OwningProcess -Force }"
echo Stopping database and broker (your data is kept)...
docker compose down
echo Done.
timeout /t 5 >nul
