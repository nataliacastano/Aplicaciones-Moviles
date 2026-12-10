@echo off
cd /d "%~dp0"
node collect-firestore-diagnostics.mjs
pause
