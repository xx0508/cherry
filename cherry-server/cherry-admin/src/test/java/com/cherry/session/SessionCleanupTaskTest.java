package com.cherry.session;

import com.cherry.framework.api.TenantContextHolder;
import com.cherry.framework.security.CherrySecurityProperties;
import com.cherry.framework.security.session.SessionCleanupTask;
import com.cherry.framework.security.session.SysToken;
import com.cherry.framework.security.session.TokenReverseIndex;
import com.cherry.framework.security.session.TokenStore;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * §4 过期会话定时清理单测（alignment §11 缺口：死条目定时清理）。
 *
 * <p>纯 Mockito：mock {@link TokenStore} + {@link ObjectProvider}<{@link TokenReverseIndex}>，
 * 验证清理顺序（查过期 -> SREM 反向索引 -> 物理删 token + refresh）。{@link TenantContextHolder#runCrossTenant}
 * 为纯 ThreadLocal、单测可用（mocked TokenStore 不触 Flex）。
 */
class SessionCleanupTaskTest {

    private static SessionCleanupTask task(TokenStore store, TokenReverseIndex idx,
                                           CherrySecurityProperties props) {
        @SuppressWarnings("unchecked")
        ObjectProvider<TokenReverseIndex> rp = mock(ObjectProvider.class);
        when(rp.getIfAvailable()).thenReturn(idx);
        return new SessionCleanupTask(store, rp, props);
    }

    private static CherrySecurityProperties props(int batchSize) {
        CherrySecurityProperties p = new CherrySecurityProperties();
        p.getSessionCleanup().setBatchSize(batchSize);
        return p;
    }

    private static SysToken token(String tokenId, Long userId) {
        SysToken t = new SysToken();
        t.setTokenId(tokenId);
        t.setUserId(userId);
        return t;
    }

    @Test
    void cleanup_removes_expired_tokens_srem_reverse_index_and_deletes() {
        TokenStore store = mock(TokenStore.class);
        TokenReverseIndex idx = mock(TokenReverseIndex.class);
        when(store.findExpiredTokens(500)).thenReturn(List.of(
                token("t1", 10L), token("t2", 20L)));
        when(store.deleteExpiredOrUsedRefresh(500)).thenReturn(3);

        task(store, idx, props(500)).cleanupExpiredSessions();

        // SREM 反向索引死条目（每 token 一次）
        verify(idx).removeToken(10L, "t1");
        verify(idx).removeToken(20L, "t2");
        // 物理删 token（按 id 批）+ refresh
        verify(store).deleteTokensByIds(List.of("t1", "t2"));
        verify(store).deleteExpiredOrUsedRefresh(500);
    }

    @Test
    void cleanup_noop_when_no_expired_tokens() {
        TokenStore store = mock(TokenStore.class);
        TokenReverseIndex idx = mock(TokenReverseIndex.class);
        when(store.findExpiredTokens(500)).thenReturn(List.of());

        task(store, idx, props(500)).cleanupExpiredSessions();

        // 无过期 -> 不 SREM、不删（早返）
        verify(idx, never()).removeToken(any(), any());
        verify(store, never()).deleteTokensByIds(any());
        verify(store, never()).deleteExpiredOrUsedRefresh(anyInt());
    }

    @Test
    void cleanup_without_reverse_index_still_deletes() {
        // caffeine 模式无反向索引 bean -> getIfAvailable()=null -> 跳过 SREM、仍物理删
        TokenStore store = mock(TokenStore.class);
        when(store.findExpiredTokens(500)).thenReturn(List.of(token("t1", 10L)));
        when(store.deleteExpiredOrUsedRefresh(500)).thenReturn(0);

        task(store, null, props(500)).cleanupExpiredSessions();

        verify(store).deleteTokensByIds(List.of("t1"));
        verify(store).deleteExpiredOrUsedRefresh(500);
    }

    @Test
    void cleanup_swallows_exceptions_best_effort() {
        // best-effort：TokenStore 抛异常不冒泡（H2 smoke 无 sys_token 表亦不崩，§3 同口径）
        TokenStore store = mock(TokenStore.class);
        when(store.findExpiredTokens(anyInt())).thenThrow(new RuntimeException("table missing"));

        task(store, null, props(500)).cleanupExpiredSessions();   // 不抛
        verify(store, never()).deleteTokensByIds(any());
    }
}
