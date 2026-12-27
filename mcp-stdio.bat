@echo off
chcp 65001 >nul
cd /d "%~dp0"

rem MCP stdio 模式：stdin/stdout 传 JSON-RPC（一行一条），日志走 stderr。
rem 由 MCP 客户端（如 Claude Desktop / Cursor）以 command + args 方式拉起：
rem   command: java
rem   args: -jar target\ai-api-test-platform-0.1.0-SNAPSHOT.jar --platform.run-on-startup=false --platform.mcp-stdio=true --spring.main.web-application-type=none
if not exist "target\ai-api-test-platform-0.1.0-SNAPSHOT.jar" (
  echo [INFO] jar not found, running mvn package ... 1>&2
  call mvn -B -q -DskipTests package 1>&2
  if errorlevel 1 (
    echo [FAIL] build failed 1>&2
    exit /b 1
  )
)

java -jar target\ai-api-test-platform-0.1.0-SNAPSHOT.jar --platform.run-on-startup=false --platform.mcp-stdio=true --spring.main.web-application-type=none %*
