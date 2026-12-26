# AI 服务端接口测试与诊断平台（最小可跑骨架）

> 仓库：<https://github.com/WQX20/APItest-Platform>（独立的 API 测试平台仓库；被测的核磁项目在 <https://github.com/WQX20/AI-course>）。

面向「自己有权限测试的后端服务」，读取 OpenAPI 契约 → 执行用例 → 输出确定性报告。
当前骨架的目标很窄：**读契约 + 跑一轮 P0 用例 + 出报告**，验证"契约能驱动测试"这条链路。

被测对象：`../DaChuang_2025_AI_Course-main`（AI 核磁共振波谱教学平台后端，测试实例 `http://localhost:3101`）。

## 组成

| 组件 | 职责 |
| --- | --- |
| `openapi/OpenApiLoader` | 解析 OpenAPI 3.x，抽出 method / path / summary / `x-test-tier` / `x-test-mutating` |
| `casefile/CaseLoader` | 读取用例 YAML（`cases/p0-smoke.yaml`） |
| `runner/HttpExecutor` | 发 HTTP 请求：连接超时 3s、读取超时 10s、响应截断上限 20 万字符 |
| `runner/JsonAssertions` | 确定性断言：状态码 + JSON 字段（equals / exists / contains） |
| `runner/SuiteRunner` | 跑套件、汇总 `RunReport`（PASS / FAIL / SKIP） |
| `web/PlatformController` | REST：`GET /api/operations?tier=P0`、`POST /api/runs/p0` |

契约副本：`src/main/resources/api-specs/nmr-platform-openapi.yaml`（来自核磁项目 `docs/openapi.yaml`，commit `625b3d9`）。

## 一键脚本（Windows .bat）

先确保被测测试实例在 `http://localhost:3101` 跑着（`GET /health` 返回 200），然后直接双击运行：

| 脚本 | 作用 |
| --- | --- |
| `run-p0.bat` | **最常用**：探活 3101 → 没 jar 先构建 → 跑一轮 P0 套件 → 打印报告 → 按结果退出 0/1 |
| `build.bat` | `mvn package`（跳过测试） |
| `test-unit.bat` | `mvn test`（断言引擎单测，不联网） |
| `run-server.bat` | 常驻 REST 模式（`--platform.run-on-startup=false --server.port=8099`） |

`run-p0.bat` 支持追加参数，例如指向别的地址：`run-p0.bat --platform.base-url=http://localhost:3101`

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
| `platform.cases-path` | 用例文件 | `classpath:cases/p0-smoke.yaml` |
| `platform.run-on-startup` | 启动即跑一轮并退出 | `true` |
| `platform.request-timeout-seconds` | 单请求读取超时 | `10` |
| `platform.max-response-chars` | 响应保留上限 | `200000` |

## 用例 YAML 写法

```yaml
cases:
  - name: QUIZ-01 专题分页 total=31
    method: GET
    path: /api/quizzes/database/topic/pulse-water-suppression/questions?page=1&limit=5
    auth: student          # none（默认）/ student（运行器自动注册并登录）
    expectStatus: 200
    assertions:
      - path: pagination.total
        expected: 31
      - path: questions.length
        expected: 5
```

- 路径与请求体支持 `{{unique}}` 占位符（每次运行替换成唯一后缀，避免重复注册）。
- 断言字段：`expected`（值相等，数字/字符串/布尔按类型比较）、`exists`、`contains`，可同时出现。
- 数组用 `.length` 或 `[i]`：`items.length`、`questions[0].id`。

## 当前的边界（刻意不做）

- 不调用任何大模型、不做 MCP、不做 UI；用例由 YAML 维护，尚未做"模型生成草稿 + 人工审核"。
- `auth` 只支持 `none` / `student`，教师账号用例未接（下一步用环境变量注入教师凭据）。
- 只跑固定用例，尚未从 OpenAPI 的参数约束（minLength / enum）自动派生边界用例。

## 下一步

1. 教师凭据注入（`NMR_TEACHER_USERNAME` / `NMR_TEACHER_PASSWORD`）+ teacher 用例。
2. 从 OpenAPI 自动派生边界用例草稿（`chapterId=9`、`message` 超长等）并产出待审核清单。
3. 执行结果落库（MySQL）+ 按套件查询报告 API。
4. 之后再考虑 MCP 工具（查询接口 / 生成草稿 / 跑套件 / 查报告）。
