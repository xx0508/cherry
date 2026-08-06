package com.cherry.framework.api;

import java.util.function.Supplier;

/**
 * 用户上下文 ThreadLocal 持有器（P1 -> framework-api）。批处理/定时经 {@link #runAsSystem} opt-in
 * 推送 systemScope，由 CurrentUserProvider 先消费（§3.3）。web 路径 security 提供真实 UserContext。
 *
 * <p>虚拟线程下 ThreadLocal 内存放大已知（§14），admin QPS 下通常无碍；关键上下文后续可迁 ScopedValue。
 * finally 清理防泄漏（§10.1）。
 */
public final class UserContextHolder {

    private static final ThreadLocal<UserContext> HOLDER = new ThreadLocal<>();

    private UserContextHolder() {}

    public static UserContext get() {
        return HOLDER.get();
    }

    /**
     * web 路径推送当前用户上下文（{@code TokenAuthFilter} 解析 Bearer 命中后调用，
     * finally 须配 {@link #clear()} 防 ThreadLocal 泄漏，§3.3/§10.1）。
     * 批处理/定时仍走 {@link #runAsSystem}，勿裸用 set。
     */
    public static void set(UserContext userContext) {
        HOLDER.set(userContext);
    }

    /** web 路径清当前用户上下文（{@code TokenAuthFilter} finally，防虚拟线程 ThreadLocal 泄漏，§10.1） */
    public static void clear() {
        HOLDER.remove();
    }

    /** 异步传播：捕获当前值（可为 null），§3.3 TaskDecorator */
    public static UserContext snapshot() {
        return HOLDER.get();
    }

    /** 异步传播：在子线程应用捕获值（null 清空），返回原值供 finally 恢复 */
    public static UserContext apply(UserContext captured) {
        UserContext prev = HOLDER.get();
        if (captured != null) {
            HOLDER.set(captured);
        } else {
            HOLDER.remove();
        }
        return prev;
    }

    /** 推送系统作用域执行（跨租户、审计填 SYSTEM_USER_ID、datascope 短路，§3.3/§5.4） */
    public static <T> T runAsSystem(Supplier<T> action) {
        return runAs(UserContext.systemScope(), action);
    }

    /**
     * 推送 auth-lookup 作用域执行（{@code loadForLogin}/{@code loadByUserId}：sys_user 受约束表单表 SELECT
     * 经 dialect forSelectByQuery，无作用域则 fail-closed；{@code dataScope=ALL} 短路 dept 注入，§3.3/§5.4/§16 b）。
     * 作用域紧贴 lookup（push 仅包 SELECT、返回即 pop），finally 恢复；占位 userId 不参与审计。
     */
    public static <T> T runAsAuthLookup(Supplier<T> action) {
        return runAs(UserContext.authLookupScope(), action);
    }

    /** 共用推送-恢复骨架（prev 非 null 恢复、null 清空，防虚拟线程 ThreadLocal 泄漏，§10.1） */
    private static <T> T runAs(UserContext scope, Supplier<T> action) {
        UserContext prev = HOLDER.get();
        HOLDER.set(scope);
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
