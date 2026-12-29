# AI 服务端接口测试与诊断平台

> 仓库：<https://github.com/WQX20/APItest-Platform>（独立的 API 测试平台仓库；被测的核磁项目在 <https://github.com/WQX20/AI-course>）。
>
> 协作与计划：`AGENTS.md`（AI 协作约定）· `docs/PROJECT.md`（项目说明与边界）· `docs/PLAN.md`（7 天周期计划）· `docs/GLOSSARY.md`（术语）

面向「自己有权限测试的后端服务」，读取 OpenAPI 契约 → 执行用例 → 输出确定性报告。
当前能力：**读契约 → 跑 P0/P1 套件（链式变量、multipart 上传、teacher/student 登录）→ 结果落库并可查询 → 覆盖率与缺口 → 边界用例草稿 → MCP stdio 工具**。

被测对象：`../DaChuang_2025_AI_Course-main`（AI 核磁共振波谱教学平台后端，测试实例 `http://localhost:3101`）。

## 快速开始（5 分钟）

**你用这个平台，要提供四样东西，拿回一份确定性报告**（被测服务可以就在你机器上，也可以在内网/服务器上——平台是客户端，不需要把被测服务搬过来）：

| 你要给 | 怎么给 | 仓库自带的核磁示例 |
|---|---|---|
| 被测服务地址 | `--platform.base-url=http://<地址>:<端口>` | `http://localhost:3101`（本地测试实例，起法见 `NMR_TARGET.md`） |
| OpenAPI 3.x 契约 | `--platform.open-api-path=...` | `classpath:api-specs/nmr-platform-openapi.yaml`（39 个 operation） |
| 用例（YAML） | `--platform.cases-paths=a.yaml,b.yaml` | `classpath:cases/p0-smoke.yaml,classpath:cases/p1-write.yaml` |
| 凭据（可选） | 环境变量 | `NMR_TEACHER_USERNAME` / `NMR_TEACHER_PASSWORD`（不设则 teacher 用例 SKIP，不判 FAIL） |

被测服务连不上时，整轮会标 `ENV_UNAVAILABLE` 并以退出码 2 结束（探活先行，不制造假失败）。

### 方式 A：Docker（一条命令，不用自己装 Java / Maven / MySQL）

前提：本机有 Docker（Windows 装 Docker Desktop；国内网络先配 registry mirror，见 `docs/postmortem-docker-hub-mirror.md`）。

```powershell
git clone https://github.com/WQX20/APItest-Platform.git
cd APItest-Platform
docker compose up --build
```

- `mysql`：结果库，首次启动自动建表 `suite_runs` / `case_results`；
- `app`：多阶段构建镜像（Maven 打 jar → JRE 17，非 root），启动即跑一轮 P0 套件，报告打在 `docker compose up` 日志里；
  退出码 0 全通过 / 1 有用例失败 / 2 环境不可用；
- 换被测服务：`TARGET_BASE_URL=http://host.docker.internal:3101 docker compose up --build`；
- 换契约 / 用例：在 `docker-compose.yml` 的 `app.command` 里追加
  `--platform.open-api-path=...`、`--platform.cases-paths=a.yaml,b.yaml`；
- 教师凭据：先在宿主 shell 设 `NMR_TEACHER_USERNAME` / `NMR_TEACHER_PASSWORD`（compose 透传）。

### 方式 B：本地 Maven（自备 JDK 17 + Maven）

```powershell
mvn -q test                                                  # 26 个离线单测（不联网、不需要被测服务）
mvn -q -DskipTests package
java -jar target\ai-api-test-platform-0.1.0-SNAPSHOT.jar --platform.base-url=http://<你的服务地址>
```

### 方式 C：当 MCP 工具用（Cline / Claude Desktop 调用），先自测通道

```powershell
powershell -NoProfile -File scripts\mcp-smoke.ps1
```

