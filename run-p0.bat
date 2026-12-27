@echo off
chcp 65001 >nul
cd /d "%~dp0"

rem 1) probe the target first, fail fast instead of producing fake failures
powershell -NoProfile -Command "try { Invoke-RestMethod -Uri 'http://localhost:3101/health' -TimeoutSec 3 | Out-Null; exit 0 } catch { exit 1 }"
if errorlevel 1 (
  echo [ERROR] target service is not running on http://localhost:3101
  echo         start it: in the NMR project server dir, load .env.test.local then: node index.js
  echo         see: NMR project README, section "as a service under test"
  pause
  exit /b 2
)

rem 2) build the jar if missing
if not exist "target\ai-api-test-platform-0.1.0-SNAPSHOT.jar" (
  echo [INFO] jar not found, running mvn package ...
  call mvn -B -q -DskipTests package
  if errorlevel 1 (
    echo [FAIL] build failed, see maven output above
    pause
    exit /b 1
  )
)

rem 3) run one P0 suite (extra args are forwarded, e.g. --platform.base-url=http://localhost:3101)
echo [INFO] running P0 suite ...
java -jar target\ai-api-test-platform-0.1.0-SNAPSHOT.jar %*
set "CODE=%ERRORLEVEL%"
echo.
if "%CODE%"=="0" (echo [OK] all passed) else if "%CODE%"=="2" (echo [WARN] target environment unavailable, no case was executed, exit=2) else (echo [FAIL] there are failures, exit=%CODE%)
pause
exit /b %CODE%
