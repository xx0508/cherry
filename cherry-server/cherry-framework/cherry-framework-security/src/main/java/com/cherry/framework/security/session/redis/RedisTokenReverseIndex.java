package com.cherry.framework.security.session.redis;

import com.cherry.common.constant.CacheConstants;
import com.cherry.framework.security.session.TokenReverseIndex;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.util.List;
import java.util.Set;

/**
 * 踢人反向索引 Redis 实现（§4.2）：Redis SET {@code cherry:auth:user_tokens:{userId}}。
 *
 * <p>SADD/SREM/SMEMBERS 经 {@link StringRedisTemplate}（Boot RedisAutoConfiguration 自动装配，redis 模式在场）。
 * SET 成员为 tokenId（String）；Redis 在 SREM 删空最后成员时自动删 key（无显式 TTL、无泄漏）。
 *
 * <p><b>非权威</b>：反向索引为踢人枚举的**性能优化**（免 DB 分页扫描 sys_token by user_id）；DB 为事实源。
 * 索引 stale（crash 前 SADD 未完成 / 残留已撤销 tokenId）不致正确性问题：
 * <ul>
 *   <li>多删：evict 不存在的 L2 key 为 no-op（harmless）。</li>
 *   <li>漏删：DB 已 revoke、validateToken miss->DB->Invalid(REVOKED) 兜底（§4.2）。</li>
 * </ul>
 * 经 {@code ObjectProvider<TokenReverseIndex>} 可选注入：caffeine 模式此 bean 缺席 -> DB 分页路径。
 */
public class RedisTokenReverseIndex implements TokenReverseIndex {

    private final StringRedisTemplate redis;

    public RedisTokenReverseIndex(StringRedisTemplate redis) {
        this.redis = redis;
    }

    private static String key(Long userId) {
        return CacheConstants.CACHE_KEY_PREFIX + CacheConstants.AUTH_USER_TOKENS + ":" + userId;
    }

    @Override
    public void addToken(Long userId, String tokenId) {
        if (userId == null || tokenId == null) {
            return;
        }
        redis.opsForSet().add(key(userId), tokenId);
    }

    @Override
    public void removeToken(Long userId, String tokenId) {
        if (userId == null || tokenId == null) {
            return;
        }
        redis.opsForSet().remove(key(userId), tokenId);
    }

    @Override
    public List<String> getTokenIds(Long userId) {
        if (userId == null) {
            return List.of();
        }
        Set<String> members = redis.opsForSet().members(key(userId));
        return members == null ? List.of() : List.copyOf(members);
    }
}
