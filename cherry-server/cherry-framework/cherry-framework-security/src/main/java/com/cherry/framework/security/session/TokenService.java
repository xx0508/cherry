package com.cherry.framework.security.session;

import com.cherry.common.constant.CacheConstants;
import com.cherry.framework.api.Invalid;
import com.cherry.framework.api.LoginUser;
import com.cherry.framework.api.LoginUserLoadPort;
import com.cherry.framework.api.TenantContextHolder;
import com.cherry.framework.api.TokenPair;
import com.cherry.framework.api.TokenRefreshException;
import com.cherry.framework.api.TokenResult;
import com.cherry.framework.api.UserContext;
import com.cherry.framework.api.UserSessionPort;
import com.cherry.framework.security.CherrySecurityProperties;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

/**
 * {@link UserSessionPort} 实现（§4.2，会话生命周期）。DB 为事实源、{@code auth:token} 缓存读加速。
 *
 * <p>tenant 上下文编排（§4.2/§3.3）：
 * <ul>
 *   <li>login：{@code runAsTenant(userContext.tenantId)} 下 insert（Flex 覆写 tenant_id、listener 填审计）。</li>
 *   <li>validateToken miss 重建：两段式 {@code runCrossTenant()} 查 sys_token -> {@code runAsTenant(tenantId)}
 *       经 {@link LoginUserLoadPort} 取 UserContext（按该租户隔离 join、避 fail-closed 哨兵，§3.3）。</li>
 *   <li>refresh：两段式 {@code runCrossTenant()} 反查 -> {@code runAsTenant(resolvedTenantId)} 执行 CAS/insert。</li>
 *   <li>logout/kickUser：{@code runCrossTenant()}（user_id 全局唯一、跨租户 by user_id 等价单租户，§4.2）。</li>
 * </ul>
 *
 * <p>无 {@code token_version}；refresh CAS 退化为 {@code used=0}；踢人经反向索引枚举删 cache（redis）或 DB 分页（caffeine）。
 * 反向索引 {@link TokenReverseIndex} 经 {@link ObjectProvider} 可选注入（P2a caffeine 无此 bean -> DB 分页路径）。
 */
@Service
public class TokenService implements UserSessionPort {

    private final TokenStore tokenStore;
    private final CacheManager cacheManager;
    private final LoginUserLoadPort loginUserLoadPort;
    private final CherrySecurityProperties properties;
    private final ObjectProvider<TokenReverseIndex> reverseIndex;

    private final Cache authTokenCache;

    public TokenService(TokenStore tokenStore,
                        CacheManager cacheManager,
                        LoginUserLoadPort loginUserLoadPort,
                        CherrySecurityProperties properties,
                        ObjectProvider<TokenReverseIndex> reverseIndex) {
        this.tokenStore = tokenStore;
        this.cacheManager = cacheManager;
        this.loginUserLoadPort = loginUserLoadPort;
        this.properties = properties;
        this.reverseIndex = reverseIndex;
        this.authTokenCache = cacheManager.getCache(CacheConstants.AUTH_TOKEN);
    }

    // ---------------- login ----------------

