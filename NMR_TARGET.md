# 被测服务交付说明：AI 核磁共振波谱教学平台后端

- **被测服务地址**：`http://localhost:3101`（本地测试实例，`PORT=3101`，独立库 `nmr_platform_test`）
- **代码来源**：`../DaChuang_2025_AI_Course-main`（业务代码 commit `625b3d9`，无需改动）
- **接口契约**：`src/main/resources/api-specs/nmr-platform-openapi.yaml`
  （核磁项目 `docs/openapi.yaml` 的副本，39 个 operation，5 个遗留 quiz 接口不在契约内）
- **认证方式**：`Authorization: Bearer <token>`。
  token 为**自实现 HMAC-SHA256 签名串**（`base64url(payload).base64url(sig)`），**不是标准 JWT**，
  没有 header 段，请原样透传，不要解析、不要自行签发。有效期 7 天。
- **学生账号**：不预置，测试自行 `POST /api/auth/register` 创建（公开注册只允许 `student`），
  再 `POST /api/auth/login` 取 token。本平台用 `p0_<时间戳36进制>` 作为用户名。
- **教师账号**：唯一用户名 `teacher`，密码在启动测试实例时用 `node scripts/init-teacher.js` 设置（≥12 位）。
  如需教师用例，用环境变量 `NMR_TEACHER_USERNAME` / `NMR_TEACHER_PASSWORD` 注入，**不提交到 Git**。
- **前置条件**：套件执行前先探活 `GET /health`，期望 200 且 `database=connected`；否则标记环境不可用。
- **禁止项**：
  - 不连接开发库 `nmr_platform`，不执行 `teacher:init`（会重设教师密码）；
  - 不使用真实 AI 密钥跑成功分支。
- **非确定性接口（只断言确定性分支）**：`/api/chat`、`/api/spectrum/analyze`、`/api/companion/ask`
  —— 默认无密钥，预期 503；另外可断言 401 / 400 / 429。
- **已知契约特性**（写用例时注意）：
  - `GET /api/knowledge/{未知分类}` → **200 + `items: []`**（不是 404）；
  - quiz 系 404 响应体带 `success: false`，资源系 404 不带；
  - body-parser / multer 抛出的 400 / 413 文案为英文，断言以状态码 + 结构为主；
  - 测验会话（`/api/quizzes/session/*`）保存在进程内存，重启失效，不要跨进程复用 `sessionId`；
  - 随机抽题用 `ORDER BY RAND()`，断言用数量/集合，不用顺序。
- **清理**：测试会产生 `p0_*` 学生与少量会话记录，清理 SQL 见核磁项目 `README.md`
  「作为被测服务运行（接口测试平台）」第 5 节（`DELETE FROM users WHERE username LIKE 'p0\_%'` 可覆盖）。
