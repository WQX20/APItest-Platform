# 7 天计划（Day 1 – Day 7）

> 项目从「通用内核」到「核磁深度验证 + 收尾」共 7 天，按 **Day 1 … Day 7** 编号，不绑定日期。
> 项目主人不连续工作：做完一天勾选，下次从下一个未完成的 Day 继续。

## 0. 规则

1. **编号**：只用 Day 1 – Day 7，不写日期。做完一天就在对应小节勾选；下次从下一个未完成的 Day 接着做。
2. **开工顺序**：`AGENTS.md` → `docs/PROJECT.md` → 本文件「当前 Day」。
3. **每天只做当天小节的任务**；当天做不完第二天接着做，不跳去开新的一天。
4. **要改计划，先改本文件**：写清「原因 + 影响哪几天 + 新优先级」，再动代码。没改本文件之前不做计划外的工作。
5. **计划外的发现写进「待办池」**，不当场做。
6. **每天收工**：按 `AGENTS.md` §3 交付 + 勾选状态 + 写一句「下一步」。
7. **Day 7 结束**：复盘 + 写下一轮计划。

**Day 0（启动前）已完成**：MCP 响应 `id` 类型修复；服务端审计日志 `logs/mcp-calls.log`；Cline 真实调用 3 个只读工具（`list_operations` / `get_coverage` / `derive_boundary_drafts`）；文档合并为 `AGENTS.md` / `docs/PROJECT.md` / `docs/PLAN.md` / `docs/GLOSSARY.md`；`.clinerules`。

## Day 1 — 可复现 + `run_suite` 三条工具真实调用

- [x] 一个可达的被测目标：核磁测试实例（本地或服务器上的独立测试库，需可清理）或仓库内最小示例被测服务
- [x] `run_suite p0` 跑一轮，拿到 runId；`list_runs` / `get_run` 真实调用成功
- [x] 审计日志里能看到这三次调用
- [x] 可复现交付：`Dockerfile`（多阶段 build + jre）、`docker-compose.yml`（app + mysql）、GitHub Actions（`mvn test` + `docker build`）
- [x] README quick start：clone → 一条命令 → 看到报告

**完成标准**：`run_suite` 返回 total=38（或明确 `ENV_UNAVAILABLE` 与原因）、`get_run` 能取到 detail；CI 绿；别人 clone 后 5 分钟内能复现。
**不属于今天**：L1 契约解析。

> 计划修订单（2026-12-29）：原写 `total=23`，口径写混了——23 是契约里 **P0 operation 数**（覆盖率分母），
> 现在 `p0-smoke.yaml` 有 **38 条用例**，`run_suite` 的 `total` 是 result 条数。改为 `total=38`
> （未配教师凭据时 passed=32 / skipped=6 / failed=0）。原因：先改计划再动代码（规则 4）；影响：只此一行；新优先级：不变。

**完成记录（2026-12-29，commit `229e7d1` / `b9186c6`）**

- 被测目标：本地核磁测试实例 `http://localhost:3101`（独立库 `nmr_platform_test`；起法见 `NMR_TARGET.md`）；跑完删掉本轮 `p0_*` 学生账号，清理 SQL 见 `scripts/cleanup-test-db.sql`。
- 真实调用：`scripts/mcp-smoke.ps1` 拉起 jar 走真实 stdio → `run_suite p0` 返回 `runId=my8fhgk1la60`、`total=38 passed=32 failed=0 skipped=6`（缺教师凭据的 6 条 teacher 用例 SKIP，非 FAIL）→ `list_runs`、`get_run` 均取到 detail。
- 审计日志：`logs/mcp-calls.log` 新增 3 行（run_suite 439ms / list_runs 5ms / get_run 2ms，isError=false）。
- CI：GitHub Actions run `52479914242` 三个 job 全绿——`mvn test` 26 条、`docker build`、`docker compose smoke`（无被测服务时整轮 `ENV_UNAVAILABLE`、退出码 2，mysql 已 Healthy）。
- 本机 Docker 已验证（2026-12-29 补）：装 WSL2 + Ubuntu（`wsl -l -v` → Ubuntu 版本 2）→ Docker Desktop 引擎 29.9.2 → 直连 Docker Hub 超时，`~/.docker/daemon.json` 加 3 个 `registry-mirrors`（备份 `daemon.json.bak`，见 `docs/postmortem-docker-hub-mirror.md`）→ `docker build` exit 0（156s）→ `docker compose up --build` exit 0（51s，mysql healthy，app `total=38 pass=32 fail=0 skip=6`，`suite_runs` 行 `my8kh6a4lcb1`，已清理本轮 `p0_*`）。
- 未验证：Cline 用模型自动选 `run_suite` 的轨迹留到 Day 4；teacher 6 条 SKIP 需配 `NMR_TEACHER_USERNAME` / `NMR_TEACHER_PASSWORD`。
- 过程教训：`docs/postmortem-day1-rush.md`（把 Day 1 做成赶任务交付 → 补 R13）。

