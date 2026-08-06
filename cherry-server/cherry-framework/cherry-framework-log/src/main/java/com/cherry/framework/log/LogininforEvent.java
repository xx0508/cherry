package com.cherry.framework.log;

import java.time.Instant;

/**
 * 登录日志事件（§5.2 {@code sys_logininfor}，P4）。登录/登出/refresh 等鉴权事件日志，由
 * {@code AuthController} 在请求线程发布、自携带 {@code tenantId}，cherry-system listener 异步落库。
 *
 * <p>「操作者」由 {@code userName} 列承载（含失败/不存在用户名的尝试字符串、不依赖 user_id，§5.2）。
 * {@code userId} 仅 logout/refresh 成功时非 null（listener 设 UserContextHolder 填真实 create_by）；
 * login/refresh permitAll 请求内无 SecurityContext -> {@code userId=null} -> InsertListener 填
 * {@code SYSTEM_USER_ID}（§5.1 系统场景口径、NOT NULL；失败登录 create_by=SYSTEM 不泄露用户存在性，§5.2）。
 *
 * <p>{@code tenantId} 必填：listener 经 {@code runAsTenant(tenantId)} 让 TenantFactory 填 {@code tenant_id}
 * （§5.2 logininfor 按租户隔离），否则落哨兵被拒。{@code status}=0 成功 / 1 失败。
 */
public record LogininforEvent(
        Long tenantId,
        Long userId,
        String userName,
        String ipaddr,
        String loginLocation,
        String browser,
        String os,
        int status,
        String msg,
        Instant loginTime
) {
}
