@echo off
chcp 65001 >nul
cd /d "%~dp0"

rem P1 write-path suite: it REALLY writes nmr_platform_test and server\uploads\_test.
rem Clean up afterwards: mysql -u root -p < scripts\cleanup-test-db.sql + delete uploads\_test
if "%NMR_TEACHER_PASSWORD%"=="" (
  echo [WARN] NMR_TEACHER_PASSWORD is not set: teacher cases will be SKIP
  echo        set it first:  $env:NMR_TEACHER_PASSWORD = 'your test teacher password'
)

rem 1) probe the target first, fail fast instead of producing fake failures
powershell -NoProfile -Command "try { Invoke-RestMethod -Uri 'http://localhost:3101/health' -TimeoutSec 3 | Out-Null; exit 0 } catch { exit 1 }"
if errorlevel 1 (
  echo [ERROR] target service is not running on http://localhost:3101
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

rem 3) run one P1 suite (extra args are forwarded)
echo [INFO] running P1 write-path suite ...
java -jar target\ai-api-test-platform-0.1.0-SNAPSHOT.jar --platform.case-suite=p1 %*
set "CODE=%ERRORLEVEL%"
echo.
if "%CODE%"=="0" (echo [OK] all passed) else if "%CODE%"=="2" (echo [WARN] target environment unavailable, no case was executed, exit=2) else (echo [FAIL] there are failures, exit=%CODE%)
echo [INFO] cleanup: mysql -u root -p ^< scripts\cleanup-test-db.sql  and  delete server\uploads\_test
pause
exit /b %CODE%
