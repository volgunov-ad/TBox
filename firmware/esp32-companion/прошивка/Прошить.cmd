@echo off
cd /d "%~dp0"
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0Прошить.ps1" %*
echo.
pause
exit /b %ERRORLEVEL%
