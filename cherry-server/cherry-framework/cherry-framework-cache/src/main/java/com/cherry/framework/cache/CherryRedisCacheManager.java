package com.cherry.framework.cache;

import com.cherry.common.constant.CacheConstants;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.cache.RedisCacheManager;
import org.springframework.data.redis.connection.RedisConnectionFactory;

import java.time.Duration;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * redis 模式 CacheManager（§4.1）：auth:token 走 framework-security 的复合 Cache，其余走 RedisCache 委托。
 *
 * <p><b>auth:token</b>：经 {@link CherryRedisCacheConfig} 注入的 {@code authTokenCache}（framework-security 的
 * {@code CompositeTokenCache}，L1 Caffeine 5s + L2 Redis 2h，§4.1）；{@link #getCache(String)} 命中 AUTH_TOKEN 名即返复合 Cache，
 * 不经 RedisCacheManager（避免 RedisCache 把 LoginUser/Invalid 当泛型值序列化丢子类型，§4.2）。
 *
 * <p><b>共享缓存</b>（captcha/idem/loginfail/nonce + 业务 CacheSpec）经 {@link RedisCacheManager} 委托，
 * per-cache TTL（{@code withInitialCacheConfigurations}）+ 默认 1h 兜底（未注册缓存名走此、不永驻，§4.1）；
 * key 前缀 {@code cherry:}（{@code prefixCacheNameWith}）-> {@code cherry:auth:captcha::{key}} 等。
 *
 * <p><b>LOGIN_FAIL 兜底</b>：redis 模式 {@code RedisLoginFailCounter} 直管 {@code StringRedisTemplate}（原子 INCR、不经 Cache 抽象），
 * 此处 LOGIN_FAIL 的 RedisCache 仅同口径 TTL 兜底、实际未被读（保留登记避他处误用、与 caffeine 模式登记对齐）。
 *
 * <p><b>非业务感知</b>：不引用 framework-security 类型（authTokenCache 经 ObjectProvider+@Qualifier 运行期查找、类型为 Spring
 * {@link Cache}），保 framework-cache -> common 的 §3.1 DAG（编译期不依赖 framework-security）。
 */
public class CherryRedisCacheManager implements CacheManager {

    private final Cache authTokenCache;
    private final RedisCacheManager delegate;

    public CherryRedisCacheManager(RedisConnectionFactory connectionFactory,
                                   Cache authTokenCache,
                                   Duration loginFailWindow,
                                   List<CacheSpec> cacheSpecs) {
        this.authTokenCache = authTokenCache;
        RedisCacheConfiguration base = RedisCacheConfiguration.defaultCacheConfig()
                .prefixCacheNameWith(CacheConstants.CACHE_KEY_PREFIX);   // cherry: -> cherry:{cacheName}::{key}
        Map<String, RedisCacheConfiguration> initial = new HashMap<>();
        initial.put(CacheConstants.CAPTCHA, base.entryTtl(Duration.ofMinutes(5)));
        initial.put(CacheConstants.IDEMPOTENT, base.entryTtl(Duration.ofHours(1)));
        initial.put(CacheConstants.LOGIN_FAIL, base.entryTtl(loginFailWindow));
        initial.put(CacheConstants.NONCE, base.entryTtl(Duration.ofMinutes(5)));
        for (CacheSpec spec : cacheSpecs) {
            initial.put(spec.name(), base.entryTtl(spec.ttl()));
        }
        this.delegate = RedisCacheManager.builder(connectionFactory)
                .cacheDefaults(base.entryTtl(Duration.ofHours(1)))   // 默认 1h 兜底
                .withInitialCacheConfigurations(initial)
                .build();
    }

    @Override
    public Cache getCache(String name) {
        if (CacheConstants.AUTH_TOKEN.equals(name)) {
            return authTokenCache;   // 复合 L1+L2（framework-security CompositeTokenCache）
        }
        return delegate.getCache(name);
    }

    @Override
    public Collection<String> getCacheNames() {
        Set<String> names = new LinkedHashSet<>(delegate.getCacheNames());
        names.add(CacheConstants.AUTH_TOKEN);
        return names;
    }
}
