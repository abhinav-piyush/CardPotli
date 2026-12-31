@echo off
title CardPotli signing key
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0tools\new-key.ps1"
echo.
echo Press any key to close this window.
pause >nul