    @Override
    @Transactional
    public TokenPair login(UserContext userContext) {
        Long userId = userContext.userId();
        Long tenantId = userContext.tenantId();
        if (tenantId == null) {
            throw new IllegalArgumentException("login UserContext 缺 tenantId（§3.3）");
        }

        Instant now = Instant.now();
        Instant expiresAt = now.plus(properties.getAccessTokenTtl());
        Instant refreshExpiresAt = now.plus(properties.getRefreshTokenTtl());
        String tokenId = TokenIdGenerator.next();
        String refreshId = TokenIdGenerator.next();

        SysToken token = new SysToken();
        token.setTokenId(tokenId);
        token.setUserId(userId);
        token.setRefreshId(refreshId);
        token.setExpiresAt(expiresAt);
        token.setRevoked(0);

        SysRefreshToken refresh = new SysRefreshToken();
        refresh.setRefreshId(refreshId);
        refresh.setUserId(userId);
        refresh.setUsed(0);
        refresh.setExpiresAt(refreshExpiresAt);

        // insert 须 runAsTenant（Flex 覆写 tenant_id、哨兵 guard 校验非 NONE、listener 填审计，§3.3）
        TenantContextHolder.<Void>runAsTenant(tenantId, () -> {
            tokenStore.insertToken(token);
            tokenStore.insertRefresh(refresh);
            return null;
        });

        // §4.4 并发签发×踢人竞态缓解：post-INSERT 复检 revoked（kick 在 insert 后、SADD 前撤销则不 populate 有效）
        SysToken reloaded = TenantContextHolder.runCrossTenant(() -> tokenStore.findTokenByTokenId(tokenId));
        if (reloaded == null || (reloaded.getRevoked() != null && reloaded.getRevoked() == 1)) {
            // kick 竞态命中：留 miss->DB->Invalid(REVOKED) 路径，不 populate 有效缓存（§4.4）
            return new TokenPair(tokenId, refreshId, expiresAt);
        }

        LoginUser loginUser = new LoginUser(userContext, tokenId, refreshId, expiresAt);
        authTokenCache.put(tokenId, loginUser);

        TokenReverseIndex idx = reverseIndex.getIfAvailable();
        if (idx != null) {
            idx.addToken(userId, tokenId);   // 发新对前完成保 kick 可枚举（§4.2）
        }
        return new TokenPair(tokenId, refreshId, expiresAt);
    }

    // ---------------- logout ----------------

    @Override
    @Transactional
    public void logout(String tokenId) {
        SysToken token = TenantContextHolder.runCrossTenant(() -> tokenStore.findTokenByTokenId(tokenId));
        if (token == null) {
            return; // 幂等：不存在 no-op
        }
        Long userId = token.getUserId();
        String refreshId = token.getRefreshId();

        TenantContextHolder.<Void>runCrossTenant(() -> {
            tokenStore.revokeToken(tokenId);
            if (refreshId != null) {
                tokenStore.markRefreshUsed(refreshId);
            }
            return null;
        });

        authTokenCache.evict(tokenId);

        TokenReverseIndex idx = reverseIndex.getIfAvailable();
        if (idx != null && userId != null) {
            idx.removeToken(userId, tokenId);
        }
    }

    // ---------------- refresh ----------------

