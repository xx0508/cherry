package com.cherry.framework.core.ratelimit;

import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;

import java.time.Duration;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 单机令牌桶限流（§4.3/§6.3，caffeine/none 模式）：bucket4j-core {@link Bucket} + per-key {@link ConcurrentHashMap}。
 *
 * <p>首调 {@code computeIfAbsent} 按 (capacity, refillTokens, refillPeriod) 建桶并缓存；后续同 key 复用已建桶
 * （同 key 即同端点+同 IP、配额固定；运行期改配额不回溯已建桶--best-effort）。
 * {@link Bucket#tryConsume(long)} 线程安全（bucket4j 内部 CAS），无需外层锁。
 *
 * <p><b>无逐出</b>：buckets map 无 TTL/容量上限，per-IP 桶常驻；单机 dev/测试 IP 受限可接受。
 * 生产多 IP 场景应走 redis 模式（{@code RedisBucketRateLimiter}，Redis 承桶状态）。
 *
 * <p>非 {@code @Component}：经 {@link CherryRateLimitLocalConfiguration} 的 {@code @Bean @ConditionalOnProperty}
 * 注册（caffeine matchIfMissing + none），避 {@code @ConditionalOnMissingBean} 扫描期不确定（P2a 教训 #14）。
 */
public class LocalBucketRateLimiter implements RateLimiter {

    private final ConcurrentHashMap<String, Bucket> buckets = new ConcurrentHashMap<>();

    @Override
    public boolean tryAcquire(String key, int capacity, int refillTokens, Duration refillPeriod) {
        Bucket bucket = buckets.computeIfAbsent(key, k ->
                Bucket.builder()
                        .addLimit(Bandwidth.builder()
                                .capacity(capacity)
                                .refillIntervally(refillTokens, refillPeriod)
                                .build())
                        .build());
        return bucket.tryConsume(1);
    }
}
