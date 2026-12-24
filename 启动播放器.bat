@echo off
chcp 65001 >nul
title musicdl Player
cd /d "%~dp0"

if not exist ".venv\Scripts\python.exe" (
  echo [ERROR] venv not found: .venv\Scripts\python.exe
  pause
  exit /b 1
)

echo Starting music player, browser will open automatically...
echo (Close this window to stop the server)
echo.

set AUTO_OPEN=1
if "%PORT%"=="" set PORT=5000

".venv\Scripts\python.exe" app.py

echo.
echo Server stopped. Press any key to close.
pause >nul
