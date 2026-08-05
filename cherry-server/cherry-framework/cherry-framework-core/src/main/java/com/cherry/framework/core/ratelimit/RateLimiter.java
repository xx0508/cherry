package com.cherry.framework.core.ratelimit;

import java.time.Duration;

/**
 * 限流 SPI（§4.3/§6.3，P2b-2）：per-IP 令牌桶 {@code tryConsume(1)}。
 *
 * <p>{@code key} 由调用方拼端点维度（如 {@code "login:1.2.3.4"}），{@code capacity/refillTokens/refillPeriod}
 * 决定该 key 桶配额（§6.3 各端点可独立配，{@code cherry.security.rate-limit.{login,captcha,refresh}}）。
 * 首次按配额建桶、后续同 key 复用（配额运行期变更不回溯已建桶--限流为 best-effort，可接受）。
 *
 * <p>实现按缓存模式分叉（与 {@code LoginFailCounter} 同口径，{@code spring.cache.type}）：
 * <ul>
 *   <li>caffeine（默认）/ none：{@link LocalBucketRateLimiter} bucket4j-core 单机令牌桶（per-key {@code ConcurrentHashMap}）。</li>
 *   <li>redis：{@code RedisBucketRateLimiter}（framework-security）Lettuce CAS 分布式令牌桶（Redis key {@code cherry:ratelimit:{key}}）。</li>
 * </ul>
 *
 * <p>抽 SPI 而非直注 Bucket：local（{@code ConcurrentHashMap}+{@code Bucket}）与 redis（{@code ProxyManager}+{@code BucketProxy}）
 * 两套建桶/取桶路径不同，故抽象；调用方（{@code RateLimitFilter}）只面对 {@code tryAcquire}，按缓存模式自动取 local/redis 实现。
 */
public interface RateLimiter {

    /**
     * 尝试消耗 1 个令牌。
     *
     * @param key           已含端点维度的桶 key（如 {@code "login:1.2.3.4"}）
     * @param capacity      桶容量（最大突发请求数）
     * @param refillTokens  每 {@code refillPeriod} 补充的令牌数
     * @param refillPeriod  补充周期
     * @return {@code true}=放行（已消耗 1 令牌）；{@code false}=限流（桶空、拒当前请求）
     */
    boolean tryAcquire(String key, int capacity, int refillTokens, Duration refillPeriod);
}
