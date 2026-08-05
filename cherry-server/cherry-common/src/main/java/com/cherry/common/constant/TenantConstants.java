package com.cherry.common.constant;

/**
 * 租户常量（P1 -> common）。P0 最小定义。
 */
public final class TenantConstants {

    private TenantConstants() {}

    /** 默认租户 id（V1__init 种子、单租户部署恒为 1；可改，非 fail-closed 兜底，§3.3） */
    public static final long DEFAULT_TENANT_ID = 1L;

    /** fail-closed 哨兵：无租户上下文（且非解析期）时 TenantProvider 返回 [NONE]
     *  -> Flex WHERE tenant_id=NONE 命中零行（防越权读）；非存在租户 id（租户从 1 起）。 */
    public static final long NONE = 0L;
}
