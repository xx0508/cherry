# ADR-0003: 显式数据范围（Flex IDialect 单表自动注入）

- Status: Accepted
- Date: 2026-08-04
- 相关：PLAN §5.4、§3.2；[cherry-datascope-dialect-simple-only]

## Context
RBAC + 部门数据范围（data_scope: 全部/自定义/本部门/本部门及以下/仅本人）需要在查询自动注入 `dept_id IN(...)` / `create_by=?` 条件。选型：MyBatis 拦截器（粗、易误注）vs Flex 内置 IDialect 钩子（精准、按表）vs 业务代码手写（显式但漏写风险）。

## Decision
用 **MyBatis-Flex `IDialect.forSelectByQuery`** 钩子注册 `DataScopeDialect`（MySQL dialect 子类，单方法重写），对 `DataScopeTables` 受约束表的**单表 SELECT** 自动注入数据范围条件（参数化 `QueryWrapper.and`，非 `${}` 拼接）。
- 超管 `dataScope=ALL` 短路不注入；`null` UserContext **fail-closed** 抛 `DataScopeContextRequiredException`（安全默认：无上下文不放行）。
- **仅单表简单 SELECT 自动注入**；复杂查询（多表 JOIN/子查询/UNION）Flex 不支持自动注入 -> 数据权限**手写进业务代码**（显式 resolveDeptIds + 参数化 mapper），不依赖"多表被 dialect 跳过"的隐性行为。
- 写侧查后改：`selectOneByQuery` 载入（越权 -> null -> 404）后 `update/delete WHERE id`（防 IDOR 越权改删）。

## Consequences
- + 单表查询透明注入、业务代码零侵入；越权查改删经 dialect + 查后改双重收敛 -> 404。
- + fail-closed 避免无上下文放行的安全洞。
- - 复杂查询须业务手写数据权限（非自动）；ArchUnit 禁受约束表 raw `@Select` 防绕过 dialect。
- - auth-lookup（miss 重建/refresh）发生在 SecurityContext 建立前，须显式推送 exempt UserContext（`dataScope=ALL` 作用域）避 fail-closed（PLAN §3.3）。
