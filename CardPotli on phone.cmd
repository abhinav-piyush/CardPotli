@echo off
title CardPotli on phone
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0tools\run.ps1" phone %*
echo.
echo Press any key to close this window.
pause >nul
