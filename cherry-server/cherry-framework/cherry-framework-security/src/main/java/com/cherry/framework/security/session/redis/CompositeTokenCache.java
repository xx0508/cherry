package com.cherry.framework.security.session.redis;

import com.cherry.common.constant.CacheConstants;
import com.cherry.framework.api.Invalid;
import com.cherry.framework.api.LoginUser;
import com.cherry.framework.api.TokenResult;
import org.springframework.cache.Cache;
import org.springframework.cache.support.SimpleValueWrapper;
import org.springframework.data.redis.core.RedisTemplate;

import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;

/**
 * auth:token 复合缓存（redis 模式，§4.1/§4.4）：L1 本地微缓存 + L2 RedisTemplate。
 *
 * <p><b>L1</b>：手写 {@link ConcurrentHashMap} + per-entry TTL（5s）+ 上限 10000。**不引 Caffeine 类型**
 * （framework-security 无 caffeine 编译依赖，且 P2a 教训 #16：framework-security 引 Caffeine 类型触发
 * jspecify 注解处理 FATAL 级联[APT abort->Lombok/flex-processor 失效]）。5s 微缓存仅吸收热点读、L2 为事实源，
 * 手写 map + 过期条目惰性清除即足；跨实例 L1 至 5s 收敛（§4.4，踢人后他实例 ≤5s 内逐 miss->L2->DB 已 revoked）。
 *
 * <p><b>L2</b>：{@link RedisTemplate}（Jackson 3 序列化 TokenResult，{@code @type} 保子类型，§4.2）。
 * key {@code cherry:auth:token::{tokenId}}（与 RedisCache 的 {@code prefixCacheNameWith("cherry:")}+name+{@code ::}
 * 约定一致，CacheConstants line 注）。
 *
 * <p><b>TTL 不变量</b>（§4.1）：{@link LoginUser} {@code min(2h, expiresAt-now)}（过期前不残留有效主体）；
 * {@link Invalid} 空值缓存 L2 30s / L1 5s（防穿透、踢人后窗口内全实例直返无效、DB 零压）。
 *
 * <p>实现 {@link Cache} 供 {@code CherryRedisCacheManager} 经 {@code @Qualifier("authTokenCache")} 运行期
 * 查找返回（framework-cache 无编译依赖 framework-security，§3.1 DAG）。
 *
 * <p><b>非原子</b>：L1+L2 get/put/evict 非原子（best-effort，§6.3 count/kick 同口径）；evict 做 L1.remove+L2.unlink
 * 两者均发生（顺序无关）。{@code clear()} 仅清 L1（L2 全量清需 SCAN、auth:token 无此调用方，不支持 L2 clear）。
 */
public class CompositeTokenCache implements Cache {

    private static final String NAME = CacheConstants.AUTH_TOKEN;          // "auth:token"
    private static final String L2_KEY_PREFIX =
            CacheConstants.CACHE_KEY_PREFIX + CacheConstants.AUTH_TOKEN + "::";  // cherry:auth:token::

    private static final long L1_MAX_SIZE = 10_000L;
    private static final Duration L1_TTL = Duration.ofSeconds(5);          // LoginUser L1
    private static final Duration L2_TTL_MAX = Duration.ofHours(2);        // LoginUser L2 上限
    private static final Duration INVALID_L1_TTL = Duration.ofSeconds(5);
    private static final Duration INVALID_L2_TTL = Duration.ofSeconds(30);

    private final RedisTemplate<String, TokenResult> redisTemplate;
    private final ConcurrentHashMap<String, L1Entry> l1 = new ConcurrentHashMap<>();

    /** L1 条目：值 + 过期时刻（惰性过期，get 时清、put 时按 TTL 算） */
    private record L1Entry(TokenResult value, long expiresAtMillis) {
        boolean isExpired() {
            return System.currentTimeMillis() >= expiresAtMillis;
        }
    }

