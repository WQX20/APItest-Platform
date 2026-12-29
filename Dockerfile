# 多阶段构建：Maven 打可执行 jar → 只带 JRE 的运行镜像
# 用法：docker build -t ai-api-test-platform .  （或 docker compose up --build）

# ---- 构建阶段 ----
FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /build
# 先只拷 pom 触发依赖下载：src 改动时这一层仍可复用缓存
COPY pom.xml ./
RUN mvn -B -q -DskipTests dependency:go-offline
COPY src ./src
RUN mvn -B -q -DskipTests package

# ---- 运行阶段 ----
FROM eclipse-temurin:17-jre
WORKDIR /app
# 非 root 运行；/app/logs 预留给 MCP 审计日志（logs/mcp-calls.log 相对工作目录）
RUN useradd --system --create-home --uid 10001 platform \
    && mkdir -p /app/logs \
    && chown -R platform:platform /app
USER platform
COPY --from=build --chown=platform:platform /build/target/ai-api-test-platform-0.1.0-SNAPSHOT.jar /app/app.jar
# 默认 CLI 模式：启动即跑一轮 P0 套件并退出（0 全通过 / 1 有用例失败 / 2 环境不可用）
# 常驻 REST：docker run ... --platform.run-on-startup=false
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
