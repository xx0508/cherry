package com.cherry.framework.security.ratelimit;

import com.cherry.framework.core.ratelimit.RateLimiter;
import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.BucketConfiguration;
import io.github.bucket4j.distributed.BucketProxy;
import io.github.bucket4j.distributed.proxy.ProxyManager;

import java.nio.charset.StandardCharsets;
import java.time.Duration;

/**
 * Redis 分布式令牌桶限流（§4.3/§6.3，redis 模式）：Lettuce CAS {@link ProxyManager}。
 *
 * <p>每 key 一个 Redis 桶状态（{@code cherry:ratelimit:{key}}），compare-and-swap 原子 {@code tryConsume}，
 * 多实例共享同一桶 -> 真正分布式限流（local 模式各实例独立计数、仅单机防护）。
 *
 * <p>{@link ProxyManager#getProxy(Object, java.util.function.Supplier)}：桶不存在时按 config 初始化、已存在则复用
 * Redis 中的状态（config supplier 仅首次生效，运行期改配额不回溯--与 {@code LocalBucketRateLimiter} 同口径）。
 * 同步 {@link BucketProxy#tryConsume(long)} 阻塞于 Redis CAS（servlet 线程，可接受；filter 为入口限流、及早拒压）。
 *
 * <p>非 {@code @Component}：经 {@link CherryRateLimitRedisConfiguration} 的 {@code @Bean @ConditionalOnProperty(redis)} 注册，
 * 类级 {@code @ConditionalOnClass} 门控使 caffeine/none 模式不加载 bucket4j-lettuce 类型（§4.2）。
 */
public class RedisBucketRateLimiter implements RateLimiter {

    /** Redis key 前缀（{@code cherry:ratelimit:{key}}，{@code key} 已含端点维度如 {@code login:1.2.3.4}）。 */
    private static final String KEY_PREFIX = "cherry:ratelimit:";

    private final ProxyManager<byte[]> proxyManager;

    public RedisBucketRateLimiter(ProxyManager<byte[]> proxyManager) {
        this.proxyManager = proxyManager;
    }

    @Override
    public boolean tryAcquire(String key, int capacity, int refillTokens, Duration refillPeriod) {
        byte[] redisKey = (KEY_PREFIX + key).getBytes(StandardCharsets.UTF_8);
        BucketConfiguration config = BucketConfiguration.builder()
                .addLimit(Bandwidth.builder()
                        .capacity(capacity)
                        .refillIntervally(refillTokens, refillPeriod)
                        .build())
                .build();
        BucketProxy proxy = proxyManager.getProxy(redisKey, () -> config);
        return proxy.tryConsume(1);
    }
}
