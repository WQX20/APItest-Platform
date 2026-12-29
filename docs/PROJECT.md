# 项目说明（AI 与人都先读这份）

> 只讲项目本身是什么、为什么、边界在哪、现状如何。个人收益 / 简历不在这里（JD 对照评分见 §7）。
> 最后更新：2026-12-28。

## 1. 一句话

对提供 OpenAPI 3.x 的 HTTP 后端做契约驱动的自动化黑盒测试：读契约 → 发真实请求 → 断言 → 报告与覆盖率 → 通过手写 MCP 服务端把确定的能力交给模型调用。

## 2. 它解决的问题

被测后端（核磁教学平台）有 39 个接口，按身份区分（未登录 / 学生 / 教师），每个接口又有正常与非法输入，且会持续改动。

一类改动不会报错但会改变对外行为：字段改名、分页 total 算法改变、错误分支从 404 变成 200（本项目实测：查询不存在的知识分类返回 200 + 空数组，而不是 404）。不被发现时，代价由调用方承担。

验证这些行为只有两条路：人工发请求（成本以小时计、不可重复、会漏）；或写成程序（一次编写，每次改动后重跑，成本接近零）。自动化测试的价值在「可重复」三个字。

## 3. 主流程，以及每一步为什么必须存在

| # | 步骤 | 存在的理由（不做会怎样） |
|---|---|---|
| 1 | 读契约得到接口全集 | 契约是权威文本，也是覆盖率分母；不做就没有「全集」，漏了谁无从判断 |
| 2 | 读 YAML 用例 | 期望值易变；写进 Java 意味着每改一个期望值都要改代码重编译 |
| 3 | 执行前探活 | 环境挂了 39 条用例全失败且原因相同，人会去修 39 条没问题的用例（假失败） |
| 4 | 真发 HTTP，不 mock 被测 | 要验证的正是真实部署行为：鉴权中间件、序列化、状态码、上传处理 |
| 5 | 断言只做确定性判断（相等 / 存在 / 包含） | 一旦掺入概率判断，失败无法归因 |
| 6 | 变量抽取与传递（extract + `{{var}}`） | 真实流程有状态（注册→登录→建会话→读题）；不做只能测孤立接口 |
| 7 | 上游取不到变量时下游记 SKIP 而不是 FAIL | 下游没有断言被推翻；记 FAIL 会制造一批「实际没问题」的失败 |
| 8 | 汇总报告 + 落库 | 一次执行是瞬时事实；存下来才能比较这次与上次 |
| 9 | 覆盖率与缺口 | 回答「测完了没有」；否则只能靠感觉（当前 36/39，缺 3 个） |
| 10 | 边界用例草稿（reviewStatus: pending） | 非法输入用例会系统性漏；可从契约约束机械派生，但期望状态码不能自动断定，必须人确认 |
| 11 | 三个入口：CLI / REST / MCP | 同一批服务不同入口，不是三份实现 |
| 12 | MCP 服务端 | 模型不能访问后端也不能执行代码；把已实现能力包装成受 Schema 约束的工具 |

## 4. 通用性：四层、判断标准、适用范围

### 四层

| 层 | 内容 | 通用性 | 依据 |
|---|---|---|---|
| L0 传输层 | 能连上、能收到 HTTP 响应 | 完全通用 | TCP / HTTP |
| L1 契约层 | method、path、参数、类型、必填、枚举、范围、长度、响应结构、安全方案 | 通用（前提：契约完整） | OpenAPI 3.x |
| L2 约定层 | 健康检查端点、取 token 端点、错误格式、分页字段 | 半通用：有惯例无强制 | K8s liveness、Spring Actuator、OAuth2 token 端点、RFC 7807 |
| L3 业务层 | 期望值、权限矩阵、流程依赖、数据存在性 | 不通用 | 只能人提供 |

### 判断「通用」的三条标准

1. 这项知识由外部标准定义吗？（HTTP / OpenAPI 定义的可以从文档读；标准定义不了的别假装通用）
2. 不填这一项，系统能不能降级运行？
3. 换项目时，这一项是「用户必须提供的数据」还是「我们替用户假设的结论」？数据可以要，结论不能替。

把 `/health` 改成配置项只是「用户提供数据」——判定标准仍是我们替用户下的结论（status=OK 且 database=connected），所以那不是适用性。

### 契约能给 / 不能给

- 能给：操作全集（本契约 36 个 path / 39 个 operation）；参数位置与类型、必填、枚举、范围、长度；响应结构（166 处 `$ref`）；安全方案（`security` + `securitySchemes.bearerAuth`）；作者写明的响应码集合。
- 不能给：业务期望值（31 道题）；流程前置（先建 session 才能读题）；错误语义（未知分类返回 200 + 空数组）；数据存在性。

