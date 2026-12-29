# 术语表（白话版）

> 规则 R2：任何术语第一次出现都要有一句大白话。这里持续补。
> 用法：面试前把这张表从上往下自问一遍，能用自己的话说出来才算过。
> 最后更新：2026-12-29

## 一、测试到底在做什么（先用餐厅类比）

| 词 | 大白话 | 在本项目哪里 |
|---|---|---|
| 接口 API | 菜单上的一道菜：你报「URL + 方法」，后端回你一个结果 | 契约里的 39 个 operation |
| 契约 OpenAPI | 官方菜单：每道菜要什么参数、端上来长什么样。后端自己发布的说明书 | `resources/api-specs/nmr-platform-openapi.yaml` |
| 用例 case | 一张点菜单：我发什么请求、期望端回什么 | `resources/cases/p0-smoke.yaml` |
| 断言 assertion | 端上来的必须符合这条，不符合就判错——不靠人眼看 | `runner/JsonAssertions` |
| 探活 health check | 先问一句「店开没开」（`GET /health`）；没开就别点了，免得一堆假失败 | `SuiteRunner.probeEnvironment()` |
| 套件 suite | 一叠点菜单（P0 = 只读冒烟；P1 = 会写库） | YAML 顶层 `suite:` |
| P0 / P1 / P2 | 用例的优先级分级：P0 最核心且只读；P1 会写数据；P2 边缘 | `x-test-tier` |
| 覆盖率 | 菜单 39 道菜，我实际点过几道 = 36 | `coverage/CoverageAnalyzer` |
| 边界用例 | 贴着规矩边缘点菜：超长、超小、不在枚举里的取值，最容易让厨房出 bug | `draft/BoundaryDraftDeriver` |
| 正向 / 负向用例 | 正常点一次看结果对不对 / 故意点错看它会不会拒绝 | 11 条 4xx 断言 |
| SKIP | 前置条件不满足（比如没配教师账号），跳过这一条，不算失败 | `CaseResult.status` |
| 假失败 / 假通过 | 环境挂了却报用例失败 / 用例其实没验到东西却显示通过——测试的两大敌人 | `ENV_UNAVAILABLE` 分支 |
| 幂等 | 同一个请求重复发很多次，结果一样、不会重复写数据 | 目前未做（阶段 4） |

## 二、HTTP 与协议层

| 词 | 大白话 | 在本项目哪里 |
|---|---|---|
| GET / POST | GET 取数据；POST 提交、创建、改数据 | 用例里的 `method` |
| 状态码 | 200 成功；400 参数错；401 没登录；403 没权限；404 无此资源；429 刷太快被限流；503 服务不可用 | `expectStatus` |
| Header 头 | 跟着请求走的元信息，比如 `Authorization: Bearer xxx` | `expectHeaders` |
| Bearer token | 最常见的「我登录过了」的凭证，塞在 Authorization 头里 | 用例 `auth:` |
| 自实现 HMAC-SHA256 token | 被测服务的 token 不是标准 JWT：`base64(payload).base64(签名)`，**没有 header 段**，所以不能当 JWT 解析 | `NMR_TARGET.md` |
| multipart/form-data | 上传文件时 body 的格式 | `casefile/MultipartFile` |
| JSON Path | 在返回的 JSON 里定位一个字段，如 `questions[0].id`、`pagination.total` | 断言与 `extract` |
| 模板变量 `{{var}}` | 用例里的占位符，运行时被替换成真值 | `runner/TemplateVars` |
| 链式用例 | 上一步的返回值（如 `sessionId`）给下一步用 | `extract` + `{{sessionId}}` |
| 越权（IDOR / 水平越权） | 用 A 的登录身份去读 B 的数据 | **未测，阶段 3** |
| 垂直越权 | 用学生身份去干老师才能干的事 | **未测，阶段 3** |

## 三、MCP 与 LLM

