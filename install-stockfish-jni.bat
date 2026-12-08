@echo off
setlocal
cd /d "%~dp0"
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0install-stockfish-jni.ps1" %*
exit /b %ERRORLEVEL%