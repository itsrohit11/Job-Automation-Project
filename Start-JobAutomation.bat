@echo off
setlocal
cd /d "%~dp0"
title Job Automation - starting

where node >nul 2>&1
if errorlevel 1 ( echo Node.js was not found. Install it from nodejs.org and try again. & pause & exit /b 1 )
where mvn >nul 2>&1
if errorlevel 1 ( echo Maven was not found. Install Maven 3.9+ and try again. & pause & exit /b 1 )
where java >nul 2>&1
if errorlevel 1 ( echo Java 21 was not found. Install JDK 21 and try again. & pause & exit /b 1 )

echo [1/6] Docker Desktop
docker info >nul 2>&1
if not errorlevel 1 goto docker_ok
echo       Starting Docker Desktop, this can take a few minutes...
start "" "%ProgramFiles%\Docker\Docker\Docker Desktop.exe"
set /a tries=0
:wait_docker
timeout /t 5 /nobreak >nul
docker info >nul 2>&1
if not errorlevel 1 goto docker_ok
set /a tries+=1
if %tries% lss 48 goto wait_docker
echo Docker did not start. Open Docker Desktop yourself, wait for "Engine running", then run this file again.
pause
exit /b 1
:docker_ok

echo [2/6] Secrets
if exist ".env" goto env_ok
call node scripts\generate-secrets.mjs
echo.
echo NOTE THE ADMIN PASSWORD ABOVE. It is shown only once.
pause
:env_ok

echo [3/6] Build (first time only, a few minutes)
if exist "services\ai-analysis-service\target\*.jar" goto build_ok
call mvn -q install -DskipTests
if errorlevel 1 ( echo Build failed. Scroll up for the error. & pause & exit /b 1 )
:build_ok

echo [4/6] Database and message broker
powershell -NoProfile -ExecutionPolicy Bypass -File scripts\start-infra.ps1
if errorlevel 1 ( echo Infrastructure failed to start. & pause & exit /b 1 )
docker start -a ja-rabbitmq-init >nul 2>&1

echo [5/6] Services (each opens in its own window, about 1-2 minutes)
powershell -NoProfile -ExecutionPolicy Bypass -File scripts\start-services.ps1 -SkipSkeleton
if errorlevel 1 ( echo Services failed to start. See the logs folder. & pause & exit /b 1 )

echo [6/6] Screen
if exist "frontend\dist\job-automation-ui\browser\index.html" goto ui_built
if exist "frontend\node_modules" goto npm_ok
call npm install --prefix frontend
if errorlevel 1 ( echo npm install failed. & pause & exit /b 1 )
:npm_ok
call npm run build --prefix frontend
if errorlevel 1 ( echo Building the screen failed. Scroll up for the error. & pause & exit /b 1 )
:ui_built
start "Job Automation UI" /min node scripts\serve-ui.mjs
set /a tries=0
:wait_ui
timeout /t 2 /nobreak >nul
curl -s -o nul http://localhost:4200
if not errorlevel 1 goto ui_ok
set /a tries+=1
if %tries% lss 30 goto wait_ui
echo The screen did not start. Open a window and run:  node scripts\serve-ui.mjs
pause
exit /b 1
:ui_ok
start "" http://localhost:4200
echo.
echo Job Automation is running at http://localhost:4200
echo Sign in as admin with the password from .env (APP_ADMIN_PASSWORD).
echo Use Stop-JobAutomation.bat to shut everything down.
timeout /t 10 >nul
