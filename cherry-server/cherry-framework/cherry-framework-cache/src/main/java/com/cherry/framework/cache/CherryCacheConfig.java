package com.cherry.framework.cache;

import com.cherry.common.constant.CacheConstants;
import com.github.benmanes.caffeine.cache.Caffeine;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cache.CacheManager;
import org.springframework.cache.caffeine.CaffeineCacheManager;
import org.springframework.cache.support.NoOpCacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;

import java.time.Duration;
import java.util.List;

/**
 * 缓存管理器（P2 三态，§4.1）。framework-cache **独家**提供 {@link CacheManager}（cherry-admin 排除 Boot
 * {@code CacheAutoConfiguration} 使其为唯一 provider、缺席即 fail-fast，§4.1）。按 {@code spring.cache.type}
 * 三态选**部署模式**：
 * <ul>
 *   <li><b>caffeine</b>（缺省，单实例/dev）：全 Caffeine，per-cache TTL（5 框架缓存）+ 默认 1h 兜底。</li>
 *   <li><b>none</b>（仅测试）：{@link NoOpCacheManager} 关停 {@code @Cacheable}、命令式读恒 miss->DB、
 *       **不返回 null**（对任意 name 返 no-op cache，§4.1）；会话不关停（auth:token 走 DB 兜底）。
 *       但 4 个 cache-only 存储（captcha/idem/loginfail/nonce）静默失效 -> prod 拒（下方守卫）。</li>
 *   <li><b>redis</b>（多实例/prod）：L1 Caffeine(5s) + L2 Redis(2h) 复合 auth:token + 共享缓存走 Redis。
 *       <b>P2a 未实现</b>（见下）；P2b 落地复合 cache + redis fail-fast + L1 驱逐。</li>
 * </ul>
 *
 * <p><b>redis 模式 P2a 占位</b>：复合 cache（L1 Caffeine 5s + L2 Redis 2h、空值缓存 L2 30s/L1 5s、TTL 不变量
 * {@code min(2h, token 剩余寿命)}、跨实例 L1 至 5s 收敛，§4.1/§4.4）较复杂、且本地无 Redis 无法实跑验证。
 * P2a 聚焦 caffeine 模式检查点；{@code type=redis} 显式抛错（fail-fast，非静默退 caffeine），P2b 补全。
 *
 * <p><b>绑定补强</b>：{@code CacheProperties}（{@code spring.cache.*}）本由 Boot {@code CacheAutoConfiguration}
 * 经 {@code @EnableConfigurationProperties} 注册，排除后该 bean 不再注册（§4.1 ⚠）。P2a 经 {@link Value} 直读
 * {@code spring.cache.type}（§4.1 备选口径）、无需 {@code CacheProperties} bean（caffeine/none 不涉 redis/caffeine
 * 子配置）；P2b 落 redis 模式时按需补 {@code @EnableConfigurationProperties(CacheProperties.class)}（届时确认
 * spring-boot-autoconfigure 在 classpath）。
 *
 * <p><b>per-cache TTL</b>（§4.1）：caffeine {@code registerCustomCache(name, Caffeine.newBuilder()
 * .expireAfterWrite(ttl).maximumSize(N).build())}；默认兜底 {@code setCaffeine(...expireAfterWrite(1h)...)}
 * 未注册缓存走默认而非永驻（避"所有缓存名必须登记否则启动失败"重检查）。auth:token caffeine 单层 2h +
 * 命中复检 expiresAt>now（§4.1 TTL 不变量、validateToken 侧）；Invalid 空值 P2a 同 2h（maximumSize 有界、
 * redis 模式 P2b 改 30s/5s）。
 */
@Configuration
public class CherryCacheConfig {

    /** 单实例 caffeine 各缓存条目上限（防无界增长；L1 影子缓存 5s 亦同，§4.1 maximumSize/Weight） */
    private static final long MAX_SIZE = 10_000L;

    @Bean
    CacheManager cacheManager(
            @Value("${spring.cache.type:caffeine}") String cacheType,
            @Value("${cherry.security.login-fail-window:15m}") Duration loginFailWindow,
            List<CacheSpec> cacheSpecs,
            Environment environment) {

        String type = cacheType.trim().toLowerCase();
        return switch (type) {
            case "caffeine" -> buildCaffeine(cacheSpecs, loginFailWindow);
            case "none" -> {
                // §4.1 prod 守卫：none 仅限测试/调试（captcha/idem/loginfail/nonce 静默失效为安全退化）
                if (environment.acceptsProfiles(Profiles.of("prod"))) {
                    throw new IllegalStateException(
                            "spring.cache.type=none 在 prod 禁用（captcha/idem/loginfail/nonce 静默失效、"
                                    + "安全退化，与 §12.3 默认密码拒启同口径）；prod 仅允许 caffeine/redis，§4.1");
                }
                yield new NoOpCacheManager();
            }
            case "redis" -> throw new IllegalStateException(
                    "spring.cache.type=redis：P2a 未实现（caffeine/none 可用），见 §4.1。"
                            + "P2b 落地 L1 Caffeine(5s)+L2 Redis(2h) 复合 auth:token + 共享缓存 Redis + "
                            + "redis 无 RedisConnectionFactory fail-fast + L1 驱逐。");
            default -> throw new IllegalStateException(
                    "不支持的 spring.cache.type=" + cacheType + "（framework-cache 仅支持 caffeine/none/redis，§4.1）");
        };
    }

    /** caffeine 模式：5 框架缓存（per-cache TTL）+ 业务 CacheSpec + 默认 1h 兜底（§4.1） */
    private CacheManager buildCaffeine(List<CacheSpec> cacheSpecs,
                                       Duration loginFailWindow) {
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
