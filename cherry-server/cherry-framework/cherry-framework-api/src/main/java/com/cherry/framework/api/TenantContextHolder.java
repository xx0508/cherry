package com.cherry.framework.api;

import java.util.function.Supplier;

/**
 * 租户上下文 ThreadLocal 持有器（P1 -> framework-api）。显式 opt-in：{@link #runAsTenant} 单租户、
 * {@link #runCrossTenant} 跨租户（见全部，空数组，Flex 不加 tenant_id 条件，§3.3）。
 *
 * <p>空数组语义（非 null）：runCrossTenant / runAsSystem 均置空 -> TenantProvider 见空即不加 WHERE。
 * null：未显式设 -> TenantProvider 回退 CurrentUserProvider（正常 web 路径取登录用户）。
 */
public final class TenantContextHolder {

    /** 跨租户哨兵数组：非 null 且 length=0 -> Flex buildTenantCondition 见空跳过（见全部，§3.3） */
    static final Object[] CROSS_TENANT = new Object[0];

    private static final ThreadLocal<Object[]> HOLDER = new ThreadLocal<>();

    private TenantContextHolder() {}

    /** null=未显式设（回退 UserContext）；空数组=跨租户；[id]=单租户（§3.3） */
    public static Object[] get() {
        return HOLDER.get();
    }

    /**
     * 直接置当前租户上下文（§3.3）。供请求期跨方法传递租户且无法用 {@link #runAsTenant} 包裹的场景
     * （如 {@code AppAuthFilter} 解析出 app.tenantId 后须贯穿 {@code chain.doFilter}--后者抛 checked、
     * 无法进 {@code Supplier} lambda；与 {@code UserContextHolder.set} 同模式）。
     * 调用方 finally 须 {@link #clear()} 或经 {@link #apply(Object[])} 恢复 prev 防 ThreadLocal 泄漏（§10.1）。
     *
     * @param tenantIds {@code new Object[]{tenantId}} 单租户；{@link #CROSS_TENANT} 跨租户；勿传 null（用 clear）
     */
    public static void set(Object[] tenantIds) {
        HOLDER.set(tenantIds);
    }

    /** 清当前租户上下文（{@code AppAuthFilter} finally，防虚拟线程 ThreadLocal 泄漏，§10.1） */
    public static void clear() {
        HOLDER.remove();
    }

    /** 异步传播：捕获当前租户数组（可为 null），§3.3 TaskDecorator */
    public static Object[] snapshot() {
        return HOLDER.get();
    }

    /** 异步传播：在子线程应用捕获值（null 清空），返回原值供 finally 恢复 */
    public static Object[] apply(Object[] captured) {
        Object[] prev = HOLDER.get();
        if (captured != null) {
            HOLDER.set(captured);
        } else {
            HOLDER.remove();
        }
        return prev;
    }

    /** 单租户执行：Flex WHERE 追加 tenant_id=?、INSERT 覆写 tenant_id（§3.3） */
    public static <T> T runAsTenant(long tenantId, Supplier<T> action) {
        Object[] prev = HOLDER.get();
        HOLDER.set(new Object[]{tenantId});
        try {
            return action.get();
        } finally {
            if (prev != null) {
                HOLDER.set(prev);
            } else {
                HOLDER.remove();
            }
        }
    }

    /** 跨租户执行（见全部，Flex 不加 tenant_id 条件，§3.3 runCrossTenant） */
    public static <T> T runCrossTenant(Supplier<T> action) {
        Object[] prev = HOLDER.get();
        HOLDER.set(CROSS_TENANT);
        try {
            return action.get();
        } finally {
            if (prev != null) {
                HOLDER.set(prev);
            } else {
                HOLDER.remove();
            }
        }
    }
}
