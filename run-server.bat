@echo off
chcp 65001 >nul
cd /d "%~dp0"

if not exist "target\ai-api-test-platform-0.1.0-SNAPSHOT.jar" (
  echo [INFO] jar not found, running mvn package ...
  call mvn -B -q -DskipTests package
  if errorlevel 1 (
    echo [FAIL] build failed
    pause
    exit /b 1
  )
)

echo [INFO] starting in server mode (Ctrl+C to stop)
echo        GET  http://localhost:8099/api/operations?tier=P0   list operations from the contract
echo        POST http://localhost:8099/api/runs/p0              run one P0 suite
echo.
java -jar target\ai-api-test-platform-0.1.0-SNAPSHOT.jar --platform.run-on-startup=false --server.port=8099 %*
pause
