@echo off
chcp 65001 >nul
cd /d "%~dp0"
echo [INFO] mvn test (assertion engine unit tests, offline) ...
call mvn -B test %*
if errorlevel 1 (
  echo [FAIL] unit tests failed
  pause
  exit /b 1
)
echo [OK] unit tests passed
pause
exit /b 0
