package com.cherry.framework.security.login;

import java.time.Duration;

/**
 * 登录失败计数 SPI（§6.3 渐进摩擦：超 {@code cherry.security.login-fail-threshold} 升级强制 captcha）。
 *
 * <p>计数必须原子自增且按 key 设 TTL=失败窗口；实现按缓存模式分叉：
 * <ul>
 *   <li>caffeine：经 Caffeine 原生 {@code ConcurrentMap.compute} 原子自增，TTL 由缓存注册的
 *       {@code expireAfterWrite(login-fail-window)} 承载（§6.3「caffeine 模式经 ConcurrentMap.compute 原子自增」）。</li>
 *   <li>redis（P2b-2）：{@code RedisTemplate.opsForValue().increment} 原子自增 + 首次自增时 {@code expire} 设窗口（§6.3）。</li>
 *   <li>none：不计数（恒返回 0）-> captcha 升级失效，与 §4.1「none 关停 loginfail」安全退化同口径。</li>
 * </ul>
 *
 * <p>分叉 SPI 而非直注 CacheManager：redis 模式的原子自增须绕过 Spring Cache 抽象（无原生 increment），
 * 直管 RedisTemplate（§6.3）；caffeine 须取 CaffeineCache 原生 map。两者实现路径不同，故抽 SPI。
 */
public interface LoginFailCounter {

    /** 原子自增并返回自增后计数；{@code ttl} 仅 redis 模式首次自增时生效（caffeine TTL 由注册承载）。 */
    int incrementAndGet(String key, Duration ttl);

    /** 读取当前计数（不自增）。 */
    int get(String key);

    /** 登录成功后清零（evict）。 */
    void clear(String key);
}
