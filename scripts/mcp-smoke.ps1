<#
  MCP stdio 真实通道冒烟：以客户端身份拉起 jar（MCP stdio 模式），按 JSON-RPC 顺序发送
  initialize → notifications/initialized → run_suite → list_runs → get_run。
  服务端会把每次请求追加进 logs/mcp-calls.log（时间 | 方法 | 工具与参数 | 耗时 | isError）。

  用法（在仓库根目录）：
    powershell -NoProfile -File scripts\mcp-smoke.ps1
    powershell -NoProfile -File scripts\mcp-smoke.ps1 -Suite p0
    powershell -NoProfile -File scripts\mcp-smoke.ps1 -RunId <已有 runId>   # 跳过 run_suite，只查
#>
param(
  [string]$Jar = "target\ai-api-test-platform-0.1.0-SNAPSHOT.jar",
  [string]$Suite = "p0",
  [string]$RunId = ""
)

$ErrorActionPreference = 'Stop'
Set-Location (Split-Path -Parent $PSScriptRoot)

if (-not (Test-Path $Jar)) {
  throw "找不到 jar: $Jar（先执行 mvn -q -DskipTests package）"
}

$psi = New-Object System.Diagnostics.ProcessStartInfo
$psi.FileName = 'java'
$psi.Arguments = "-jar `"$Jar`" --platform.run-on-startup=false --platform.mcp-stdio=true --spring.main.web-application-type=none"
$psi.WorkingDirectory = (Get-Location).Path
$psi.UseShellExecute = $false
$psi.RedirectStandardInput = $true
$psi.RedirectStandardOutput = $true
$psi.RedirectStandardError = $true
$psi.StandardOutputEncoding = [System.Text.Encoding]::UTF8
$psi.StandardErrorEncoding = [System.Text.Encoding]::UTF8

$proc = [System.Diagnostics.Process]::Start($psi)

function Send-Rpc([string]$line) {
  $proc.StandardInput.WriteLine($line)
  $proc.StandardInput.Flush()
  $response = $proc.StandardOutput.ReadLine()
  if ($null -eq $response) { throw '服务端在返回响应前关闭了 stdout' }
  return $response
}

function Invoke-Tool([int]$id, [string]$name, [hashtable]$arguments) {
  $argumentsJson = '{}'
  if ($arguments -and $arguments.Count -gt 0) { $argumentsJson = ($arguments | ConvertTo-Json -Compress) }
  $request = '{"jsonrpc":"2.0","id":' + $id + ',"method":"tools/call","params":{"name":"' + $name + '","arguments":' + $argumentsJson + '}}'
  $response = Send-Rpc $request
  $parsed = $response | ConvertFrom-Json
  if ($parsed.error) {
    throw ("tools/call " + $name + " 返回 JSON-RPC 错误: " + $parsed.error.message)
  }
  Write-Host ("--- tools/call " + $name + " " + $argumentsJson + " (isError=" + $parsed.result.isError + ") ---")
  return $parsed.result.content[0].text
}

# 1) 握手
Write-Host '=== initialize ==='
Write-Host (Send-Rpc '{"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"2024-11-05","capabilities":{},"clientInfo":{"name":"mcp-smoke","version":"0.1.0"}}}')
$proc.StandardInput.WriteLine('{"jsonrpc":"2.0","method":"notifications/initialized"}')
$proc.StandardInput.Flush()

# 2) run_suite（-RunId 已给则跳过）
if (-not $RunId) {
  $suiteText = Invoke-Tool 2 'run_suite' @{ suite = $Suite }
  Write-Host $suiteText
  $RunId = ($suiteText | ConvertFrom-Json).runId
  if (-not $RunId) { throw 'run_suite 没有返回 runId' }
}

# 3) list_runs
$listText = Invoke-Tool 3 'list_runs' @{ limit = 5 }
Write-Host $listText

# 4) get_run
$runText = Invoke-Tool 4 'get_run' @{ runId = $RunId }
if ($runText.Length -gt 1200) {
  Write-Host ($runText.Substring(0, 1200) + ' ...')
} else {
  Write-Host $runText
}

$proc.StandardInput.Close()
if (-not $proc.WaitForExit(20000)) { $proc.Kill() }
$stderr = $proc.StandardError.ReadToEnd()
$stderr | Select-String -Pattern '\[mcp\]' | ForEach-Object { Write-Host $_.Line }
Write-Host ('=== runId=' + $RunId + ' 退出码=' + $proc.ExitCode + ' ===')
