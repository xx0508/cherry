package com.cherry.framework.security.ratelimit;

import com.cherry.framework.core.ratelimit.RateLimiter;
import io.github.bucket4j.redis.lettuce.Bucket4jLettuce;
import io.github.bucket4j.redis.lettuce.cas.LettuceBasedProxyManager;
import io.lettuce.core.AbstractRedisClient;
import io.lettuce.core.RedisClient;
import io.lettuce.core.cluster.RedisClusterClient;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;

/**
 * redis 模式分布式限流装配（§4.3，P2b-2）。
 *
 * <p><b>类级隔离</b>（§4.2/§4.3）：{@code @ConditionalOnClass(LettuceBasedProxyManager)} + {@code @ConditionalOnProperty(redis)}
 * 双重门控。caffeine/none 模式下整个 {@code @Configuration} 不加载 -> 不触发 bucket4j-lettuce/Lettuce 类加载
 * （per-bean {@code @ConditionalOnClass} 挂在总装配 @Configuration 上阻不住外层反射内省 @Bean 方法签名时的类型加载失败，须类级，§4.2 连带坑）。
 *
 * <p><b>装配偏离</b>（PLAN §3.1 DAG）：bucket4j-lettuce/redis-common 原属 framework-cache（PLAN §line82/192），
 * 但 framework-cache 仅依赖 common（见 framework-cache/pom），无法引用 framework-core 的 {@link RateLimiter} SPI；
 * 故 redis 限流实现 + bucket4j-lettuce/redis-common 依赖 co-locate 于 framework-security（已依赖 framework-core + 持 redis）。
 * framework-cache 仅保留 spring-boot-starter-data-redis optional（供 RedisCacheManager）。
 *
 * <ul>
 *   <li>{@link LettuceBasedProxyManager}：经 {@link LettuceConnectionFactory#getNativeClient()} 取底层
 *       {@link AbstractRedisClient}（standalone -> {@link RedisClient}、cluster -> {@link RedisClusterClient}），
 *       {@link Bucket4jLettuce#casBasedBuilder} 建造；K=byte[]，key 经 UTF-8 编码。bucket4j 自管其 Redis 连接
 *       （经 client 派生），随 Spring {@link LettuceConnectionFactory}（DisposableBean）shutdown 关闭。</li>
 *   <li>{@link RedisBucketRateLimiter}：实现 {@link RateLimiter}，redis 模式接管
 *       （local 配置仅在 caffeine/none 注册，三模式确定性单 bean）。</li>
 * </ul>
 */
@AutoConfiguration
@ConditionalOnClass(LettuceBasedProxyManager.class)
@ConditionalOnProperty(name = "spring.cache.type", havingValue = "redis")
public class CherryRateLimitRedisConfiguration {

    /**
     * bucket4j Lettuce CAS ProxyManager（K=byte[]）。
     *
     * <p>取底层 {@link AbstractRedisClient}：admin 经 spring-boot-starter-data-redis（Lettuce）默认装配
     * {@link LettuceConnectionFactory}；standalone（单点）-> {@link RedisClient}、cluster -> {@link RedisClusterClient}，
     * {@link Bucket4jLettuce#casBasedBuilder} 各有重载（返 {@code LettuceBasedProxyManagerBuilder<byte[]>}）。
     */
    @Bean
    public LettuceBasedProxyManager<byte[]> bucket4jProxyManager(RedisConnectionFactory connectionFactory) {
        if (!(connectionFactory instanceof LettuceConnectionFactory lcf)) {
            throw new IllegalStateException(
                    "bucket4j 分布式限流需 Lettuce 连接工厂，实得: " + connectionFactory.getClass().getName());
        }
        AbstractRedisClient client = lcf.getNativeClient();
        // getNativeClient() 连接工厂未就绪时可能返 null；防御兜底（SpotBugs NP_NULL，避免末行 client.getClass() NPE）
        if (client == null) {
            throw new IllegalStateException(
                    "bucket4j 分布式限流需已初始化的 Lettuce 原生客户端，实得 null（连接工厂未就绪？）");
        }
        if (client instanceof RedisClient rc) {
            return Bucket4jLettuce.casBasedBuilder(rc).build();
        }
        if (client instanceof RedisClusterClient rcc) {
            return Bucket4jLettuce.casBasedBuilder(rcc).build();
        }
        throw new IllegalStateException("Unsupported Redis client type for bucket4j: " + client.getClass().getName());
    }

    @Bean
    public RateLimiter redisBucketRateLimiter(LettuceBasedProxyManager<byte[]> proxyManager) {
        return new RedisBucketRateLimiter(proxyManager);
    }
}
