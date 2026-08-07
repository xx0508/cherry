# 架构决策记录（ADR）

本目录记录 cherry 脚手架的*架构级*选型与取舍，便于团队溯源与演进。**纲领见 [PLAN.md](../../PLAN.md)**；本目录是对其中关键决策的条目化沉淀。

**非 ADR**（部署规范类，入 README）：缓存后端选择（Caffeine/Redis）、多实例撤销时效、docker-compose 形态。

| 编号 | 决策 | 状态 |
|---|---|---|
| [0001](0001-opaque-token-auth.md) | 不透明 token 鉴权（access 内存 + refresh httpOnly cookie） | Accepted |
| [0002](0002-db-source-of-truth-session.md) | DB 事实源会话（sys_token/sys_refresh_token + CAS 轮换 + 反向索引踢人） | Accepted |
| [0003](0003-explicit-datascope-dialect.md) | 显式数据范围（Flex IDialect forSelectByQuery 单表自动注入 + fail-closed） | Accepted |
| [0004](0004-tenant-isolation-flex.md) | 多租户隔离用 MyBatis-Flex 内置 tenant 机制（@Column(tenantId=true) + TenantFactory） | Accepted |
| [0005](0005-l1-caffeine-l2-redis-cache.md) | L1 Caffeine + L2 Redis 复合缓存（spring.cache.type 单开关） | Accepted |
| [0006](0006-message-encryption-deferred.md) | 业务报文加密延期至 P8 后（HTTPS 已覆盖传输加密） | Accepted |
| [0007](0007-observability-seams.md) | 可观测性 seam（Prometheus 开箱 + OTel 地基/agent 接入 + ecs 结构化日志 + MDC userId） | Accepted |
| [0008](0008-error-codes-and-i18n.md) | 全局错误码与 i18n（ResultCode + ProblemDetail + MessageSource 后端主导 + 前端兜底） | Accepted |

## 约定
- 每条 ADR：**Context（背景/约束）-> Decision（决策）-> Consequences（后果/权衡）**。
- Status：Proposed / Accepted / Deprecated / Superseded by [NNNN]。
- 改决策：新写一条 Superseding ADR，旧条改 Status=Superseded by NNNN（不删原文）。
