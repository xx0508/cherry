package com.cherry.framework.cache;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.boot.autoconfigure.AutoConfigureBefore;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.util.Assert;

import java.time.Duration;
import java.util.List;

/**
 * redis 模式 CacheManager 装配（§4.1，P2b-2）。
 *
 * <p><b>类级隔离</b>（§4.2/§4.3 教训）：{@code @ConditionalOnClass(RedisConnectionFactory)} + {@code @ConditionalOnProperty(redis)}
 * 双重门控。{@link RedisConnectionFactory} / {@link org.springframework.data.redis.cache.RedisCacheManager} 等 Redis 类型仅出现在
 * 本类（类级门控下才加载），**不进** {@link CherryCacheConfig}（caffeine/none 模式恒加载、其 @Bean 方法签名不可引 Redis 类型，
 * 否则外层反射内省方法签名时类型加载失败，§4.2 连带坑）。admin 经 {@code spring-boot-starter-data-redis}（非 optional）使
 * RedisConnectionFactory 始终在 classpath；{@code spring.cache.type=redis} 时本配置激活。
 *
 * <p><b>fail-fast</b>（§4.1）：redis 模式须 (a) RedisConnectionFactory 在场（admin 引 redis starter、RedisAutoConfiguration 装配；
 * 缺则注入失败 NoSuchBeanDefinition）；(b) framework-security 提供 {@code authTokenCache} bean（CompositeTokenCache）；
 * 后者经 {@code Assert.notNull} 显式断言（间接保护变显式，§4.1）。
 */
@AutoConfigureBefore(name = "org.springframework.boot.cache.autoconfigure.CacheAutoConfiguration")
@AutoConfiguration
@ConditionalOnClass(RedisConnectionFactory.class)
@ConditionalOnProperty(name = "spring.cache.type", havingValue = "redis")
public class CherryRedisCacheConfig {

    @Bean
    CacheManager redisCacheManager(
            RedisConnectionFactory connectionFactory,
            @Qualifier("authTokenCache") ObjectProvider<Cache> authTokenCacheProvider,
            @Value("${cherry.security.login-fail-window:15m}") Duration loginFailWindow,
            List<CacheSpec> cacheSpecs) {
        // fail-fast：framework-security 的 CompositeTokenCache（@Bean("authTokenCache")）必须在场；缺即启动报错
        Cache authTokenCache = authTokenCacheProvider.getIfAvailable();
        Assert.notNull(authTokenCache,
                "redis 模式须 framework-security 的 authTokenCache bean（CompositeTokenCache）；缺即 fail-fast，§4.1");
        return new CherryRedisCacheManager(connectionFactory, authTokenCache, loginFailWindow, cacheSpecs);
    }
}
