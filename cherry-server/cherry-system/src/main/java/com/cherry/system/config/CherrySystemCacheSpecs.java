package com.cherry.system.config;

import com.cherry.framework.cache.CacheSpec;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

/**
 * 业务缓存 TTL 自贡献（§4.1）。cherry-system 的 dict/config 各贡献一个 {@link CacheSpec} bean，
 * framework-cache 收集并按名注册到 Caffeine（per-cache TTL）/ Redis 后端。
 *
 * <p>v1 dict/config 为 {@code local-only} 语义（即便 redis 模式亦本地、跨实例至 TTL 收敛，§4.1/§10.2）；
 * {@code local-only} 标记留后扩展，当前 CacheSpec 仅 {@code name + ttl}。
 *
 * <p>TTL 口径：dict 参考数据较静态（2h）、config 业务可调项较动态（30m）；二者均经 {@code refreshCache}
 * 主动驱逐本实例（§10.2），跨实例至 TTL 收敛（站点标题/Logo 等展示类可接受 UX 级延迟）。
 */
@Configuration
public class CherrySystemCacheSpecs {

    /** 字典数据缓存（按 dict_type 索引 List<SysDictData>） */
    @Bean
    public CacheSpec dictCacheSpec() {
        return new CacheSpec("dict", Duration.ofHours(2));
    }

    /** 参数配置缓存（按 config_key 索引值） */
    @Bean
    public CacheSpec configCacheSpec() {
        return new CacheSpec("config", Duration.ofMinutes(30));
    }
}
