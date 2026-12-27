@echo off
setlocal
powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0start-neosign-live.ps1"
exit /b %ERRORLEVEL%
