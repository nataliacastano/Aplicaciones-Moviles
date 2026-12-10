@echo off
setlocal
cd /d "%~dp0"
title Centro de registro rapido local

where node.exe >nul 2>nul
if errorlevel 1 (
    echo ERROR: No se encontro Node.js. Instala Node.js LTS y vuelve a abrir este archivo.
    echo El centro no ha iniciado.
    pause
    exit /b 1
)

echo Iniciando centro local de demostracion. No se conecta a Firebase de produccion.
echo Esta ventana mostrara el estado de Firebase y cualquier error de arranque.
echo El navegador se abrira cuando el servidor web local este preparado.
echo Para cerrar el entorno, usa stop-center.cmd.
echo.
node.exe start-center.mjs
set "START_EXIT=%ERRORLEVEL%"

if not "%START_EXIT%"=="0" (
    echo.
    echo ERROR: El centro local termino con codigo %START_EXIT%.
    echo Revisa firebase-center.log en esta misma carpeta para ver el detalle.
    if exist firebase-center.log type firebase-center.log
    echo.
    pause
)

exit /b %START_EXIT%
