@echo off
chcp 65001 >nul
cd /d "%~dp0"
echo [INFO] mvn package (skip tests) ...
call mvn -B -DskipTests package %*
if errorlevel 1 (
  echo [FAIL] build failed
  pause
  exit /b 1
)
echo [OK] built: target\ai-api-test-platform-0.1.0-SNAPSHOT.jar
pause
exit /b 0