    @Override
    @Transactional
    public TokenPair refresh(String refreshId) throws TokenRefreshException {
        // (1) runCrossTenant 反查 refresh + old token（解析期 tenant 未知、refresh_id 全局唯一，§4.2）
        SysRefreshToken refresh = TenantContextHolder.runCrossTenant(
                () -> tokenStore.findRefreshByRefreshId(refreshId));
        if (refresh == null) {
            throw new TokenRefreshException(TokenRefreshException.Reason.EXPIRED, "refresh 不存在");
        }
        Long userId = refresh.getUserId();
        Long resolvedTenantId = refresh.getTenantId();
        if (resolvedTenantId == null) {
            throw new TokenRefreshException(TokenRefreshException.Reason.EXPIRED, "refresh 缺 tenant_id");
        }

        // (2) refresh 过期判据：expires_at < now -> 401、不触发全踢（自然过期非安全事件，§6.3）
        if (refresh.getExpiresAt() != null && refresh.getExpiresAt().isBefore(Instant.now())) {
            throw new TokenRefreshException(TokenRefreshException.Reason.EXPIRED);
        }

        SysToken oldToken = TenantContextHolder.runCrossTenant(
                () -> tokenStore.findTokenByRefreshId(refreshId));
        String oldTokenId = oldToken != null ? oldToken.getTokenId() : null;

        // (3) 主体来源（§4.2 决议：不重载角色）：复用旧 access 缓存的 LoginUser 主体；旧缓存落空降级 loadByUserId
        UserContext subject = resolveRefreshSubject(oldTokenId, userId, resolvedTenantId);
        if (subject == null) {
            // 用户停用/软删（§3.3）-> 不发新对、不 CAS、拒
            throw new TokenRefreshException(TokenRefreshException.Reason.EXPIRED, "用户已停用/删除");
        }

        // (4) 切 runAsTenant(resolvedTenantId) 执行 CAS（失配=重放/已被踢 -> 全踢 + throw，§4.2）
        int affected = TenantContextHolder.runAsTenant(resolvedTenantId,
                () -> tokenStore.markRefreshUsedCas(refreshId));
        if (affected == 0) {
            kickUser(userId);   // CAS 失配=重放/已被踢 -> 全踢（stolen refresh 无法续命，§4.2）
            throw new TokenRefreshException(TokenRefreshException.Reason.REPLAYED);
        }

        // (5) 发新对（runAsTenant 下 insert；Flex 覆写 tenant_id）
        Instant now = Instant.now();
        Instant newExpiresAt = now.plus(properties.getAccessTokenTtl());
        Instant newRefreshExpiresAt = now.plus(properties.getRefreshTokenTtl());
        String newTokenId = TokenIdGenerator.next();
        String newRefreshId = TokenIdGenerator.next();
        LoginUser newLoginUser = new LoginUser(subject, newTokenId, newRefreshId, newExpiresAt);

        final String fOldTokenId = oldTokenId;
        TenantContextHolder.<Void>runAsTenant(resolvedTenantId, () -> {
            if (fOldTokenId != null) {
                tokenStore.revokeToken(fOldTokenId);   // 旧 access 撤销（仅本设备失效，§4.2）
            }
            SysToken newToken = new SysToken();
            newToken.setTokenId(newTokenId);
            newToken.setUserId(userId);
            newToken.setRefreshId(newRefreshId);
            newToken.setExpiresAt(newExpiresAt);
            newToken.setRevoked(0);
            tokenStore.insertToken(newToken);

            SysRefreshToken newRefresh = new SysRefreshToken();
            newRefresh.setRefreshId(newRefreshId);
            newRefresh.setUserId(userId);
            newRefresh.setUsed(0);
            newRefresh.setExpiresAt(newRefreshExpiresAt);
            tokenStore.insertRefresh(newRefresh);
            return null;
        });

        // (6) 回填新缓存 + 驱逐旧缓存 + 反向索引
        authTokenCache.put(newTokenId, newLoginUser);
        if (oldTokenId != null) {
            authTokenCache.evict(oldTokenId);
        }
        TokenReverseIndex idx = reverseIndex.getIfAvailable();
        if (idx != null) {
            idx.addToken(userId, newTokenId);
            if (oldTokenId != null) {
                idx.removeToken(userId, oldTokenId);   // §4.2 异步 SREM 旧索引（P2a 同步）
            }
        }
        return new TokenPair(newTokenId, newRefreshId, newExpiresAt);
    }

    /** refresh 主体来源：复用旧 access 缓存的 LoginUser.userContext；旧缓存落空/Invalid 降级 loadByUserId（§4.2） */
    private UserContext resolveRefreshSubject(String oldTokenId, Long userId, Long tenantId) {
        if (oldTokenId != null) {
            Cache.ValueWrapper wrapper = authTokenCache.get(oldTokenId);
            if (wrapper != null && wrapper.get() instanceof LoginUser lu) {
                return lu.userContext();   // 复用旧主体（不重载角色，§4.2）
            }
        }
        // 旧缓存落空兜底：runAsTenant + loadByUserId 重载（与 miss 重建同口径，§4.2）
        return TenantContextHolder.runAsTenant(tenantId, () -> loginUserLoadPort.loadByUserId(userId));
    }

    // ---------------- kickUser ----------------