以 MCP 客户端身份拉起 jar，依次发 `initialize` → `run_suite p0` → `list_runs` → `get_run`，
最后打印服务端审计日志 `logs/mcp-calls.log` 的路径。预期结尾 `=== runId=<id> 退出码=0 ===`；
`run_suite` 摘要 `total=38 passed=32 failed=0 skipped=6`（未配教师凭据时）。客户端配置见「MCP stdio 工具」一节。

## 组成

| 组件 | 职责 |
| --- | --- |
| `openapi/OpenApiLoader` | 解析 OpenAPI 3.x，抽出 method / path / summary / `x-test-tier` / `x-test-mutating` |
| `casefile/CaseLoader` | 读取用例 YAML（`cases/p0-smoke.yaml`、`cases/p1-write.yaml`），按文件顶层 `suite:` 归属套件 |
| `runner/HttpExecutor` | 发 HTTP 请求：JSON / `multipart/form-data`，连接超时 3s、读取超时 10s、响应截断上限 20 万字符 |
| `runner/JsonAssertions` | 确定性断言：状态码 + JSON 字段（equals / exists / contains） |
| `runner/TemplateVars` | 渲染用例里的 `{{unique}}` / `{{var}}`，判定未就绪变量 |
| `runner/SuiteRunner` | 前置探活 → 按套件顺序执行用例（链式变量 / student·teacher 登录 / 响应头断言）→ 汇总 `RunReport` |
| `coverage/CoverageAnalyzer` | 把用例匹配到契约接口模板，统计各 tier 覆盖率与缺口 |
| `report/JdbcReportStore` / `InMemoryReportStore` | 执行结果落库（MySQL，自动建表）或内存（最近 N 次） |
| `draft/BoundaryDraftDeriver` | 从 OpenAPI 约束派生边界用例草稿 + 待审核清单 |
| `mcp/McpStdioServer` | MCP stdio 服务端（6 个确定性工具） |
| `web/PlatformController` | REST：接口清单 / 覆盖率 / 跑套件 / 执行历史 / 边界草稿 |

契约副本：`src/main/resources/api-specs/nmr-platform-openapi.yaml`（来自核磁项目 `docs/openapi.yaml`，commit `625b3d9`）。

## 一键脚本（Windows .bat）

先确保被测测试实例在 `http://localhost:3101` 跑着（`GET /health` 返回 200），然后直接双击运行：

| 脚本 | 作用 |
| --- | --- |
| `run-p0.bat` | **最常用**：探活 3101 → 没 jar 先构建 → 跑一轮 P0 套件（只读/无破坏）→ 打印报告 → 按结果退出 0（全通过）/ 1（有用例失败）/ 2（环境不可用，未跑用例） |
| `run-p1.bat` | 跑一轮 P1 写路径套件（会写测试库与 `uploads/_test`，跑完按提示清理） |
| `build.bat` | `mvn package`（跳过测试） |
| `test-unit.bat` | `mvn test`（26 个离线单测，不联网） |
| `run-server.bat` | 常驻 REST 模式（`--platform.run-on-startup=false --server.port=8099`） |
| `mcp-stdio.bat` | MCP stdio 模式（给 MCP 客户端当子进程拉起，日志走 stderr） |

`run-p0.bat` / `run-p1.bat` 支持追加参数，例如指向别的地址：`run-p0.bat --platform.base-url=http://localhost:3101`

P1 跑完记得清理测试数据（只对测试库）：`mysql -u root -p < scripts\cleanup-test-db.sql`，并删除核磁项目 `server\uploads\_test`。

## 运行

前提：被测测试实例已在 `http://localhost:3101` 跑起来（`GET /health` 返回 200）。

```powershell
cd D:\ai-api-test-platform
mvn -q test                        # 先跑断言引擎单测（不联网）
mvn -q spring-boot:run             # 启动即跑一轮 P0 套件，然后按结果退出（退出码 0/1）
```

其他方式：

```powershell
mvn -q -DskipTests package
java -jar target/ai-api-test-platform-0.1.0-SNAPSHOT.jar --platform.base-url=http://localhost:3101

# 常驻 + REST 触发（不自动跑）
mvn -q spring-boot:run -Dspring-boot.run.arguments="--platform.run-on-startup=false"
# 然后： POST http://localhost:8080/api/runs/p0 ；GET http://localhost:8080/api/operations?tier=P0
```

