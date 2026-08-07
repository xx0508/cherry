# ADR-0001: 不透明 token 鉴权

- Status: Accepted
- Date: 2026-08-04
- 相关：PLAN §6.3、§9

## Context
前后端分离后台系统的会话载体选型：JWT（自包含、可解码）vs 不透明 token（服务端查表校验）。

JWT 的过期/撤销是行业痛点：签发后无法主动失效，只能靠短期 + 刷新 + 黑名单（黑名单又回到服务端查表）。多租户 + 强撤销需求（管理员踢人、改密/改角色后立即失效）下，JWT 的"无状态"优势被黑名单抵消，且 token 内容对前端可见（泄漏信息面）。

## Decision
采用**不透明 token**：access token 是服务端生成的不可解码随机串，校验经 `sys_token` 查表（含 L1 Caffeine 5s + L2 Redis 2h 复合缓存，见 [0005](0005-l1-caffeine-l2-redis-cache.md)）。
- access token 仅驻**内存**（Pinia，刷新/关页即失，不落 localStorage / JS 可读 cookie），防 XSS 窃取。
- refresh token 经 **httpOnly + SameSite=Lax +（prod）Secure cookie** 下发，前端 JS 不可读，防 XSS。
- 撤销：删 `auth:token` L2 key（经反向索引 `auth:user_tokens:{userId}` 枚举用户全部 token）即即时失效，无需版本比对。

## Consequences
- + 强撤销：踢人/登出/改密 ≤5s 跨实例生效（删 L2 + L1 TTL 收敛）。
- + token 内容不泄漏给前端。
- - 每请求一次查表（缓存命中则近零开销；miss 回 DB）。
- - 多实例撤销即时性依赖 Redis（L2 共享）；Caffeine 单实例下撤销靠 L1 TTL（5s 收敛）+ DB 查（见 [0005](0005-l1-caffeine-l2-redis-cache.md)）。