| 词 | 大白话 | 在本项目哪里 |
|---|---|---|
| LLM / 大模型 | 能理解自然语言并输出内容的模型，本身不会执行任何动作 | 本项目目前 0 行 LLM 代码 |
| Prompt | 你喂给模型的输入：指令 + 上下文 + 例子 | 阶段 2 |
| Function Calling（工具调用） | 模型不直接给答案，而是输出「我要调工具 X，参数是 Y」；程序真的去调，再把结果发回模型继续想 | `McpStdioServer` 的 `tools/call` |
| MCP（Model Context Protocol） | 一套开放协议，让「模型能用的工具」和「模型客户端（Cursor/Claude）」用标准方式对接。stdio 模式 = 客户端把你的程序当子进程拉起来，用 stdin/stdout 收发一行行 JSON | `mcp/McpStdioServer.java` |
| JSON-RPC 2.0 | 「用 JSON 说明：调哪个方法、带什么参数、我要结果」的格式 | `handleLine()` |
| initialize / tools/list / tools/call | MCP 的三个动作：握手、列工具、调工具 | 同上 |
| JSON Schema | 描述「这个工具要什么参数」的结构化写法（type / description / required） | `toolsList()` |
| stdio 不能混日志 | stdout 是协议通道，多打一行日志客户端就解析失败——**日志必须走 stderr** | `McpStdioServer.run()` 注释 |
| ReAct | 模型的循环：想(Thought) → 决定调工具(Action) → 看结果(Observation) → 再想，直到能下结论 | **未做，阶段 2** |
| RAG（检索增强） | 先在你的资料里搜出相关的几段，再把它们塞进 prompt 让模型回答，而不是把所有东西都塞进去 | **未做，阶段 2** |
| Agent | 能自己决定下一步做什么的程序 = 模型 + 工具 + 循环 | 阶段 2 |

## 四、工程与部署

| 词 | 大白话 | 在本项目哪里 |
|---|---|---|
| Spring Boot | 把 Java Web 服务「一个 main 启动」的框架 | `AiApiTestPlatformApplication` |
| @RestController | 在 Spring 里声明「这个类对外接 HTTP 请求」 | `web/PlatformController` |
| 依赖注入 | 对象不由自己 `new`，由框架建好递进来，方便替换与测试 | 各 `*Configuration` |
| 配置外置 / 环境变量 | 密码、数据库地址不写进代码，用环境变量注入，**不进 Git** | `PlatformProperties` |
| 单元测试 / 集成测试 | 只测一个类（不联网）/ 把几个真实部件连起来测 | 26 个 `@Test` |
| Maven / JAR | Java 的构建工具 / 打包产物，`mvn package` 出可运行的 jar | `pom.xml`、`target/*.jar` |
| 镜像 image | 「程序 + 它的运行环境」打成一个只读包；`docker build` 的产物 | `docker build -t ai-api-test-platform:local .` |
| 容器 container | 镜像跑起来的一个实例 | `docker compose up` 起的 `app` / `mysql` |
| Dockerfile（多阶段构建） | 一个文件分两段：构建段用 Maven 编译，运行段只留 JRE（镜像更小、非 root 运行） | `Dockerfile` |
| docker compose | 一条命令把「应用 + 数据库」一起拉起；mysql 健康检查通过后 app 才启动 | `docker-compose.yml`（`healthcheck` + `depends_on: condition: service_healthy`） |
| CI（GitHub Actions） | 每次 push 在云端 Linux 跑测试、构建镜像；**CI 跑过不等于你本机跑过** | `.github/workflows/ci.yml`（mvn test / docker build / compose smoke） |
| WSL2 | Windows 自带的 Linux 子系统；Docker Desktop 的 Linux 引擎跑在它里面 | 装法：管理员终端 `wsl --install` |
| registry mirror（镜像源） | 从 `docker.io` 拉镜像时先问的中转站；国内直连 Docker Hub 会超时 | `~/.docker/daemon.json` 的 `registry-mirrors` |
| 落库 / JdbcTemplate | 把执行结果写进 MySQL，方便回头看历史 | `report/JdbcReportStore` |
| 设计模式：Strategy | 同一个接口，换个实现就换策略（这里 `ReportStore` 有内存版 / MySQL 版） | `report/ReportStore` |
