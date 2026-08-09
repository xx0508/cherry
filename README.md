# cherry

企业级后台管理脚手架（Spring Boot 4.1 + JDK 25 + MyBatis-Flex + Vue 3）。

- **后端**：Boot 4.1.0 / JDK 25 / MyBatis-Flex（内置多租户 + 数据范围）/ Jackson 3 / Caffeine+Redis 缓存 / 不透明 token 鉴权 / RBAC + 部门数据范围 / 开放接口层（HMAC+nonce+限流+幂等）。
- **前端**：Vite 8 / Vue 3.5 / TypeScript 5.9 / Element Plus / Pinia / vue-router 5 / ECharts 6。
- **部署**：docker-compose 单机（MySQL + Redis + app + nginx 同源反代，§12.3）。
- **设计纲领**：[PLAN.md](PLAN.md)（权威）；架构决策见 [docs/adr/](docs/adr/)。

## 目录结构

```
cherry/
├─ cherry-server/          # 后端 reactor（父 pom + 模块）
│  ├─ cherry-common/       # 纯 Java（无 Spring 依赖）
│  ├─ cherry-framework/   # framework-api/core/cache/web/security/datascope/log/openapi
│  ├─ cherry-system/       # 业务（user/role/menu/dept/dict/config/tenant/app + 真实登录 + monitor）
│  ├─ cherry-admin/        # 启动壳（装配 + Flyway 迁移 + SeedPasswordGuard prod 检查）
│  ├─ Dockerfile           # 多阶段镜像（JDK25 runtime 非 root）
│  └─ mvnw / .mvn/         # Maven wrapper
├─ cherry-web/             # 前端（Vite+Vue3+TS+EP+Pinia）
│  ├─ Dockerfile            # node 构建 -> nginx 静态 + 反代
│  └─ nginx.conf
├─ docker-compose.yml      # 一键起（MySQL+Redis+app+nginx）
├─ .env.example            # 配置/密钥模板（cp 为 .env 填真实值）
├─ docs/adr/               # 架构决策记录
└─ .github/workflows/      # CI 全流水线
```

## 前置要求

- Docker + Docker Compose（一键起）
- 或本地开发：JDK 25、Maven 3.9+、Node 22+、MySQL 8.4+/9.x、Redis 7+（可选，caffeine 模式不需要）

## 快速开始（docker-compose 一键起）

```bash
# 1. 准备配置/密钥
cp .env.example .env
# 编辑 .env：填 DB_ROOT_PASSWORD / DB_PASSWORD / REDIS_PASSWORD / APP_SECRET_AES_KEY_V1（openssl rand -base64 32）

# 2. 首次部署：改 admin 应用密码（prod 启动检查 §12.3，见下方 Runbook 第 1 步）
#    否则 cherry-admin 容器会因种子密码拒启并重启循环。

# 3. 起全部服务
docker compose up --build
# 访问 http://localhost  （nginx 同源入口，前端 + /api 反代后端）
```

服务：
- `nginx`（端口 `${CHERRY_PORT:-80}`）-> 前端静态 + `/auth /system /monitor /openapi` 反代到 `cherry-admin:8080`。
- `cherry-admin`（8080，Spring Boot prod profile）。
- `mysql:9.1`（库 `cherry`，UTC 时区，utf8mb4）。
- `redis:7-alpine`（需鉴权）。

## 本地开发

**后端**（dev profile，连本地/远程 MySQL+Redis）：

```bash
cd cherry-server
DB_USERNAME=root DB_PASSWORD=<pwd> REDIS_PASSWORD=<pwd> ./mvnw -B -ntp spring-boot:run -f cherry-admin/pom.xml
# 或离线（依赖已缓存）：加 -o
```

dev profile（`application-dev.yml`）默认 caffeine 缓存、MySQL `192.168.100.109`（按需改）、swagger-ui 开。redis 模式：`CHERRY_CACHE_TYPE=redis`。

