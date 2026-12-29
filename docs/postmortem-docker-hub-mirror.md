# Postmortem：`docker build` 拉不到 Docker Hub（本机）

- 日期：2026-12-29
- 现象：`docker build` 第一步 `FROM maven:3.9-eclipse-temurin-17` 失败——
  `failed to fetch anonymous token ... dial tcp 104.244.43.128:443: connectex: ... 超时`。
- 排查：
  - Windows 系统代理是 `127.0.0.1:7897`（verge-mihomo / Clash Verge），**只监听环回**（`Get-NetTCPConnection` 看到 LocalAddress=127.0.0.1）；
  - Docker Desktop 的引擎跑在 WSL2 的 Linux 虚拟机里，它的 `127.0.0.1` 是它自己，不是 Windows → 环回代理够不到；
    `wsl --install` 时那句「检测到 localhost 代理配置，但未镜像到 WSL」是同一原因；
  - Docker Desktop 的代理项为空（`settings-store.json` 无 Proxy 键）。
- 处理：`C:\Users\Lenovo\.docker\daemon.json` 加 `registry-mirrors`（`docker.m.daocloud.io` / `docker.1ms.run` / `dockerproxy.net`），
  原件备份为 `daemon.json.bak` → `docker desktop restart` → `docker info` 看到 `Registry Mirrors` 生效 →
  `docker build` 156 秒 exit 0，`docker compose up --build` 51 秒 exit 0。
- 备选（没走）：Clash 开「允许局域网连接」+ Docker Desktop 代理设 `http://host.docker.internal:7897`。
- 道理：容器里的「本机」不是你物理机的本机；「代理设了却用不上」先查两件事——代理监听在哪个地址（环回 / 全部网卡）、
  发起方在哪个网络。registry mirror 只影响从 `docker.io` 拉镜像，不改其他网络。
