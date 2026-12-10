@echo off
title Camera Rental Backend Server
echo ====================================================
echo      CAMERA RENTAL SYSTEM BACKEND SERVER
echo ====================================================

cd /d "%~dp0"

if not exist "bin" mkdir "bin"

echo [1/2] Compiling Java backend...
javac -cp "lib/*" -d bin src/main/java/com/camerarental/server/Main.java
if %ERRORLEVEL% NEQ 0 (
    echo [ERROR] Compilation failed.
    pause
    exit /b %ERRORLEVEL%
)

echo [2/2] Starting server on http://localhost:8080 ...
echo Press Ctrl+C to stop the server at any time.
echo.
java -cp "bin;lib/*" com.camerarental.server.Main
pause
