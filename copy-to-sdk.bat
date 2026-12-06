@echo off
setlocal
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0copy-to-sdk.ps1" %*
exit /b %ERRORLEVEL%