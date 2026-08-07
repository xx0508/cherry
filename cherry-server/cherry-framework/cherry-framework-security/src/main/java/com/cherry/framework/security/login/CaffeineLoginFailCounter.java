package com.cherry.framework.security.login;

import java.time.Duration;

import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;

import com.cherry.common.constant.CacheConstants;

/**
 * caffeine 模式登录失败计数（§6.3）：经 Spring Cache 抽象（{@code get/put/evict}）+ 单例 {@code synchronized} 自增，
 * <b>不直接引用 Caffeine 类型</b>（framework-security 无 caffeine 编译依赖，§3.1 DAG：security -> api/core/common，
 * 非 framework-cache；caffeine 经 framework-cache 在运行期提供 CaffeineCache 实现即可）。
 *
 * <p>§6.3 原文「ConcurrentMap.compute 原子自增」：本实现以单例锁达成等价原子性（登录失败为低频路径，粗锁无碍）。
 * TTL 由 {@link CacheConstants#LOGIN_FAIL} 缓存注册的 {@code expireAfterWrite(login-fail-window)} 承载；
 * {@code put} 在 caffeine 下重置 TTL（滑动窗口，活跃攻击者窗口随之滑动、仍达阈值，可接受）。
 *
 * <p><b>非 CaffeineCache 运行期仍可用</b>：none 模式下 {@code NoOpCacheManager} 返回的 no-op cache 使
 * {@code get} 恒 null（计数恒 0 -> captcha 升级失效，§4.1 安全退化）；本类亦注册于 caffeine 模式，none 由
 * {@link NoOpLoginFailCounter} 接管。redis 模式由 P2b-2 {@code RedisLoginFailCounter}（RedisTemplate 原子 increment）接管。
 *
 * <p>为何不 {@code @Component @ConditionalOnMissingBean}：@ConditionalOnMissingBean 在组件扫描的 @Component 上不可靠
 * （扫描期评估，P2a 教训 #14）；故本类为普通类，经 @Configuration 的 {@code @Bean @ConditionalOnProperty} 注册。
 */
public class CaffeineLoginFailCounter implements LoginFailCounter {

    private final Cache loginFailCache;

    public CaffeineLoginFailCounter(CacheManager cacheManager) {
        this.loginFailCache = cacheManager.getCache(CacheConstants.LOGIN_FAIL);
    }

    @Override
    public synchronized int incrementAndGet(String key, Duration ttl) {
        // 单例锁原子自增（低频路径，粗锁无碍）；ttl 由缓存注册承载（caffeine expireAfterWrite），此处不用
        int next = get(key) + 1;
        loginFailCache.put(key, next);
        return next;
    }

    @Override
    public int get(String key) {
        Cache.ValueWrapper w = loginFailCache.get(key);
        if (w == null) {
            return 0;
        }
        // 取一次局部变量：避免 SpotBugs NP_NULL_ON_SOME_PATH_FROM_RETURN_VALUE 误判 w.get() 二次调用
        Object v = w.get();
        if (v == null) {
            return 0;
        }
        return (Integer) v;
    }

    @Override
    public void clear(String key) {
        loginFailCache.evict(key);
    }
}
