# ADR-0004: 多租户隔离用 MyBatis-Flex 内置 tenant 机制

- Status: Accepted
- Date: 2026-08-04
- 相关：PLAN §3.3、§5.2

## Context
多租户（multi-tenant）隔离选型：独立库 / 独立 schema / 共享库+tenant_id 列。cherry 为 SaaS 式后台，租户量大、隔离强度要求"租户间数据不可见、超管跨租户见全量"。

共享库 + `tenant_id` 列最经济，但要求**每个**查询自动注入 `tenant_id=?` 条件且 INSERT 自动覆写 `tenant_id`——手写易漏（漏一处即跨租户泄漏）。

## Decision
用 **MyBatis-Flex 内置 tenant 机制**：受隔离表实体字段 `@Column(tenantId=true)` + `FlexTenantFactory`（`SecurityTenantProvider.currentTenantIds()` 填充）自动给 SELECT 注入 `tenant_id=?`、INSERT 覆写 `tenant_id`。
- 请求上下文作用域：`TenantContextHolder`（`runAsTenant(id)` 显式 / `runCrossTenant()` 旁路 / 请求级 SecurityTenantProvider）。
- 超管上下文 `TenantFactory` 返空数组 -> 不加 `tenant_id` 条件 -> 见全量；onboarding 等须**显式置 tenant_id**（空数组不自动填）。
- `sys_tenant`/`sys_user`/`sys_role` 等全局表与 per-tenant 表分层；`create_by`/`update_by` BIGINT NOT NULL，系统场景填 `SYSTEM_USER_ID`（1L）。

## Consequences
- + 透明隔离：业务查询零侵入自动注入 tenant 条件，漏写风险低。
- + 与逻辑删 `deleted=?`、数据范围 `dept_id IN(...)` 在同一 WHERE 叠加（dialect 协同）。
- - 解析期查询（token 解析 by token_id / 凭证 by app_key / 登录 by username）发生在 tenant 未知时 -> 须 `runCrossTenant()` 或 `runAsTenant(resolvedTenantId)`（PLAN §3.3 两段式）。
- - 定时清理（过期 token）跨所有租户 -> `runAsSystem()`（空数组不加 tenant 条件，否则落 fail-closed 哨兵命中零行）。