## 配置（`src/main/resources/application.yml`）

| 键 | 说明 | 默认 |
| --- | --- | --- |
| `platform.base-url` | 被测服务地址 | `http://localhost:3101` |
| `platform.open-api-path` | 契约位置，支持 `classpath:` 或磁盘路径 | `classpath:api-specs/nmr-platform-openapi.yaml` |
| `platform.cases-path` | 用例文件（单文件兼容项，仅在 `cases-paths` 为空时生效） | `classpath:cases/p0-smoke.yaml` |
| `platform.cases-paths` | 用例文件列表；每个 YAML 顶层 `suite:` 决定归属套件（缺省 `p0`） | `p0-smoke.yaml`、`p1-write.yaml` |
| `platform.case-suite` | CLI 默认跑的套件 | `p0` |
| `platform.run-on-startup` | 启动即跑一轮并退出 | `true` |
| `platform.mcp-stdio` | 以 MCP stdio 模式运行（stdin/stdout 传 JSON-RPC） | `false` |
| `platform.request-timeout-seconds` | 单请求读取超时 | `10` |
| `platform.max-response-chars` | 响应保留上限 | `200000` |
| `platform.health-check-on-run` | 跑套件前先探活 `GET /health`（200 + `status=OK` + `database=connected`），不通过则整轮标 `ENV_UNAVAILABLE` | `true` |
| `platform.teacher-username` | 教师账号用户名，只从环境变量 `NMR_TEACHER_USERNAME` 注入 | 空（teacher 用例 SKIP） |
| `platform.teacher-password` | 教师账号密码，只从环境变量 `NMR_TEACHER_PASSWORD` 注入，**不要写进仓库** | 空 |
| `platform.report-store.jdbc-url` | 执行结果落库的 JDBC URL（环境变量 `PLATFORM_DB_URL`）；为空 → 内存存储 | 空 |
| `platform.report-store.username` / `.password` | 结果库凭据（`PLATFORM_DB_USERNAME` / `PLATFORM_DB_PASSWORD`） | 空 |
| `platform.report-store.in-memory-max-runs` | 内存存储保留最近几次执行 | `50` |

跑完整 P0（含 teacher 用例）前先设置教师凭据：

```powershell
$env:NMR_TEACHER_USERNAME = 'teacher'
$env:NMR_TEACHER_PASSWORD = '测试实例的教师密码（至少 12 位，不要带尖括号）'
```

开启结果落库（独立库 `api_test_platform`，首次启动自动建表）：

```powershell
$env:PLATFORM_DB_URL      = 'jdbc:mysql://127.0.0.1:3306/api_test_platform?useUnicode=true&characterEncoding=utf8&serverTimezone=UTC&useSSL=false&allowPublicKeyRetrieval=true'
$env:PLATFORM_DB_USERNAME = 'nmr_app_test'
$env:PLATFORM_DB_PASSWORD = '测试库密码（见核磁项目 server\.env.test.local）'
```

## 用例 YAML 写法

```yaml
cases:
  - name: QUIZ-01 专题分页 total=31
    method: GET
    path: /api/quizzes/database/topic/pulse-water-suppression/questions?page=1&limit=5
    auth: student          # none（默认）/ student（自动注册并登录）/ teacher（用环境变量凭据登录）
    expectStatus: 200
    assertions:
      - path: pagination.total
        expected: 31
      - path: questions.length
        expected: 5

  # 链式用例：把响应里的 sessionId 抽成运行期变量，后面的用例用 {{sessionId}} 引用
  - name: SESSION-01 创建测验会话（count=3）并抽出 sessionId
    method: POST
    path: /api/quizzes/session/create
    body:
      topic: pulse-water-suppression
      count: 3
      timeLimit: 10
    expectStatus: 200
    extract:
      sessionId: sessionId       # 变量名: 响应 JSON 路径
    assertions:
      - path: total
        expected: 3

  - name: SESSION-02 用上一步的 sessionId 读取会话题目
    method: GET
    path: /api/quizzes/session/{{sessionId}}
    expectStatus: 200
    assertions:
      - path: questions.length
        expected: 3
```