### 两种粒度

- **(A) 契约一致性（conformance）**：对每个 operation 自动做——请求符合参数约束、响应符合声明 schema、非法输入被拒绝。零编写，任何 OpenAPI 都能跑。**当前项目还做不到**：`OpenApiLoader` 只解析 method / path / summary / tier / mutating，`ApiOperation` 里没有参数与响应结构。
- **(B) 业务行为**：必须人写用例；平台把契约当输入降低工作量（边界草稿）并统计覆盖（36/39）。

### 适用范围声明

- 输入要求：OpenAPI 3.x 契约 + 可访问 base URL + 凭证（怎么获得由用户负责）+ 期望值（人写）。
- 能保证：契约层检查可自动执行；业务层按用例执行；报告、覆盖率、历史、诊断链路与被测系统无关。
- 做不到：没有契约的系统；非 HTTP 协议；依赖复杂数据准备的业务流程。

### 三档入口（便捷性）

| 档 | 用户要提供 | 得到 | 必填项 |
|---|---|---|---|
| 最快 | base-url + 契约 | L1 自动跑（不用写用例） | 2 |
| 中等 | + 凭证（静态 token / 登录定义） | + 认证负向（无凭证 / 错凭证应 401/403） | 3–4 |
| 深度 | + YAML 用例 | 业务覆盖（当前 36/39 那套） | 更多 |

现状：一个外人要跑起来要 6 步（装 Java / Maven → 起被测服务 → 改 yml → **改 Java** 探活与登录 → 写 YAML 用例 → 配 MCP 客户端）。第 4、5 步大多数人做不到。
目标：没有用例时不能报错，要降级到 L1 自动模式。

### 现状硬编码三处与正确改法

| 位置 | 现在 | 应该 |
|---|---|---|
| 探活 | `SuiteRunner.probeEnvironment()` 写死 `/health` + `status=OK` + `database=connected`（换系统直接 ENV_UNAVAILABLE，一条用例都不跑） | 平台只判 L0 连接；健康断言交给用例 |
| 凭证怎么带 | 写死 `Authorization: Bearer` | 从契约 `security` / `securitySchemes` 推导 |
| 凭证怎么拿 | 写死 `/api/auth/register` + `/api/auth/login` + `token` 字段 | 用户提供（静态 token / env / 自定义登录定义） |

### 常见误解

- 「通用 = 只做 L0/L1，不测 L2/L3」：错。准确说法是——通用性 = 平台内置只依赖标准（L1）；L2/L3 要测，但由用户以数据形式提供（配置或用例）。
- 「必须四层都测才有意义」：不必须。只做 L1 就有意义（回答「实现是否符合自己声明的契约 / 契约漂移」）；只有 L0 没意义。
- 「MCP 只是让 AI 帮我按一下跑测试」：那样确实多余，CLI 就够。MCP 的意义在两个需求：多步跨来源的诊断、让模型基于真实契约生成候选用例。当前 6 个工具还缺三个观察类工具（契约细节、按 operation 反查用例、两次执行差异），所以它还处于「预留」状态。

## 5. MCP 部分

### 薄适配层

- 不含业务判断：只做分发（`initialize` / `tools/list` / `tools/call`）、找已实现方法、取参数、包装结果与错误；
- 无状态：执行状态、历史、变量都在内核与存储里；
- 可删除：删掉它 CLI / REST 照常跑；换传输（stdio ↔ HTTP）不动内核。

6 个工具直接转调已有方法（不做测试逻辑）：

| MCP 工具 | 转调 | REST 对应 |
|---|---|---|
| `list_operations` | `suiteRunner.operations()` | `GET /api/operations` |
| `get_coverage` | `suiteRunner.coverage(tier)` | `GET /api/coverage` |
| `run_suite` | `runService.runSuite(suite)` | `POST /api/runs/{suite}` |
| `list_runs` | `runService.list(limit)` | `GET /api/runs` |
| `get_run` | `runService.find(runId)` | `GET /api/runs/{runId}` |
| `derive_boundary_drafts` | `draftDeriver.derive(tier, includeMutating)` | `GET /api/drafts/boundary` |

唯一实质差异：`run_suite` 只回摘要（runId / 统计 / notPassed），详情再调 `get_run`——这是返回粒度设计，不是重算。

**注意**：stdio 模式下 stdout 是协议通道，任何日志都会让客户端解析失败；`logback-spring.xml` 已把 root appender 指向 `System.err`。启动必须带 `--platform.run-on-startup=false --platform.mcp-stdio=true --spring.main.web-application-type=none`。

