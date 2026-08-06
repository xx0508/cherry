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

    /**
     * 开放接口 app 凭证缓存（P5，§3.3/§6.4）。
     *
     * <p>缓存含密文 {@code app_secret} 的 {@code AppCredential} 记录、TTL 10min；<b>非 local-only</b>
     * （app_secret 轮换/改密驱逐为安全相关、redis 模式走 Redis 共享令跨实例即时，§3.3）。明文仅瞬时解密、不入缓存。
     */
    @Bean
    public CacheSpec openapiCredentialCacheSpec() {
        return new CacheSpec("openapi:credential", Duration.ofMinutes(10));
    }
}
