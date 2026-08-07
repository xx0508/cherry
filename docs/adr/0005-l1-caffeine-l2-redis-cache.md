# ADR-0005: L1 Caffeine + L2 Redis 复合缓存

- Status: Accepted
- Date: 2026-08-04
- 相关：PLAN §4.1、§4.4

## Context
会话 token 校验是每请求热路径（高频），需低延迟。纯 DB 查表延迟高；纯 Redis 在 Redis 抖动时回源 DB 压力骤增；纯 Caffeine 多实例不共享（撤销跨实例不及时）。

## Decision
**L1 Caffeine（5s，进程内）+ L2 Redis（2h，共享）** 复合缓存，`spring.cache.type` 单开关选部署模式：
- caffeine（默认/dev/单实例）：仅 L1，撤销靠 L1 TTL（5s）收敛 + DB 查回源。
- redis（prod/多实例）：L1+L2 复合，删 L2 key 即时失效 + L1 TTL 5s 收敛，跨实例撤销 ≤5s。
- none（仅测试）：无缓存，每请求查 DB（验证回源路径）。
- 空值缓存防穿透：DB 查不到 -> L2 空标记（30s）+ L1 空标记（5s），命中直返无效。

## Consequences
- + 热路径近零延迟（L1 命中 5s 内）；多实例撤销即时（删 L2 + L1 TTL 收敛）。
- + 单开关切换部署形态，业务代码不变。
- - 撤销时效 5s 窗口（L1 TTL）：踢人后最迟 5s 全实例收敛（非绝对即时）；多实例需 Redis。
- - Caffeine 单实例下跨实例撤销仅靠 L1 TTL（不共享），故**多实例 prod 须 Redis**（部署规范入 README）。
- - nonce 防重放 / 幂等键跨实例正确性依赖共享缓存（Redis）；Caffeine 单实例不跨实例去重（§4.4）。
