package com.cherry.framework.api;

/**
 * 租户上下文端口（P1 -> framework-api）。FlexTenantFactory 委托此取当前租户数组，core 不依赖 framework-security。
 *
 * <p>返回约定（§3.3）：[id] 单租户（Flex WHERE tenant_id=?、INSERT 覆写）；
 * 空数组跨租户见全部（不加条件）；[NONE] fail-closed 哨兵（无上下文、非解析期，命中零行防越权读）。
 * 优先级：(1) TenantContextHolder 显式（解析期/runAs）→ (2) CurrentUserProvider（web 登录用户、
 * 系统作用域见全部、超管见全部）→ (3) [NONE] fail-closed。
 */
public interface TenantProvider {

    Object[] currentTenantIds();
}
