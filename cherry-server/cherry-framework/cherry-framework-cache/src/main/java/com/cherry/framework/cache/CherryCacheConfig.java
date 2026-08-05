package com.cherry.framework.cache;

import org.springframework.cache.CacheManager;
import org.springframework.cache.caffeine.CaffeineCacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 缓存管理器（P1 最小：CaffeineCacheManager bean，§4.1）。
 *
 * <p>P1 仅提供缺省 {@link CaffeineCacheManager}（用户定义 CacheManager bean -> Boot {@code CacheAutoConfiguration}
 * 让步、不再自动创建）。P2 扩为 {@code spring.cache.type} 三态（Caffeine/Redis/none）+ 5 框架缓存
 * （auth:token/captcha/idem/loginfail/openapi:nonce）+ {@code CacheSpec} 贡献机制（业务缓存自贡献、不感知业务），
 * 见 §4.1。P1 不注册具名缓存（按需动态建），避免空缓存干扰。
 */
@Configuration
public class CherryCacheConfig {

    @Bean
    public CacheManager cacheManager() {
        return new CaffeineCacheManager();
    }
}
