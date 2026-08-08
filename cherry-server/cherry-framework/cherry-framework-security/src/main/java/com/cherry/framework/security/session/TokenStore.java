package com.cherry.framework.security.session;

import com.mybatisflex.core.query.QueryWrapper;
import org.springframework.stereotype.Component;

import java.util.List;

import static com.cherry.framework.security.session.table.SysRefreshTokenTableDef.SYS_REFRESH_TOKEN;
import static com.cherry.framework.security.session.table.SysTokenTableDef.SYS_TOKEN;

/**
 * token DB 操作（§4.2，framework-security 自有 sys_token/sys_refresh_token 表）。context 无关--
 * 调用方（{@link TokenService}）负责 tenant 上下文：跨租户查询（findTokenByTokenId/revokeAllTokensByUser 等）
 * 须在 {@code runCrossTenant()} 下；insert 须在 {@code runAsTenant(tenantId)} 下（Flex 覆写 tenant_id）。
 *
 * <p>无 {@code token_version}（已全删）；refresh CAS 退化为 {@code used=0} 行级单次使用（§4.2）。
 * 踢人 {@code UPDATE ... WHERE user_id=?} 依赖 user_id 全局唯一（雪花 Inv1，§5.1）。
 */
@Component
public class TokenStore {

    private final SysTokenMapper tokenMapper;
    private final SysRefreshTokenMapper refreshMapper;

    public TokenStore(SysTokenMapper tokenMapper, SysRefreshTokenMapper refreshMapper) {
        this.tokenMapper = tokenMapper;
        this.refreshMapper = refreshMapper;
    }

    // ---- insert（须 runAsTenant）----

    public void insertToken(SysToken token) {
        tokenMapper.insert(token);
    }

    public void insertRefresh(SysRefreshToken refresh) {
        refreshMapper.insert(refresh);
    }

    // ---- 跨租户查询（须 runCrossTenant）----

    /** by token_id 查 access token（跨租户、解析期 tenant 未知，§3.3/§6.3） */
    public SysToken findTokenByTokenId(String tokenId) {
        return tokenMapper.selectOneByQuery(
                QueryWrapper.create().where(SYS_TOKEN.TOKEN_ID.eq(tokenId)));
    }

    /** by refresh_id 查 refresh token（跨租户、refresh 解析期 tenant 未知，§4.2） */
    public SysRefreshToken findRefreshByRefreshId(String refreshId) {
        return refreshMapper.selectOneByQuery(
                QueryWrapper.create().where(SYS_REFRESH_TOKEN.REFRESH_ID.eq(refreshId)));
    }

    /** by refresh_id 反查 access token（refresh 轮换取 oldTokenId、读旧 auth:token 缓存主体，§4.2） */
    public SysToken findTokenByRefreshId(String refreshId) {
        return tokenMapper.selectOneByQuery(
                QueryWrapper.create().where(SYS_TOKEN.REFRESH_ID.eq(refreshId)));
    }

    /** 该用户所有 token_id（caffeine 模式 kick DB 分页枚举，§4.2；limit 1000 防 token 海量打爆） */
    public List<String> findTokenIdsByUser(Long userId) {
        List<SysToken> tokens = tokenMapper.selectListByQuery(
                QueryWrapper.create()
                        .select(SYS_TOKEN.TOKEN_ID)
                        .where(SYS_TOKEN.USER_ID.eq(userId))
                        .limit(1000));
        // Flex selectListByQuery 契约返非空 List；防御 null 兜底（SpotBugs NP_NULL，安全模块 defense-in-depth）
        return tokens == null ? List.of() : tokens.stream().map(SysToken::getTokenId).toList();
    }

    /** 该用户活跃 token 数（revoked=0；会话上限校验，§6.2；须 runCrossTenant） */
    public long countActiveTokensByUser(Long userId) {
        return tokenMapper.selectCountByQuery(
                QueryWrapper.create()
                        .where(SYS_TOKEN.USER_ID.eq(userId))
                        .and(SYS_TOKEN.REVOKED.eq(0)));
    }

    /** 该用户最早活跃 token（revoked=0 ORDER BY create_time ASC LIMIT 1；KICK_OLDEST 踢人目标，§6.2；须 runCrossTenant） */
    public SysToken findOldestActiveTokenByUser(Long userId) {
        return tokenMapper.selectOneByQuery(
                QueryWrapper.create()
                        .where(SYS_TOKEN.USER_ID.eq(userId))
                        .and(SYS_TOKEN.REVOKED.eq(0))
                        .orderBy(SYS_TOKEN.CREATE_TIME.asc())
                        .limit(1));
    }