    public CompositeTokenCache(RedisTemplate<String, TokenResult> redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    private static String l2Key(String tokenId) {
        return L2_KEY_PREFIX + tokenId;
    }

    private void putL1(String tokenId, TokenResult value, Duration ttl) {
        if (ttl.isZero() || ttl.isNegative()) {
            return;
        }
        if (l1.size() >= L1_MAX_SIZE) {
            // 粗驱逐：先清过期条目；仍满则整体清空（微缓存、5s 自愈，可接受）
            l1.values().removeIf(L1Entry::isExpired);
            if (l1.size() >= L1_MAX_SIZE) {
                l1.clear();
            }
        }
        l1.put(tokenId, new L1Entry(value, System.currentTimeMillis() + ttl.toMillis()));
    }

    @Override
    public String getName() {
        return NAME;
    }

    @Override
    public Object getNativeCache() {
        return this;
    }

    @Override
    public ValueWrapper get(Object key) {
        if (!(key instanceof String tokenId)) {
            return null;
        }
        // L1
        L1Entry e = l1.get(tokenId);
        if (e != null) {
            if (e.isExpired()) {
                l1.remove(tokenId, e);
            } else {
                return new SimpleValueWrapper(e.value());
            }
        }
        // L2
        TokenResult v = redisTemplate.opsForValue().get(l2Key(tokenId));
        if (v == null) {
            return null;   // miss -> 调方（TokenService.validateToken）回落 DB 重建
        }
        // 回填 L1（LoginUser 用 min(L1_TTL, 剩余)；Invalid 用 5s）
        putL1(tokenId, v, v instanceof LoginUser lu ? minDuration(L1_TTL, remainingOf(lu)) : INVALID_L1_TTL);
        return new SimpleValueWrapper(v);
    }

    @Override
    @SuppressWarnings("unchecked")
    public <T> T get(Object key, Class<T> type) {
        ValueWrapper w = get(key);
        if (w == null || w.get() == null) {
            return null;
        }
        Object v = w.get();
        if (!type.isInstance(v)) {
            throw new IllegalStateException(
                    "auth:token 缓存值类型不符：期望 " + type.getName() + "、实际 " + v.getClass().getName());
        }
        return (T) v;
    }

    @Override
    public <T> T get(Object key, Callable<T> valueLoader) {
        ValueWrapper w = get(key);
        if (w != null) {
            Object v = w.get();
            if (v == null) {
                return null;
            }
            @SuppressWarnings("unchecked") T cached = (T) v;
            return cached;
        }
        // miss -> load + put（auth:token 为命令式驱动、无 @Cacheable 调用方，此分支仅接口合规）
        T value;
        try {
            value = valueLoader.call();
        } catch (Exception ex) {
            throw new Cache.ValueRetrievalException(key, valueLoader, ex);
        }
        if (value != null) {
            put(key, value);
        }
        return value;
    }

    @Override
    public void put(Object key, Object value) {
        if (!(key instanceof String tokenId) || !(value instanceof TokenResult tr)) {
            return;
        }
        String rk = l2Key(tokenId);
        if (tr instanceof LoginUser lu) {
            Duration remaining = remainingOf(lu);
            if (remaining.isZero() || remaining.isNegative()) {
                return;   // 已过期主体不缓存（validateToken 走 Invalid(EXPIRED) 路径，不应到此）
            }
            Duration l2ttl = minDuration(L2_TTL_MAX, remaining);
            redisTemplate.opsForValue().set(rk, lu, l2ttl);
            putL1(tokenId, lu, minDuration(L1_TTL, remaining));
        } else if (tr instanceof Invalid inv) {
            redisTemplate.opsForValue().set(rk, inv, INVALID_L2_TTL);
            putL1(tokenId, inv, INVALID_L1_TTL);
        } else {
            // 未知子类型（不应发生，sealed 仅 LoginUser|Invalid）：兜底 L2 TTL 上限
            redisTemplate.opsForValue().set(rk, tr, L2_TTL_MAX);
            putL1(tokenId, tr, L1_TTL);
        }
    }

    @Override
    public void evict(Object key) {
        if (!(key instanceof String tokenId)) {
            return;
        }
        l1.remove(tokenId);
        redisTemplate.unlink(l2Key(tokenId));   // UNLINK（异步删、不阻塞 evict 路径）
    }

    @Override
    public void clear() {
        // L1 即清；L2 全量清需 SCAN（auth:token 无 clear 调用方，不支持，用 evict(tokenId) 逐条）
        l1.clear();
    }

    // ---- TTL 不变量辅助 ----

    private static Duration remainingOf(LoginUser lu) {
        Instant exp = lu.expiresAt();
        if (exp == null) {
            return L2_TTL_MAX;
        }
        return Duration.between(Instant.now(), exp);
    }

    private static Duration minDuration(Duration a, Duration b) {
        return (b == null || b.isNegative() || b.compareTo(a) > 0) ? a : b;
    }
}
