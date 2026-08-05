package com.cherry.framework.api;

/**
 * 会话生命周期端口（§4.2，impl {@code framework-security.TokenService}）。会话以 DB 为事实源、
 * {@code auth:token} 复合缓存读加速；原子性/索引由 DB 承担（refresh CAS、踢人反向索引枚举）。
 *
 * <p>实现不依赖 {@code cherry-system}（P3）：唯一回桥是 {@link LoginUserLoadPort}（cache-miss 重建
 * {@link UserContext}）。所有触发踢人的场景（改密/用户停用/软删/角色变更/refresh 重放/admin"刷新用户权限"）
 * 一律经 {@link #kickUser(Long)} 唯一 kick 入口（消除"忘驱逐版本"footgun，§4.2）。
 *
 * <p>token 解析在 SecurityContext 建立前、经 {@code TenantContextHolder.runCrossTenant()} 旁路查
 * {@code sys_token}（跨租户、解析期 tenant 未知，§3.3/§6.3）；{@code auth:token} 缓存 key 用全局唯一 tokenId、
 * 不带租户前缀。
 */
public interface UserSessionPort {

    /**
     * 签发新会话（登录）。落库 sys_token/sys_refresh_token、回填 auth:token 复合缓存、SADD 反向索引。
     *
     * @param userContext 登录用户上下文（含 tenantId/roles/perms/dataScope，登录一次性载入）
     * @return access(2h)+refresh(7d) 对（内部载体，refresh 不入响应体）
     */
    TokenPair login(UserContext userContext);

    /**
     * 登出（per-token 撤销）。{@code sys_token.revoked=1} + 驱逐 auth:token 缓存 + refresh 标 used +
     * SREM 反向索引。发起实例立即失效。幂等（已撤销 no-op）。
     *
     * @param tokenId access token 串（Bearer 值）
     */
    void logout(String tokenId);

    /**
     * 刷新轮换（无需 Lua，CAS 退化为 used=0，§4.2）。tenant 上下文两段式：runCrossTenant 反查取
     * resolvedTenantId -> runAsTenant 执行事务内 CAS。主体复用旧 access 的 LoginUser（不重载角色）。
     *
     * @param refreshId refresh token 串（cookie 传入）
     * @return 新 access+refresh 对（仅本设备旧 access 失效）
     * @throws TokenRefreshException refresh 过期（EXPIRED，不触发全踢）或 CAS 失配=重放/已被踢（REPLAYED，触发全踢）
     */
    TokenPair refresh(String refreshId) throws TokenRefreshException;

    /**
     * 踢人（全设备、唯一 kick 入口，§4.2）。runCrossTenant 下 DB revoke 该用户所有 token/refresh +
     * 经反向索引枚举删 auth:token L2 key + SREM 已枚举项。stolen refresh 后续 CAS used=0 失配即拒、无法续命。
     *
     * @param userId 用户 id（全局唯一雪花）
     */
    void kickUser(Long userId);

    /**
     * 校验 token（请求期）。L1->L2->DB，命中免查库；命中后复检 expiresAt > now（不查库，§4.1 TTL 不变量）。
     * miss 经 runCrossTenant 查 sys_token -> runAsTenant(tenantId) 经 LoginUserLoadPort 重建 LoginUser 回填。
     *
     * @param tokenId access token 串
     * @return 有效 LoginUser 或 Invalid（携带原因）；空值缓存命中即直返 Invalid 免查库
     */
    TokenResult validateToken(String tokenId);
}