- 路径与请求体支持 `{{unique}}` 占位符（每次运行替换成唯一后缀，避免重复注册）。
- `extract` 把响应字段抽成运行期变量，后续用例用 `{{变量名}}` 引用；断言全部通过后才抽取。
  抽不到（节点缺失 / null）只在该条结果里注明，不判 FAIL，依赖它的后续用例记 **SKIP**（例：教师账号下没有作业时 `TCH-04` 会 SKIP）。
- 内置变量：`{{unique}}`；`auth: student` 时还会注入本轮临时学生的 `{{studentUsername}}` / `{{studentPassword}}`（用于改密码类用例）。
- `auth` 三选一：`none`（默认）/ `student`（自动注册并登录）/ `teacher`（用环境变量凭据登录，缺凭据或密码错 → SKIP 并写明原因）。
- `multipart` + `form`：有任一就按 `multipart/form-data` 发送（文件内容为文本，如最小 PDF 的 `%PDF-1.4...`）；请求体走 `body` 时按 JSON 发送。
- `expectHeaders`：断言响应头包含指定子串（下载接口用，如 `Content-Disposition: attachment`）。
- 断言字段：`expected`（值相等，数字/字符串/布尔按类型比较）、`exists`、`contains`，可同时出现。
- 数组用 `.length` 或 `[i]`：`items.length`、`questions[0].id`。

套件用 YAML 顶层 `suite:` 声明（缺省 `p0`）：

```yaml
suite: p1
cases:
  - name: TCH-P1-01 教师创建已发布作业（JSON）
    ...
```

## 覆盖率

`GET /api/coverage`（常驻模式下）把用例的 method + path 匹配到契约里的接口模板，算出缺口（统计覆盖 `cases-paths` 里的全部套件）：

```json
{
  "tier": "P0",
  "summary": { "P0": { "total": 23, "covered": 23 }, "P1": { "total": 13, "covered": 11 }, "P2": { "total": 3, "covered": 2 } },
  "operations": [ { "method": "GET", "path": "/health", "tier": "P0", "covered": true, "caseCount": 1, "caseNames": ["HEALTH-01 ..."] } ]
}
```

匹配规则：去掉查询串后逐段比较，模板段 `{topicId}` 与用例里的 `{{sessionId}}` 都按通配段处理。
`summary` 始终是全部 tier 的汇总，`operations` 受 `?tier=` 过滤。

当前实测：**P0 23/23、P1 11/13、P2 2/3（36/39）**；未覆盖的 3 个是
`GET /api/assignments/{id}/file`、`GET /api/assignments/{id}/submissions/{submissionId}/file`（需要带 Word 附件的作业/提交）
和 `POST /api/companion/ask`（AI 接口，环境未配密钥时只有 503 分支）。

## 执行落库与历史查询

配置了 `PLATFORM_DB_URL` 后，每次执行会写入独立库 `api_test_platform`（首次启动自动建表）：

| 表 | 内容 |
| --- | --- |
| `suite_runs` | runId / 套件 / runStatus / 开始时间 / baseUrl / total·passed·failed·skipped |
| `case_results` | runId + 序号 / 用例名 / 状态 / HTTP 状态码 / 耗时 / detail |

| 端点 | 说明 |
| --- | --- |
| `POST /api/runs/{suite}` | 跑一轮套件并落库，返回 `{id, suite, report}`；`suite` 取 `p0` / `p1` |
| `GET /api/runs?limit=20` | 历史执行列表（时间倒序） |
| `GET /api/runs/{runId}` | 按 runId 取完整报告，不存在返回 404 |
| `GET /api/operations?tier=P0` | 契约接口清单 |
| `GET /api/coverage?tier=P0` | 覆盖率与缺口 |