### 三种运行模式（同一份产物，开关互斥）

| 模式 | 开关 |
|---|---|
| CLI 跑一轮 | `platform.run-on-startup=true`（默认） |
| REST 常驻 | `run-on-startup=false` |
| MCP stdio | `mcp-stdio=true` + `--spring.main.web-application-type=none` |

### 分发与传输

- stdio：客户端配置里写**启动命令**，服务跑在用户本机；拿到方式 = npm / PyPI（npx / uvx）、Docker 镜像、或下载的 jar（Java 走这条）。
- 远程 Streamable HTTP：配置里写 URL + 鉴权，服务方部署公网；本项目暂不做（无域名 / HTTPS 入口）。
- 运行前提：Java 17（本机 17.0.15）。Cline 配置见 `README.md`「MCP stdio 工具」一节。

### 质量标准（决定好不好用，不是代码量与体积）

1. 工具描述与 JSON Schema 让模型选得对、填得对；
2. 返回是否裁剪（模型上下文有限）；
3. 错误是否可恢复且可读（参数错→换参数；不存在→先列再取；环境不可用→停止并报告）；
4. 凭证与安全；
5. 分发摩擦（一条命令能跑 vs 要装运行时）。

描述 / 裁剪 / 错误这三件是**迭代设计**，验收靠观察调用轨迹（步数、错调、错误恢复），不是单元测试；没有接入模型之前无法调。

## 6. 当前状态（2026-12-28）

**已验证**

- 26 个单测全绿（`mvn clean test`）；`mvn -DskipTests package` 通过。
- MCP stdio 真实通道冒烟：`initialize` / `tools/list` / `ping` 正常，多行连续请求正常，EOF 后退出码 0；日志走 stderr，stdout 只有 JSON。
- 响应 `id` 类型原样回显（数字、字符串都正确）——已修复此前把 id 字符串化的缺陷。
- 服务端审计日志：`logs/mcp-calls.log`，每次请求一行（时间 | 方法 | 工具与参数 | 耗时 | isError）；启动时把绝对路径打到 stderr。已由冒烟验证。
- Cline（VS Code）真实调用 3 个只读工具成功：`list_operations` / `get_coverage` / `derive_boundary_drafts`。

**未验证 / 已知待办**

- `run_suite` / `list_runs` / `get_run` 的真实模型调用（需要被测后端可达，3101 当前不通）。
- `protocolVersion` 固定回 `2024-11-05` 的客户端兼容性。
- 工具描述 / 返回 / 错误文案的调优（必须先有调用轨迹）。

逐日排期见 `docs/PLAN.md`。

## 7. 对照 JD 的现状评分

| JD 条目 | 现状 | 分 | 怎么补 |
|---|---|---|---|
| 1 Java / Linux | Java 17 + Spring Boot 3.3 + Jackson + 裸 JDBC。Linux：0（`.bat`、Windows 路径） | 2/5 | Dockerfile + compose + CI |
| 2 Web 服务 / 框架 / 安全 | 1 个 Controller 6 端点，无 advice / 校验 / 事务；负向用例 11 条全是表层 | 2/5 | 安全用例（越权 / IDOR / 令牌篡改 / 429） |
| 3 算法 / 数据结构 / 设计模式 | 只有 List/Map；`ReportStore` 接口 + 两实现算无意 Strategy | 1.5/5 | 本项目给不了 → 刷题 |
| 4 分布式存储计算框架 | 0 | 0/5 | 最多到 Redis 队列 + 多 worker，够不上「分布式」 |
| 5 LLM / Function Calling / RAG / ReAct | LLM 代码 0 行；手写 MCP = Function Calling 协议层 | 2.5/5 | 诊断闭环 + RAG |
| 6 自我驱动 | 从 0 到能跑 | 3/5 | 保持 |

## 8. 运行与部署模型

- 平台是被测系统的**客户端**：`base-url` 指向哪，哪就必须有后端在跑。
- MCP stdio：客户端把 jar 当子进程在本机拉起；**别人用 = 他拿 jar + 他的配置**，不需要你部署，也不需要你的核磁在线。
- 不需要部署服务器；远程 HTTP MCP 需要公网入口 + HTTPS + 鉴权（暂不做）。
- 安全：不要把带测试库的实例公开；凭据走环境变量，不进仓库（`application-local.yml` 已被 `.gitignore` 忽略）。

## 9. 明确不做（stop line）

UI、多租户、任务调度 / 集群、并发执行、OAuth2 重定向与刷新令牌、复杂数据准备、对标成熟测试产品（Postman/Newman、Karate、RestAssured、schemathesis、Dredd）。


