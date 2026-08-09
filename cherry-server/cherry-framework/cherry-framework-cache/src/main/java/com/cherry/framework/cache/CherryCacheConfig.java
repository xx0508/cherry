package com.cherry.framework.cache;

import com.cherry.common.constant.CacheConstants;
import com.github.benmanes.caffeine.cache.Caffeine;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.cache.CacheManager;
import org.springframework.cache.caffeine.CaffeineCacheManager;
import org.springframework.cache.support.NoOpCacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.boot.autoconfigure.AutoConfigureBefore;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;

import java.time.Duration;
import java.util.List;

/**
 * 缓存管理器（P2 三态，§4.1）。framework-cache **独家**提供 {@link CacheManager}（cherry-admin 排除 Boot
 * {@code CacheAutoConfiguration} 使其为唯一 provider、缺席即 fail-fast，§4.1）。按 {@code spring.cache.type}
 * 三态选**部署模式**，每态独立 @Bean + {@code @ConditionalOnProperty}（避 redis 类型进恒加载 @Bean 方法签名
 * 致非 redis 消费者类型加载失败，§4.2 连带坑；redis 装配移 {@link CherryRedisCacheConfig} 类级隔离）：
 * <ul>
 *   <li><b>caffeine</b>（缺省，单实例/dev）：{@link #caffeineCacheManager}，全 Caffeine，per-cache TTL（5 框架缓存）+ 默认 1h 兜底。</li>
 *   <li><b>none</b>（仅测试）：{@link #noneCacheManager}，{@link NoOpCacheManager} 关停 {@code @Cacheable}、命令式读恒 miss->DB、
 *       **不返回 null**（对任意 name 返 no-op cache，§4.1）；会话不关停（auth:token 走 DB 兜底）。
 *       但 4 个 cache-only 存储（captcha/idem/loginfail/nonce）静默失效 -> prod 拒（下方守卫）。</li>
 *   <li><b>redis</b>（多实例/prod）：{@link CherryRedisCacheConfig}（类级 {@code @ConditionalOnClass}+{@code @ConditionalOnProperty}），
 *       L1 Caffeine(5s) + L2 Redis(2h) 复合 auth:token（{@link CherryRedisCacheManager}）+ 共享缓存走 Redis。</li>
 * </ul>
 *
 * <p><b>绑定补强</b>：{@code CacheProperties}（{@code spring.cache.*}）本由 Boot {@code CacheAutoConfiguration}
 * 经 {@code @EnableConfigurationProperties} 注册，排除后该 bean 不再注册（§4.1 ⚠）。caffeine/none 经 {@link Value} 直读
 * {@code spring.cache.type}（§4.1 备选口径）、无需 {@code CacheProperties} bean；redis 模式同口径（{@link CherryRedisCacheConfig}）。
 *
 * <p><b>per-cache TTL</b>（§4.1）：caffeine {@code registerCustomCache(name, Caffeine.newBuilder()
 * .expireAfterWrite(ttl).maximumSize(N).build())}；默认兜底 {@code setCaffeine(...expireAfterWrite(1h)...)}
 * 未注册缓存走默认而非永驻（避"所有缓存名必须登记否则启动失败"重检查）。auth:token caffeine 单层 2h +
 * 命中复检 expiresAt>now（§4.1 TTL 不变量、validateToken 侧）；Invalid 空值同 2h（maximumSize 有界、
 * redis 模式 L2 30s/L1 5s，{@link CherryRedisCacheManager}）。
 */
@AutoConfigureBefore(name = "org.springframework.boot.cache.autoconfigure.CacheAutoConfiguration")
@AutoConfiguration
public class CherryCacheConfig {

    /** 单实例 caffeine 各缓存条目上限（防无界增长；L1 影子缓存 5s 亦同，§4.1 maximumSize/Weight） */
    private static final long MAX_SIZE = 10_000L;

    /** caffeine 模式（缺省）：5 框架缓存（per-cache TTL）+ 业务 CacheSpec + 默认 1h 兜底（§4.1） */
    @Bean
    @ConditionalOnProperty(name = "spring.cache.type", havingValue = "caffeine", matchIfMissing = true)
    CacheManager caffeineCacheManager(
            @Value("${cherry.security.login-fail-window:15m}") Duration loginFailWindow,
            List<CacheSpec> cacheSpecs) {
        return buildCaffeine(cacheSpecs, loginFailWindow);
    }

    /** none 模式（仅测试/调试）：NoOpCacheManager；prod 守卫拒启（captcha/idem/loginfail/nonce 静默失效为安全退化，§4.1） */
    @Bean
    @ConditionalOnProperty(name = "spring.cache.type", havingValue = "none")
    CacheManager noneCacheManager(Environment environment) {
        if (environment.acceptsProfiles(Profiles.of("prod"))) {
            throw new IllegalStateException(
                    "spring.cache.type=none 在 prod 禁用（captcha/idem/loginfail/nonce 静默失效、"
                            + "安全退化，与 §12.3 默认密码拒启同口径）；prod 仅允许 caffeine/redis，§4.1");
        }
        return new NoOpCacheManager();
    }

    private static CacheManager buildCaffeine(List<CacheSpec> cacheSpecs, Duration loginFailWindow) {
        CaffeineCacheManager mgr = new CaffeineCacheManager();
        // 5 框架缓存（§4.1）
        mgr.registerCustomCache(CacheConstants.AUTH_TOKEN,
                Caffeine.newBuilder().expireAfterWrite(Duration.ofHours(2)).maximumSize(MAX_SIZE).build());
        mgr.registerCustomCache(CacheConstants.CAPTCHA,
                Caffeine.newBuilder().expireAfterWrite(Duration.ofMinutes(5)).maximumSize(MAX_SIZE).build());
        mgr.registerCustomCache(CacheConstants.IDEMPOTENT,
                Caffeine.newBuilder().expireAfterWrite(Duration.ofHours(1)).maximumSize(MAX_SIZE).build());   // v1 1~6h 固定
        mgr.registerCustomCache(CacheConstants.LOGIN_FAIL,
                Caffeine.newBuilder().expireAfterWrite(loginFailWindow).maximumSize(MAX_SIZE).build()); // §6.3 cherry.security.login-fail-window
        mgr.registerCustomCache(CacheConstants.NONCE,
                Caffeine.newBuilder().expireAfterWrite(Duration.ofMinutes(5)).maximumSize(MAX_SIZE).build());  // 时间戳窗口 ±5min
        // 业务缓存（P3 dict/config 自贡献 CacheSpec）
        for (CacheSpec spec : cacheSpecs) {
            mgr.registerCustomCache(spec.name(),
                    Caffeine.newBuilder().expireAfterWrite(spec.ttl()).maximumSize(MAX_SIZE).build());
        }
        // 默认 TTL 兜底（未注册缓存名走此、不永驻，§4.1）
        mgr.setCaffeine(Caffeine.newBuilder().expireAfterWrite(Duration.ofHours(1)).maximumSize(MAX_SIZE));
        return mgr;
    }
}
