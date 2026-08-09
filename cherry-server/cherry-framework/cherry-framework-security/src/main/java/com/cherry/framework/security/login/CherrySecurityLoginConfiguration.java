package com.cherry.framework.security.login;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.cache.CacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.boot.autoconfigure.AutoConfiguration;

/**
 * 登录失败计数器装配（§6.3）：按 {@code spring.cache.type} 确定性分叉，避免 @ConditionalOnMissingBean
 * 跨组件扫描 @Configuration 的评估顺序不确定问题（P2a 教训 #14）。
 *
 * <ul>
 *   <li>caffeine（默认，matchIfMissing）：{@link CaffeineLoginFailCounter} 经 Caffeine 原生 map 原子自增。</li>
 *   <li>none：{@link NoOpLoginFailCounter} 不计数（§4.1 安全退化，prod 守卫已拒启 none）。</li>
 *   <li>redis（P2b-2）：由 redis 装配类提供 {@code RedisLoginFailCounter}
 *       （{@code @ConditionalOnProperty(havingValue="redis")}），此处不注册。</li>
 * </ul>
 */
@AutoConfiguration
public class CherrySecurityLoginConfiguration {

    @Bean
    @ConditionalOnProperty(name = "spring.cache.type", havingValue = "caffeine", matchIfMissing = true)
    public LoginFailCounter caffeineLoginFailCounter(CacheManager cacheManager) {
        return new CaffeineLoginFailCounter(cacheManager);
    }

    @Bean
    @ConditionalOnProperty(name = "spring.cache.type", havingValue = "none")
    public LoginFailCounter noOpLoginFailCounter() {
        return new NoOpLoginFailCounter();
    }
}
