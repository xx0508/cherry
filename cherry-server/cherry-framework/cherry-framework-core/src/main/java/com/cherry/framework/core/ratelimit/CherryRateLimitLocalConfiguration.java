package com.cherry.framework.core.ratelimit;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.boot.autoconfigure.AutoConfiguration;

/**
 * 单机限流装配（§4.1/§6.3）：caffeine（默认 matchIfMissing）+ none 模式共用 {@link LocalBucketRateLimiter}。
 * redis 模式由 framework-security 的 {@code CherryRateLimitRedisConfiguration} 注册 {@code RedisBucketRateLimiter}
 * （{@code @ConditionalOnProperty(redis)}，此处不注册，避两 bean 冲突）。
 *
 * <p><b>none 模式仍启用单机限流</b>（与 {@code LoginFailCounter} 的 none=NoOp 不同口径）：
 * {@code LoginFailCounter} 依赖 {@code CacheManager}，none 下 {@code NoOpCacheManager} 使计数恒 0 故须 NoOp；
 * 限流直管 bucket4j-core {@link io.github.bucket4j.Bucket}（不依赖缓存抽象），none 下功能正常。
 *
 * <p>两个 {@code @Bean} 方法返同实现但按 {@code spring.cache.type} 确定性二选一（caffeine matchIfMissing 含默认场景、
 * none 显式）；不能用单一 {@code @ConditionalOnProperty} 覆盖两者（{@code havingValue} 仅取一值）。
 */
@AutoConfiguration
public class CherryRateLimitLocalConfiguration {

    @Bean
    @ConditionalOnProperty(name = "spring.cache.type", havingValue = "caffeine", matchIfMissing = true)
    public RateLimiter localCaffeineRateLimiter() {
        return new LocalBucketRateLimiter();
    }

    @Bean
    @ConditionalOnProperty(name = "spring.cache.type", havingValue = "none")
    public RateLimiter localNoneRateLimiter() {
        return new LocalBucketRateLimiter();
    }
}