    @Override
    @Transactional
    public void kickUser(Long userId) {
        // (1) DB revoke（runCrossTenant；user_id 全局唯一、跨租户等价单租户，§4.2）
        TenantContextHolder.<Void>runCrossTenant(() -> {
            tokenStore.revokeAllTokensByUser(userId);
            tokenStore.markAllRefreshUsedByUser(userId);
            return null;
        });

        // (2) 驱逐 auth:token 缓存：redis 反向索引枚举 / caffeine DB 分页（§4.2）
        TokenReverseIndex idx = reverseIndex.getIfAvailable();
        if (idx != null) {
            for (String tid : idx.getTokenIds(userId)) {
                authTokenCache.evict(tid);
                idx.removeToken(userId, tid);   // SREM 已枚举项（非 DEL 整 SET，防并发 login SADD 竞态，§4.2）
            }
        } else {
            List<String> tokenIds = TenantContextHolder.runCrossTenant(
                    () -> tokenStore.findTokenIdsByUser(userId));
            for (String tid : tokenIds) {
                authTokenCache.evict(tid);
            }
        }
    }

    // ---------------- validateToken ----------------

    @Override
    public TokenResult validateToken(String tokenId) {
        // L1->L2（caffeine 单层；none no-op 恒 miss->DB）
        Cache.ValueWrapper wrapper = authTokenCache.get(tokenId);
        if (wrapper != null) {
            Object cached = wrapper.get();
            if (cached instanceof LoginUser lu) {
                // 命中复检 expiresAt > now（§4.1 TTL 不变量、廉价内存比较、不查库）
                if (lu.expiresAt() != null && lu.expiresAt().isAfter(Instant.now())) {
                    return lu;
                }
                authTokenCache.put(tokenId, new Invalid(Invalid.InvalidReason.EXPIRED));   // 覆写空值缓存
                return new Invalid(Invalid.InvalidReason.EXPIRED);
            }
            if (cached instanceof Invalid inv) {
                return inv;   // 空值缓存直返（防穿透，§4.1）
            }
        }
        // miss -> DB 重建（runCrossTenant 查 sys_token，解析期 tenant 未知，§3.3/§6.3）
        return TenantContextHolder.runCrossTenant(() -> rebuildFromDb(tokenId));
    }

    /** cache-miss 重建两段式（§4.2）：runCrossTenant 查 sys_token -> runAsTenant(tenantId) loadByUserId 组装 LoginUser */
    private TokenResult rebuildFromDb(String tokenId) {
        SysToken token = tokenStore.findTokenByTokenId(tokenId);
        if (token == null) {
            authTokenCache.put(tokenId, new Invalid(Invalid.InvalidReason.NOT_FOUND));
            return new Invalid(Invalid.InvalidReason.NOT_FOUND);
        }
        if (token.getRevoked() != null && token.getRevoked() == 1) {
            authTokenCache.put(tokenId, new Invalid(Invalid.InvalidReason.REVOKED));
            return new Invalid(Invalid.InvalidReason.REVOKED);
        }
        if (token.getExpiresAt() != null && token.getExpiresAt().isBefore(Instant.now())) {
            authTokenCache.put(tokenId, new Invalid(Invalid.InvalidReason.EXPIRED));
            return new Invalid(Invalid.InvalidReason.EXPIRED);
        }
        Long tenantId = token.getTenantId();
        Long userId = token.getUserId();
        if (tenantId == null || userId == null) {
            authTokenCache.put(tokenId, new Invalid(Invalid.InvalidReason.NOT_FOUND));
            return new Invalid(Invalid.InvalidReason.NOT_FOUND);
        }
        // 有效 -> runAsTenant(tenantId) 经 LoginUserLoadPort 取 UserContext（按租户隔离 join，§3.3）
        // TODO(P4 datascope): 调用方须推送 auth-lookup 作用域 UserContext(dataScope=ALL) 避 fail-closed（§3.3 契约）
        UserContext uc = TenantContextHolder.runAsTenant(tenantId,
                () -> loginUserLoadPort.loadByUserId(userId));
        if (uc == null) {
            authTokenCache.put(tokenId, new Invalid(Invalid.InvalidReason.USER_DISABLED));
            return new Invalid(Invalid.InvalidReason.USER_DISABLED);
        }
        LoginUser loginUser = new LoginUser(uc, tokenId, token.getRefreshId(), token.getExpiresAt());
        authTokenCache.put(tokenId, loginUser);
        return loginUser;
    }
}
