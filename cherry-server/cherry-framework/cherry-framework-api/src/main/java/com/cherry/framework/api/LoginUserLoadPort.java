package com.cherry.framework.api;

/**
 * 用户加载端口（§3.3，impl P3 {@code cherry-system.SysUserService.loadByUserId}）。
 *
 * <p>cache-miss 重建两段式 tenant 上下文（§4.2/§3.3）：先 {@code runCrossTenant()} 查 {@code sys_token}
 * by tokenId 取 userId+tenantId+校验 revoked/过期 -> 再切 {@code runAsTenant(tenantId)} 经本端口取
 * {@link UserContext}（实现内 join sys_user_role/sys_role/sys_role_dept 等被 Flex TenantFactory 按该租户
 * 正确过滤、与登录同口径，避 fail-closed 哨兵命中零行，§3.3），补 token 元数据组成 LoginUser 回填。
 *
 * <p>P2 缺 cherry-system：framework-security 提供 stub（{@code @ConditionalOnMissingBean}，
 * 返回固定 admin UserContext 验 TokenService 编排，§13 序列澄清）；P3 cherry-system 覆盖真实实现。
 * 调用方（TokenAuthFilter/TokenService refresh 降级）同作用域须推送 auth-lookup 作用域 UserContext
 * （dataScope=ALL）避 datascope fail-closed（P4 起相关，§3.3 契约）。
 */
public interface LoginUserLoadPort {

    /**
     * 按 userId 加载用户上下文（角色/perms/数据范围/自定义部门集）。
     *
     * @param userId 用户 id（全局唯一雪花）
     * @return UserContext（用户停用/软删返回 null -> validateToken 映射 Invalid(USER_DISABLED)）
     */
    UserContext loadByUserId(Long userId);
}