CLI 跑完也会打印 `runId: xxx  suite: p0`，可用 `GET /api/runs/{runId}` 复查。

## 边界用例草稿（待人工审核）

`GET /api/drafts/boundary?tier=P0`（可选 `includeMutating=true`、`writeTo=路径`）从 OpenAPI 约束派生草稿：

- 规则：`enum-invalid`、`below-minimum`、`above-maximum`、`below-minlength`、`above-maxlength`、`missing-required`；
- 查询参数直接改 URL；请求体先用必填字段拼一个最小合法体，再逐项破坏；
- 默认跳过 `x-test-mutating: true` 的写接口；
- 每条草稿都带 `rule` / `note` / `reviewStatus: pending`，**不是可直接执行的 cases 文件**，人工确认 `expectStatus` 与前置数据后再移入 `cases/*.yaml` 的 `cases` 数组。

示例（P0 实测 20 条）：

```yaml
drafts:
- name: "DRAFT-003 GET /api/teacher/course-resources chapterId=__invalid_enum__ enum-invalid"
  method: "GET"
  path: "/api/teacher/course-resources?chapterId=__invalid_enum__"
  auth: "teacher"
  tier: "P0"
  expectStatus: 400
  rule: "enum-invalid"
  note: "chapterId 允许 [\"1\",\"2\",\"3\",\"4\"]，枚举外取值应为 400"
  reviewStatus: "pending"
```

## MCP stdio 工具

`mcp-stdio.bat`（或 `java -jar target/…jar --platform.run-on-startup=false --platform.mcp-stdio=true --spring.main.web-application-type=none`）
以 stdio 方式提供 6 个确定性工具（日志走 stderr，stdout 只有 JSON-RPC）；每次请求追加一行审计记录到 `logs/mcp-calls.log`（时间 | 方法 | 工具与参数 | 耗时 | isError），启动时会把该文件绝对路径打到 stderr：

| 工具 | 参数 | 作用 |
| --- | --- | --- |
| `list_operations` | `tier?` | 列契约接口 |
| `get_coverage` | `tier?` | 覆盖率与缺口 |
| `run_suite` | `suite?` | 跑一轮套件并落库，返回 runId / 统计 / 未通过用例 |
| `list_runs` | `limit?` | 历史执行列表 |
| `get_run` | `runId` | 一次执行的完整报告 |
| `derive_boundary_drafts` | `tier?`, `includeMutating?` | 边界用例草稿 |

MCP 客户端配置示例（Claude Desktop / Cursor）：

```json
{
  "command": "java",
  "args": ["-jar", "D:\\ai-api-test-platform\\target\\ai-api-test-platform-0.1.0-SNAPSHOT.jar",
           "--platform.run-on-startup=false", "--platform.mcp-stdio=true",
           "--spring.main.web-application-type=none"]
}
```

## 当前的边界（刻意不做）

- 不调用任何大模型、不做 UI；用例由 YAML 维护，草稿生成后仍需人工审核才会变成用例。
- `multipart` 只支持文本内容的文件部件（够用于最小 PDF / docx 签名校验）；二进制下载只断言状态码与响应头，不校验内容字节。
- P1 写路径用例会真实写测试库与 `uploads/_test`，靠 `scripts/cleanup-test-db.sql` 手工清理，没有自动回滚。
- 断言的期望值仍需人工确认（无法自动判断“应该 400 还是 404”）。

## 下一步

1. 补 3 个未覆盖接口：带 Word 附件的作业说明/提交附件下载（`/api/assignments/{id}/file`、`…/submissions/{submissionId}/file`）与 `POST /api/companion/ask` 的确定性分支。
2. 把边界草稿的审核结果回灌成用例（草稿 → 审核后写入 `cases/` + 覆盖率联动）。
3. P1 自动清理（套件结束时执行清理 SQL / 删上传目录）或按 runId 记录“本轮创建的资源”便于按需回滚。
4. 历史执行趋势（同一套件多次运行的对比、失败用例收敛情况）。