    // ---- mutations（跨租户须 runCrossTenant）----

    /** per-token 撤销（登出/refresh 轮换，{@code revoked=1 WHERE token_id=?}） */
    public int revokeToken(String tokenId) {
        SysToken patch = new SysToken();
        patch.setRevoked(1);
        return tokenMapper.updateByQuery(patch,
                QueryWrapper.create().where(SYS_TOKEN.TOKEN_ID.eq(tokenId)));
    }

    /** refresh CAS 单次使用（{@code used=1 WHERE refresh_id=? AND used=0}，失配=重放/已被踢，§4.2） */
    public int markRefreshUsedCas(String refreshId) {
        SysRefreshToken patch = new SysRefreshToken();
        patch.setUsed(1);
        return refreshMapper.updateByQuery(patch,
                QueryWrapper.create()
                        .where(SYS_REFRESH_TOKEN.REFRESH_ID.eq(refreshId))
                        .and(SYS_REFRESH_TOKEN.USED.eq(0)));
    }

    /** refresh 标 used（登出、无 CAS；已 used 无害幂等） */
    public int markRefreshUsed(String refreshId) {
        SysRefreshToken patch = new SysRefreshToken();
        patch.setUsed(1);
        return refreshMapper.updateByQuery(patch,
                QueryWrapper.create().where(SYS_REFRESH_TOKEN.REFRESH_ID.eq(refreshId)));
    }

    /** 全设备踢人：撤销该用户所有 token（{@code revoked=1 WHERE user_id=?}，§4.2） */
    public int revokeAllTokensByUser(Long userId) {
        SysToken patch = new SysToken();
        patch.setRevoked(1);
        return tokenMapper.updateByQuery(patch,
                QueryWrapper.create().where(SYS_TOKEN.USER_ID.eq(userId)));
    }

    /** 全设备踢人：标该用户所有 refresh used（令 stolen refresh 后续 CAS 失配、无法续命，§4.2） */
    public int markAllRefreshUsedByUser(Long userId) {
        SysRefreshToken patch = new SysRefreshToken();
        patch.setUsed(1);
        return refreshMapper.updateByQuery(patch,
                QueryWrapper.create().where(SYS_REFRESH_TOKEN.USER_ID.eq(userId)));
    }

    // ---- 过期清理（§4：定时任务调用，须 runCrossTenant）----

    /** 过期 access token（expires_at < now，取 token_id+user_id 供反向索引 SREM 后再删，§4；LIMIT batchSize） */
    public List<SysToken> findExpiredTokens(int batchSize) {
        List<SysToken> tokens = tokenMapper.selectListByQuery(
                QueryWrapper.create()
                        .select(SYS_TOKEN.TOKEN_ID, SYS_TOKEN.USER_ID)
                        .where(SYS_TOKEN.EXPIRES_AT.lt(java.time.Instant.now()))
                        .limit(batchSize));
        return tokens != null ? tokens : List.of();
    }

    /** 按 token_id 批物理删（sys_token 无 deleted、按期物理清理，§5.1） */
    public int deleteTokensByIds(List<String> tokenIds) {
        if (tokenIds == null || tokenIds.isEmpty()) {
            return 0;
        }
        return tokenMapper.deleteByQuery(
                QueryWrapper.create().where(SYS_TOKEN.TOKEN_ID.in(tokenIds)));
    }

    /** 物理删过期/已消费 refresh（expires_at < now 或 used=1，§4；sys_refresh_token 无 deleted、物理清理） */
    public int deleteExpiredOrUsedRefresh(int batchSize) {
        List<SysRefreshToken> stale = refreshMapper.selectListByQuery(
                QueryWrapper.create()
                        .select(SYS_REFRESH_TOKEN.REFRESH_ID)
                        .where(SYS_REFRESH_TOKEN.EXPIRES_AT.lt(java.time.Instant.now()))
                        .or(SYS_REFRESH_TOKEN.USED.eq(1))
                        .limit(batchSize));
        if (stale == null || stale.isEmpty()) {
            return 0;
        }
        List<String> ids = stale.stream().map(SysRefreshToken::getRefreshId).toList();
        return refreshMapper.deleteByQuery(
                QueryWrapper.create().where(SYS_REFRESH_TOKEN.REFRESH_ID.in(ids)));
    }
}