**staging profile**（`application-staging.yml`，pre-prod 预验，§12.3）：安全态势同 prod（env 驱动 + 种子密码启动检查 + swagger 关 + redis 缓存默认 + ECS 结构化日志 + prod 安全头/CORS 守卫），可观测性同 dev（actuator 暴露 `metrics`/`info` + health 详情 + tracing 全采样，内网 QA 排障、不经 nginx 公网）。与 prod 差异：flyway `baseline-on-migrate=true`（迭代容忍）、HSTS/refresh-cookie-secure 缺省关（适配 HTTP staging，env 可开）。启动：`SPRING_PROFILES_ACTIVE=staging` + 同 prod 的 env（`DB_URL`/`DB_USERNAME`/`DB_PASSWORD`/`REDIS_PASSWORD`/`APP_SECRET_AES_KEY_V1`/`CHERRY_CORS_ALLOWED_ORIGINS`）。

**前端**（dev server，vite proxy 反代后端 8080）：

```bash
cd cherry-web
npm install
npm run dev    # http://localhost:5173（/auth /system 等经 vite proxy 到 VITE_BACKEND=http://localhost:8080）
npm run build  # vue-tsc 类型检查 + vite build（产物 dist/，nginx 托管）
```

## 配置与密钥（12-factor，零硬编码）

所有密钥经 env / `.env` 注入，绝不入码（设计硬约束）：

| 变量 | 说明 | 必填(prod) |
|---|---|---|
| `SPRING_PROFILES_ACTIVE` | `dev` / `staging` / `prod` | ✓(staging/prod) |
| `DB_URL` | JDBC 连库 URL | ✓ |
| `DB_USERNAME` / `DB_PASSWORD` | 库用户/密码 | ✓ |
| `DB_ROOT_PASSWORD` | MySQL root（仅 compose 初始化 + healthcheck） | compose |
| `REDIS_HOST` / `REDIS_PORT` / `REDIS_PASSWORD` | Redis（redis 缓存模式必填，需鉴权） | redis 模式 |
| `CHERRY_CACHE_TYPE` | `caffeine` / `redis` / `none` | prod 默认 redis |
| `APP_SECRET_AES_KEY_V1` | 开放接口 app_secret at-rest AES-GCM 密钥（32B base64） | ✓ |

`.env` 已 gitignore；`.env.example` 入库为模板。BCrypt 密码**哈希**非密钥（可入码，如种子/测试）。

## 默认账号与安全提示

