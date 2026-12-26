@echo off
rem Job Automation - short commands.
rem   ja start     start everything and open the browser
rem   ja stop      stop everything (your data is kept)
rem   ja update    after new code arrived: stop, rebuild, start again
rem   ja status    show what is running
rem Double-click this file (or type ja with nothing after it) for a menu.
rem In PowerShell type  .\ja start  ; in Command Prompt type  ja start
setlocal
cd /d "%~dp0"
set "JA_CMD=%~1"
set "JA_MENU="
if not "%JA_CMD%"=="" goto dispatch

echo.
echo   Job Automation
echo   --------------
echo    1  Start    everything, then open the browser
echo    2  Stop     everything (your data is kept)
echo    3  Update   after new code: stop, rebuild, start
echo    4  Status   what is running
echo    5  Exit
echo.
set "JA_MENU=1"
choice /c 12345 /n /m "  Press 1, 2, 3, 4 or 5: "
if errorlevel 5 exit /b 0
if errorlevel 4 goto status
if errorlevel 3 goto update
if errorlevel 2 goto stop
goto start

:dispatch
if /i "%JA_CMD%"=="start" goto start
if /i "%JA_CMD%"=="stop" goto stop
if /i "%JA_CMD%"=="update" goto update
if /i "%JA_CMD%"=="status" goto status
echo Unknown command "%JA_CMD%". Use one of:  start  stop  update  status
exit /b 1

:start
curl -s -o nul http://localhost:8080/actuator/health
if errorlevel 1 goto start_now
curl -s -o nul http://localhost:4200
if not errorlevel 1 goto already_running
echo The services are already running. Starting only the screen.
start "Job Automation UI" /min node scripts\serve-ui.mjs
timeout /t 3 /nobreak >nul
:already_running
echo Job Automation is running. Opening http://localhost:4200
start "" http://localhost:4200
goto done
:start_now
call "%~dp0Start-JobAutomation.bat"
goto done

:stop
call "%~dp0Stop-JobAutomation.bat"
goto done

:update
title Job Automation - updating
where mvn >nul 2>&1
if errorlevel 1 goto no_maven
where node >nul 2>&1
if errorlevel 1 goto no_node
echo [1/4] Stopping the services and the screen (the database keeps running)
powershell -NoProfile -ExecutionPolicy Bypass -File scripts\stop-services.ps1
powershell -NoProfile -Command "Get-NetTCPConnection -LocalPort 4200 -State Listen -ErrorAction SilentlyContinue | ForEach-Object { Stop-Process -Id $_.OwningProcess -Force }"
timeout /t 3 /nobreak >nul
echo [2/4] Building the services (2 to 5 minutes, no output while it works)
call mvn -q install -DskipTests
if errorlevel 1 goto build_failed
echo [3/4] Building the screen (about 1 minute)
if exist "frontend\node_modules" goto npm_ready
call npm install --prefix frontend
if errorlevel 1 goto ui_failed
:npm_ready
call npm run build --prefix frontend
if errorlevel 1 goto ui_failed
echo [4/4] Starting
call "%~dp0Start-JobAutomation.bat"
goto done

:status
powershell -NoProfile -ExecutionPolicy Bypass -File scripts\status.ps1
goto done

:no_maven
echo Maven was not found. Install Maven 3.9+ and try again.
goto failed
:no_node
echo Node.js was not found. Install it from nodejs.org and try again.
goto failed
:build_failed
echo.
echo Building the services failed. Scroll up for the error and send it to Claude.
goto failed
:ui_failed
echo.
echo Building the screen failed. Scroll up for the error and send it to Claude.
goto failed

:failed
if defined JA_MENU pause
exit /b 1

:done
if defined JA_MENU pause
exit /b 0