## Day 2 — L1 内核：契约解析 + 一致性检查 + 无用例降级

- [ ] `OpenApiLoader` 扩展解析：parameters / requestBody schema / responses / securitySchemes（含 `$ref` 解析）
- [ ] 派生检查：必填缺失 → 4xx；非法枚举 / 越界 → 4xx；响应体符合声明 schema
- [ ] 执行 + 报告 + 覆盖率（按 operation × 约束）
- [ ] **没有 cases 时自动降级到 L1 模式**（现在会报「没有找到 suite=p0 的用例」并判失败）
- [ ] 单测：`$ref` 解析、`security` 继承（公开接口 `security: []`）

**完成标准**：只给 base-url + 契约（不给 cases）就能跑出 conformance 报告。
**不属于今天**：认证配置化、MCP 新工具。

## Day 3 — 去硬编码 + L2

- [ ] 凭证怎么带：由契约 `security` / `securitySchemes` 推导（不再写死 `Authorization: Bearer`）
- [ ] 凭证怎么拿：用户提供（静态 token / 环境变量 / 自定义登录定义）
- [ ] 探活：`probeEnvironment()` 硬编码改为用例 / 配置（平台只判 L0「连不上」）
- [ ] 认证负向自动检查：无凭证 / 错凭证 → 期望 401/403

**完成标准**：换一份示例契约（无 `/health`、无 `/api/auth/*`）也能跑通。
**不属于今天**：MCP 新工具。

## Day 4 — MCP 观察面工具 + 错误可恢复

- [ ] 新增 3 个工具：`get_operation_detail`（按 operation 取契约细节）、`list_cases_for`（按 operation 反查用例）、`compare_runs`（两次执行差异）
- [ ] 错误文案改为可指引：参数错 → 换参数；资源不存在 → 先列再取；环境不可用 → 停止并报告
- [ ] 用 Cline 真跑 ≥2 个场景，记录步数与轨迹（写进 `docs/postmortem-*.md`）

**完成标准**：轨迹归档；错误分支返回 `isError: true` 且文案可操作。
**不属于今天**：模型推理循环；描述/裁剪的深入调优（需要 Day 5 的轨迹）。

## Day 5 — Agent 诊断闭环：ReAct + RAG

- [ ] 接入模型（Spring AI），用 Function Calling 驱动 MCP 工具
- [ ] ReAct 循环：Thought → Action → Observation，直到给出根因判断
- [ ] RAG：历史失败报告 + 契约片段按 operation 检索（不把全部资料塞进 prompt）
- [ ] 记录一次真实诊断轨迹（调了哪几步、结论对不对）；据此把工具描述 / 返回 / 错误改一轮，并写迭代 postmortem

**完成标准**：对一次真实 P0 失败给出可核对的根因；轨迹与迭代记录落盘。
**不属于今天**：新测试用例。

## Day 6 — 核磁深度验证 + 安全用例

- [ ] 39 条用例在新内核上跑通（P0 23/23、P1 11/13、P2 2/3）
- [ ] 补 3 个未覆盖接口：`GET /api/assignments/{id}/file`、`GET /api/assignments/{id}/submissions/{submissionId}/file`、`POST /api/companion/ask` 的确定性分支
- [ ] `cases/security.yaml`：学生 B 读学生 A 的会话（水平越权）、token payload 的 role 改成 teacher 重放（应 401）、student 打 teacher 写接口（应 403）、`/api/companion/ask` 429 限流

**完成标准**：覆盖率 ≥ 38/39（缺口有明确原因）；安全用例每条都有结论（通过 / 发现缺陷）。
**不属于今天**：新能力开发。

## Day 7 — 收尾

- [ ] README、`docs/PROJECT.md` §6 状态、简历 bullet（只写能被 `git log` 证明的）
- [ ] 面试自检：能讲清什么（3 句）+ 20 个高频追问及答案
- [ ] 复盘：7 天里做多 / 做少了什么；写下一轮计划

**完成标准**：四份 md 同步；`mvn clean test` 全绿；git 干净。
**不属于今天**：新功能。

## 待办池（未排期，不主动做）

- `protocolVersion` 按客户端请求版本回显（需客户端实测确认）
- 测试数据自动清理（P1 写路径）
- 更多断言类型（除 schema 一致性外的扩展）
- Redis 队列 + 多 worker + 幂等 runId（够不上「分布式」，谨慎描述）
- 报告趋势对比（不做 UI）