- **仅 dev**：种子账号 `admin / admin123`（tenant=1，V1__init.sql 写入 BCrypt 哈希）。
- **prod/staging 硬化**（§12.3）：profile=prod 或 staging 启动时若 `sys_user` 仍存种子默认密码哈希（逐字节比对，**非**弱口令检测——BCrypt 随机盐，改回 `admin123` 也不会命中同一哈希，仅捕获"从未改过种子"）即**拒启**。强制首次改密后方可运行。见 [Runbook 第 1 步](#1-首次部署改-admin-密码)。

## API 文档

- dev profile：`http://localhost:8080/swagger-ui.html`（springdoc-openapi 2.8.6）。
- prod / staging profile：swagger-ui **关闭**（API 文档不公网暴露，§10 安全）。

## CI

GitHub Actions 全流水线（`.github/workflows/ci.yml`）：后端 build+test（Testcontainers）+ 静态分析（Spotless/Checkstyle/SpotBugs/ErrorProne + ArchUnit）+ JaCoCo 覆盖率门槛 + SCA（Trivy）+ 镜像构建（GHCR）；前端 npm ci + lint + build；prod 种子密码检查测试。详见 [CI 说明](#ci-说明)。

## 测试

- **H2 烟雾**（默认，无 infra）：`ApplicationSmokeTest` 全上下文启动。
- **真实 MySQL**（`-Dcherry.test.realmysql=true` + DB env）：schema/会话/安全/数据范围/开放接口 flow 测试。
- **Testcontainers MySQL 9.1**（需 Docker）：`CherrySchemaContainerTest`（CI 路径）。
- **覆盖率门槛**（P4 起，§11）：整体 LINE ≥ 55% + 关键模块（datascope/cache/audit）≥ 85%，经 `CoverageGateIT` 校验。

```bash
cd cherry-server
# H2 烟雾（快）
./mvnw -B -ntp test -pl cherry-admin -am
# 真实 MySQL tier（需 MySQL 可达 + DB env）
DB_USERNAME=root DB_PASSWORD=<pwd> REDIS_PASSWORD=<pwd> \
  ./mvnw -B -ntp verify -pl cherry-admin -am -Dcherry.test.realmysql=true
```

---

## Runbook

### 1. 首次部署改 admin 密码

prod 启动检查拒启，须先生成新密码哈希并写入 DB：

```bash
# 起 MySQL 单独（app 暂不起）
docker compose up -d mysql

# 用任意支持 BCrypt 的工具生成哈希（cost=10），例如：
docker run --rm -it httpd:alpine sh -c \
  'apk add --no-cache openssl >/dev/null; echo "用项目内工具或在线 bcrypt 生成器生成 \$2a\$10\$... 哈希"'

# 写入新哈希（替换 <NEW_HASH>）
docker compose exec mysql mysql -uroot -p"$DB_ROOT_PASSWORD" cherry -e \
  "UPDATE sys_user SET password='<NEW_HASH>' WHERE user_name='admin' AND tenant_id=1;"

# 起全部
docker compose up --build
```

> 改密后 `admin123` 不再生效；记下新密码。后续可通过系统管理 > 用户 > 重置密码 维护。

### 2. 起停

```bash
docker compose up -d            # 后台起
docker compose ps              # 状态（含 healthcheck）
docker compose logs -f cherry-admin   # 跟日志（traceId 在日志 level 段）
docker compose down             # 停并删容器（保留卷数据）
docker compose down -v          # 停并删卷（清库，慎用）
```

### 2.1 镜像（GHCR 预构建，可选）

`docker compose up --build` 从源码构建。若已 CI 构建好 GHCR 镜像，可直接拉取免本地 JDK/Node 工具链（main push 后 `image` job 产物）：

```bash
# 拉取（latest 或可追溯的 sha-<7位> tag）
docker pull ghcr.io/<owner>/cherry-admin:latest
docker pull ghcr.io/<owner>/cherry-web:latest

# 用预构建镜像起：compose override 覆盖 build ->
#   compose.cherry-admin.image: ghcr.io/<owner>/cherry-admin:latest
#   compose.cherry-web.image:    ghcr.io/<owner>/cherry-web:latest
docker compose -f docker-compose.yml -f docker-compose.ghcr.yml up -d
```

> 私有仓须先 `echo <GITHUB_PAT> | docker login ghcr.io -u <user> --password-stdin`（PAT 须 `read:packages`）。`docker-compose.ghcr.yml` override 不入仓（部署侧自维护）。
>
> **实跑状态**：本机无 Docker 运行环境，`docker compose up` 端到端实跑未在本机执行；CI `image` job（run `31323647058`，commit `d554bad`）✅ success 已验 Dockerfile 多阶段构建 + GHCR 双 tag 推送在干净 runner 上通过。

### 3. 数据库迁移（Flyway）

- 版本化迁移 `V1__init` / `V2__session` / `V3__log` / `V4__openapi` / `V5__openapi_deprecation`；可重复迁移 `R__seed_*`（菜单/字典/角色）。
- **改已 apply 的版本化迁移（Vn）会触发 checksum mismatch -> 启动失败**：dev 共享库跑一次 `flyway repair`（或 DROP 库重建）；fresh 库（CI）直接跑正确版本即可。可重复迁移（R__）改后自动重跑（checksum 变、幂等 ON DUPLICATE KEY），无需 repair。
- 回滚：Flyway 社区版无 undo；回滚靠 `DOWN` 脚本（手写）或 DB 备份恢复（docker-compose 卷 `mysql-data`）。

### 4. 排障

| 现象 | 排查 |
|---|---|
| `cherry-admin` 容器反复重启 | 查日志 `docker compose logs cherry-admin`：种子密码未改（§12.3 拒启）/ DB 未就绪（depends_on healthcheck 失败）/ Flyway checksum mismatch。 |
| 登录 401 + "does not look like BCrypt" | 密码哈希被截断为非 60 字符（须完整 `$2a$10$`+53）。 |
| refresh cookie 不带 / refresh 401 | 非同源部署（须 nginx 同源，§9 SameSite=Lax）；或 prod http 下 Secure cookie 不下发（prod 须 https）。 |
| 跨租户数据泄漏 | 检查解析期查询是否经 `runCrossTenant`/`runAsTenant`（§3.3）；定时任务是否 `runAsSystem`。 |
| 慢 SQL | 日志 WARN `cherry.slow-sql`（阈值 500ms）含 SQL。 |

### 5. 部署规范（缓存后端）

- **dev / 单实例 docker-compose**：Caffeine 即可，所有"立即失效"承诺成立（L1 TTL 5s 收敛 + DB 查）。
- **prod / 多实例**：须 Redis（L2 共享）：撤销即时性（删 L2 key）、nonce 防重放、幂等键跨实例正确性。见 [ADR-0005](docs/adr/0005-l1-caffeine-l2-redis-cache.md)。
- prod 终止 TLS：nginx listen 443 ssl + 证书；后端 `forward-headers-strategy: native`（已配）透传 `X-Forwarded-Proto` 使 refresh cookie `Secure` 生效。
- **反代后限流取客户端 IP**（§15）：`RateLimitFilter` 默认忽略 `X-Forwarded-For`、用 TCP `remoteAddr`（不可伪造，直连部署即此态，轮换 XFF 无法绕过限流）。反代后须显式配 `cherry.security.rate-limit.trusted-proxies`（仅信这些代理 IP / loopback 自动可信），采信 XFF 并取**右起首个非可信 hop** 为真实客户端 IP；多级代理全可信时退回 `remoteAddr`。误配（把公网 IP 列为可信代理）会致限流被 XFF 伪造绕过，部署须按实际反代拓扑收敛此白名单。

### 6. 可观测性（指标 / 链路 / 日志）

PLAN §13 定位可观测性为**可选 seam**（"仅焙地基"），脚手架已焙三条接入点，按需启用（详见 [ADR-0007](docs/adr/0007-observability-seams.md)）：

- **指标（Prometheus，开箱即用）**：`/actuator/prometheus` + `/actuator/metrics` 已暴露（dev/prod）。Prometheus 抓取配置：
  ```yaml
  # prometheus.yml scrape_configs
  - job_name: cherry
    metrics_path: /actuator/prometheus
    static_configs: [{ targets: ['cherry-admin:8080'] }]  # 内网可达即可
  ```
  指标含 `jvm_*`/`process_*`/`http_*` + `application="cherry-admin"` common-tag。端点落 catch-all 链（permitAll + 网络隔离，同 health），**勿公网暴露**。
- **链路（OTel 地基 + agent 接入）**：bridge 已就位（traceId/spanId 入 MDC + 日志）。导出按需挂 OTel Java agent（不引 SDK OTLP，避免无开关隐式导出）：
  ```bash
  # 下载 agent：https://github.com/open-telemetry/opentelemetry-java-instrumentation/releases
  # compose 挂卷 + 设：
  JAVA_TOOL_OPTIONS=-javaagent:/otel/opentelemetry-javaagent.jar
  OTEL_EXPORTER_OTLP_ENDPOINT=http://<collector>:4317
  OTEL_SERVICE_NAME=cherry-admin
  ```
  未挂 agent 时 traceId 仅本地日志可见、不影响运行。
- **日志（结构化 ecs + userId）**：prod 走 Boot 4.1 原生 `logging.structured.format.console: ecs`（含 traceId/spanId/userId 字段）。`MdcUserContextFilter` 请求级写 userId/tenantId 入 MDC（认证后），ecs 自动携带，可按用户/租户/链路关联检索。dev 日志 pattern level 段含 `[%X{traceId:-},%X{spanId:-},%X{userId:-}]`。

## CI 说明

`ci.yml` 流水线（main push / PR 触发）：
- **backend**：`./mvnw -B verify`（Testcontainers MySQL 9.x + JaCoCo 门槛）+ 静态分析 profile（Spotless/Checkstyle/SpotBugs/ErrorProne + ArchUnit）。
- **frontend**：`npm ci` + `npm run build`（vue-tsc + vite build）。
- **SCA**：Trivy 扫镜像/依赖，高危 fail。
- **image**：多阶段 Dockerfile 构建，push GHCR（**仅 main push 触发**，`needs: [backend, frontend]` 全绿后）。双 tag：`ghcr.io/<owner>/cherry[-admin|-web]:latest` + `:sha-<7位>`（可追溯构建 commit）。`cherry-admin` = `eclipse-temurin:25-jdk` 构建 / `25-jre` 运行、非 root；`cherry-web` = `node:22-alpine` 构建 / `nginx:alpine` 托管。BuildKit `--mount=type=cache` 复用 `~/.m2`。**实跑验证**：CI run `31323647058`（commit `d554bad`）image job ✅ success、双镜像已推 GHCR。
- **prod-check**：`SeedPasswordGuardTest`（种子哈希 -> 拒启）。
