package com.cherry.framework.security.session;

import java.util.List;

/**
 * token 反向索引端口（§4.2 踢人枚举）。redis 模式为 Redis SET {@code cherry:auth:user_tokens:{userId}}
 * （SADD/SREM/SMEMBERS）；caffeine 模式无反向索引、kick 走 {@link TokenStore#findTokenIdsByUser} DB 分页枚举。
 *
 * <p>本端口（无 Redis 类型）供 {@link TokenService} 经 {@code ObjectProvider} 可选注入：redis 模式 bean 在场
 * -> SADD/SMEMBERS 路径；caffeine 模式 bean 缺席 -> DB 分页路径。**类级隔离（§4.2）**：Redis 实现
 * {@code RedisTokenReverseIndex}（{@code @ConditionalOnClass(RedisTemplate)}+{@code @ConditionalOnProperty(redis)}）
 * 置独立 {@code @Configuration}，本端口不含 Redis 类型，TokenService 仅引用本端口、不触发 Redis 类加载。
 * P2a 无 Redis 实现（redis 模式 P2b 落地）；ObjectProvider 缺席即 caffeine DB 分页。
 */
public interface TokenReverseIndex {

    /** 登录 SADD tokenId 入 {@code auth:user_tokens:{userId}}（redis 模式；发新对前完成保 kick 可枚举，§4.2） */
    void addToken(Long userId, String tokenId);

    /** 登出/refresh 轮换 SREM tokenId 出索引（旧 token 已 DB revoked；异步 SREM 不阻塞响应，§4.2） */
    void removeToken(Long userId, String tokenId);

    /** 踢人 SMEMBERS 枚举该用户所有 tokenId（逐个 UNLINK auth:token:{tokenId} 后 SREM 已枚举项，§4.2） */
    List<String> getTokenIds(Long userId);
}
