package com.cherry.framework.api;

import com.cherry.common.constant.SecurityConstants;

import java.util.Set;

/**
 * 当前用户上下文（跨切面契约，P1 -> framework-api）。纯 Java record、仅依赖 JDK/common。
 *
 * <p>携带审计（userId/tenantId）、数据范围（deptId/deptIdSet/dataScope）、鉴权（roles/perms）所需字段。
 * {@link #systemScope()} 工厂置 system=true + userId=SYSTEM_USER_ID + dataScope=ALL，
 * 供批处理/定时经 UserContextHolder 推送（runAsSystem 跨租户上下文，§3.3/§5.4）。
 */
public record UserContext(
        Long userId,
        Long tenantId,
        String username,
        Long deptId,
        Set<Long> deptIdSet,
        Integer dataScope,
        Set<String> roles,
        Set<String> perms,
        boolean system
) {

    /** data_scope=1 全部（短路 dept 注入，§5.4） */
    public static final int DATA_SCOPE_ALL = 1;

    /** 系统作用域（批处理/定时/审计 listener 占位，§3.3 systemScope 工厂） */
    public static UserContext systemScope() {
        return new UserContext(
                SecurityConstants.SYSTEM_USER_ID,
                null,
                "SYSTEM",
                null,
                Set.of(),
                DATA_SCOPE_ALL,
                Set.of(),
                Set.of(),
                true
        );
    }

    /**
     * auth-lookup 作用域（{@code loadForLogin}/{@code loadByUserId} 推送，§3.3/§5.4/§16 不变量 b）。
     *
     * <p>与开放接口 app 作用域 {@code UserContext} 同范式：{@code dataScope=ALL} 短路 dept 注入（sys_user 受约束表
     * 单表查询不触发 fail-closed）、{@code system=false} 不旁路租户（租户由 {@link TenantContextHolder} 接管）、
     * {@code userId} 占位 {@code SYSTEM_USER_ID}（dialect 在 {@code ALL} 短路、不读 userId，故 loadForLogin 未知用户与
     * loadByUserId 已知用户同值）。占位 userId <b>不参与审计</b>：后续 INSERT（sys_token/sys_logininfor）的 create_by
     * 走各自 null->SYSTEM（§5 口径），不因占位泄漏落错值。作用域紧贴 lookup（push 仅包 SELECT、返回即 pop），§3.3。
     */
    public static UserContext authLookupScope() {
        return new UserContext(
                SecurityConstants.SYSTEM_USER_ID,
                null,
                "AUTH-LOOKUP",
                null,
                Set.of(),
                DATA_SCOPE_ALL,
                Set.of(),
                Set.of(),
                false
        );
    }

    /**
     * 开放接口 app 作用域（{@code AppAuthFilter} 推送，§3.3/§6.4）。
     *
     * <p>app 鉴权无 {@code LoginUser}/{@code SecurityContext}，故由 {@code AppAuthFilter} 在
     * {@code runAsTenant(app.tenantId)} 下经 {@link UserContextHolder} 推送本作用域：
     * {@code dataScope=ALL} 短路 dept 注入（开放接口授权由 {@code sys_app_api} 矩阵承担、默认不受 dept 数据范围约束）、
     * {@code system=false} 不旁路租户（租户由 {@link TenantContextHolder} 已接管）、
     * {@code userId} 置 {@code sys_app.id}（BIGINT，供后续审计 {@code create_by}，§6.4）。
     * finally 须配 {@link UserContextHolder#clear()} 防 ThreadLocal 泄漏（§10.1）。与 authLookupScope 同范式。
     *
     * @param appId     sys_app.id（app 作用域 userId、审计 create_by 占位，§6.4）
     * @param tenantId  app 归属租户（冗余 TenantContextHolder、供审计上下文）
     */
    public static UserContext appScope(Long appId, Long tenantId) {
        return new UserContext(
                appId,
                tenantId,
                "APP",
                null,
                Set.of(),
                DATA_SCOPE_ALL,
                Set.of(),
                Set.of(),
                false
        );
    }
}
