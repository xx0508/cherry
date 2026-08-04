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
}
