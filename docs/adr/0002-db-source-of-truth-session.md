# ADR-0002: DB 事实源会话

- Status: Accepted
- Date: 2026-08-04
- 相关：PLAN §4.2、§6.3

## Context
会话状态（token 有效/已撤销/已轮换）的权威存储选型：纯 Redis（快但可丢）vs DB（持久但慢）。

撤销语义要求"DB 事实源"：即便 Redis 全丢，会话**有效性**仍可由 DB 正确判定（token 行存在且未 revoked 且未过期即有效）。纯 Redis 缓存丢失会导致误判已登出用户为登出（可用性问题）或误判已撤销为有效（安全问题，不可接受）。

## Decision
**DB 为会话事实源**：`sys_token`（access）+ `sys_refresh_token`（refresh）落库；Redis 仅作 L2 缓存加速（可丢、可重建）。
- 轮换防重放：refresh 经 `used` 标记 CAS（`UPDATE ... WHERE refresh_id=? AND used=0`），首中者成功、并发重用者失配 -> 判重放 -> 全踢该用户。
- 反向索引踢人：Redis SET `auth:user_tokens:{userId}` 枚举用户全部 token id，踢人时枚举删 L2 key（无需 `token_version` 版本比对，已删该字段）。
- 空 token 缓存防穿透：DB 查不到 -> 写 L2 空标记（30s）+ L1（5s），命中直返 401，免活跃 token 每 5s 回打 DB。

## Consequences
- + Redis 全丢时会话仍可正确判定（DB 回源），无安全洞。
- + refresh 重放/多标签并发可被 CAS 检出并全踢。
- - 每次签发/轮换/踢人需写 DB（低频，可接受）。
- - 反向索引 Set 须随 token 过期清理控制 < 50 条/用户（定时任务 `runAsSystem` 跨租户清，§4.2）。
