package com.cherry.framework.security.session;

import com.cherry.framework.api.TenantContextHolder;
import com.cherry.framework.security.CherrySecurityProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Objects;

/**
 * 过期会话定时清理（§4：死条目由定时清理 SREM 收敛）。
 *
 * <p>sys_token/sys_refresh_token 继承 {@code BaseAuditEntity}（无 deleted/version、按期物理清理，§5.1），
 * 自然过期/撤销的 token 行若不清理会无限累积；反向索引（redis SET {@code cherry:auth:user_tokens:{userId}}）
 * 的过期 tokenId 同须经 SREM 收敛，否则 kick 枚举集膨胀。
 *
 * <p>清理顺序（§4）：
 * <ol>
 *   <li>{@code runCrossTenant} 查过期 token（expires_at &lt; now，跨租户、user_id 全局唯一）。</li>
 *   <li>redis 反向索引 SREM 这些 tokenId（caffeine 模式无反向索引、跳过）。</li>
 *   <li>物理删过期 token + 过期/已消费 refresh（批量，{@code batchSize} 防单次锁表）。</li>
 * </ol>
 *
 * <p>best-effort：异常吞掉记日志、不影响主流程（§3 framework-log 同口径；H2 smoke 无 sys_token 表亦不崩启动）。
 * {@code @ConditionalOnProperty} 默认开；{@code @Scheduled fixedDelay} 间隔可调。
 */
@Component
@ConditionalOnProperty(prefix = "cherry.security.session-cleanup", name = "enabled", havingValue = "true", matchIfMissing = true)
public class SessionCleanupTask {

    private static final Logger log = LoggerFactory.getLogger(SessionCleanupTask.class);

    private final TokenStore tokenStore;
    private final ObjectProvider<TokenReverseIndex> reverseIndex;
    private final CherrySecurityProperties properties;

    public SessionCleanupTask(TokenStore tokenStore,
                              ObjectProvider<TokenReverseIndex> reverseIndex,
                              CherrySecurityProperties properties) {
        this.tokenStore = tokenStore;
        this.reverseIndex = reverseIndex;
        this.properties = properties;
    }

    /** 清理过期会话（§4）。fixedDelay=上次结束后再等 interval（避与长事务重叠）。 */
    @Scheduled(fixedDelayString = "${cherry.security.session-cleanup.interval:PT1H}")
    public void cleanupExpiredSessions() {
        try {
            int batch = properties.getSessionCleanup().getBatchSize();
            // (1) 跨租户查过期 token（token_id+user_id，供反向索引 SREM 后再删，§4）
            List<SysToken> expired = TenantContextHolder.runCrossTenant(
                    () -> tokenStore.findExpiredTokens(batch));
            if (expired.isEmpty()) {
                return;
            }
            // (2) redis 反向索引 SREM 死条目（caffeine 模式无反向索引、跳过，§4.2）
            TokenReverseIndex idx = reverseIndex.getIfAvailable();
            if (idx != null) {
                for (SysToken t : expired) {
                    if (t.getUserId() != null && t.getTokenId() != null) {
                        idx.removeToken(t.getUserId(), t.getTokenId());
                    }
                }
            }
            // (3) 物理删过期 token + 过期/已消费 refresh（runCrossTenant，§4）
            List<String> tokenIds = expired.stream()
                    .map(SysToken::getTokenId)
                    .filter(Objects::nonNull)
                    .toList();
            int refreshDeleted = TenantContextHolder.runCrossTenant(() -> {
                tokenStore.deleteTokensByIds(tokenIds);
                return tokenStore.deleteExpiredOrUsedRefresh(batch);
            });
            log.info("session cleanup: removed {} expired tokens, {} stale refresh", tokenIds.size(), refreshDeleted);
        } catch (Exception e) {
            // best-effort：清理失败不影响主流程（H2 smoke 无 sys_token 表亦不崩，§3 同口径）
            log.warn("session cleanup failed (best-effort): {}", e.getMessage());
        }
    }
}
