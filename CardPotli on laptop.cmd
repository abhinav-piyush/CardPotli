@echo off
title CardPotli on laptop
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0tools\run.ps1" laptop %*
echo.
echo Press any key to close this window.
pause >nul
