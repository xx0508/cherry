package com.cherry.common.constant;

/**
 * 缓存相关常量（P2 -> common，§4.1/§4.3）。
 *
 * <p>框架 5 缓存名（{@link #AUTH_TOKEN}/{@link #CAPTCHA}/{@link #IDEMPOTENT}/{@link #LOGIN_FAIL}/{@link #NONCE}）
 * 在 {@code framework-cache} 的自定义 CacheManager 按名配 TTL；security/openapi 等经此常量引用、
 * 不依赖 framework-cache（§3.1）。redis 模式经 {@link #CACHE_KEY_PREFIX} 前缀化 -> {@code cherry:auth:token::{tokenId}} 等。
 *
 * <p>反向索引（Redis SET，非 Cache、由 framework-security 的 RedisTemplate 直管，§4.2）：
 * {@code cherry:auth:user_tokens:{userId}} = {@link #CACHE_KEY_PREFIX} + {@link #AUTH_USER_TOKENS} + ":" + userId。
 */
public final class CacheConstants {

    private CacheConstants() {}

    /** Redis key 统一前缀（§4.3：默认 {@code cherry:}，配置 {@code cherry.cache.key-prefix} 覆盖；caffeine 模式无害） */
    public static final String CACHE_KEY_PREFIX = "cherry:";

    // ---- 框架 5 缓存名（§4.1）----

    /** access token 复合缓存：caffeine 单层(2h) / redis L1 Caffeine(5s)+L2 Redis(2h)；值=LoginUser|Invalid，§4.1 */
    public static final String AUTH_TOKEN = "auth:token";

    /** 验证码：5min、校验即 evict（单次消费、成败均清防同码暴力，§4.1） */
    public static final String CAPTCHA = "auth:captcha";

    /** 幂等：v1 固定 TTL（1~6h，framework-cache 注册）；Cache.putIfAbsent 去重，§4.1/§10.3 */
    public static final String IDEMPOTENT = "idem";

    /** 登录失败计数：TTL=失败窗口（cherry.security.login-fail-window，如 15min），超 N 次升级强制 captcha，§4.1/§6.3 */
    public static final String LOGIN_FAIL = "auth:loginfail";

    /** 开放接口已用 nonce：TTL=时间戳窗口(±5min)防重放，Cache.putIfAbsent 原子 check-and-set，§4.1/§6.4（P5 始消费） */
    public static final String NONCE = "openapi:nonce";

    /** 开放接口 app 凭证缓存（cherry-system 贡献 CacheSpec、TTL 10min；缓存密文记录、非 local-only，§3.3/§6.4） */
    public static final String OPENAPI_CREDENTIAL = "openapi:credential";

    // ---- 反向索引（Redis SET，§4.2）----

    /** 踢人反向索引 key 前缀：{@code cherry:auth:user_tokens:{userId}}（SADD/SREM/SMEMBERS，redis 模式） */
    public static final String AUTH_USER_TOKENS = "auth:user_tokens";
}
