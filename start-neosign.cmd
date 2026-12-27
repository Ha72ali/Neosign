@echo off
setlocal
cd /d "%~dp0"

echo Starting NeoSign MySQL...
docker compose --env-file neosign-deployment\.env -f neosign-deployment\docker-compose.yml up -d mysql
if errorlevel 1 (
  echo MySQL could not be started. Make sure Docker Desktop is running.
  pause
  exit /b 1
)

echo Starting NeoSign API...
start "NeoSign API" cmd /k call "%~dp0start-backend.cmd"

echo Starting NeoSign Angular frontend...
start "NeoSign Web" cmd /k "cd /d %~dp0neosign-web && npm.cmd start"

echo.
echo NeoSign services are starting:
echo   Frontend: http://localhost:4200
echo   API:      http://127.0.0.1:8081
echo.
echo Cloudflare Tunnel should point to http://127.0.0.1:8081 or run as its Windows service.
pause
