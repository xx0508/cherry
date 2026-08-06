package com.cherry.common.constant;

/**
 * 开放接口常量（P5 -> common，§6.4/§8）。
 *
 * <p>开放接口鉴权头名、签名算法、请求属性 key 等。供 {@code framework-openapi} 的 {@code AppAuthFilter} 与
 * 客户端/测试共用；common 纯 JDK，不引 Spring/Servlet（§3.1）。
 *
 * <p><b>签名串（§6.4）</b>：{@code method\npath\ntimestamp\nnonce\nbodyHash} + （带参 GET）排序 query
 * {@code k1=v1&k2=v2}，HMAC-SHA256(app_secret_plain) -> hex；后端 {@code MessageDigest.isEqual} 常量时间比对。
 */
public final class OpenApiConstants {

    private OpenApiConstants() {}

    // ---- 鉴权请求头（§6.4：API Key + HMAC 签名 + 时间戳 + nonce）----
    /** app_key：caller 侧凭证、全局唯一（§5.1） */
    public static final String HEADER_APP_KEY = "X-App-Key";
    /** 时间戳（秒级 epoch；±5min 窗口校验，§6.4） */
    public static final String HEADER_TIMESTAMP = "X-Timestamp";
    /** nonce（高熵随机串；窗口内不可重用，Cache.putIfAbsent 原子去重，§6.4） */
    public static final String HEADER_NONCE = "X-Nonce";
    /** HMAC-SHA256 签名（hex 小写，§6.4） */
    public static final String HEADER_SIGNATURE = "X-Signature";

    // ---- 幂等键头（§8/§10.3）----
    /** 幂等键（客户端生成 UUID；资源型 POST/PUT 去重，Cache.putIfAbsent，§10.3） */
    public static final String HEADER_IDEMPOTENCY_KEY = "Idempotency-Key";

    // ---- 签名算法 ----
    /** HMAC 算法（§6.4 HMAC-SHA256） */
    public static final String HMAC_ALGORITHM = "HmacSHA256";

    // ---- 请求属性 key（AppAuthFilter 解析结果传下游 AuthorizationManager / RateLimitFilter）----
    /** 已解析 appId（sys_app.id，供 OpenApiAuthPort.isAuthorized + 限流 key） */
    public static final String ATTR_APP_ID = "cherry.openapi.appId";
    /** 已解析 tenantId（app.tenantId；冗余 TenantContextHolder，供审计/调试） */
    public static final String ATTR_TENANT_ID = "cherry.openapi.tenantId";

    /** 已解析 per-app QPS 配额（供 RateLimitFilter，§6.4/§10.4） */
    public static final String ATTR_RATE_QPS = "cherry.openapi.rateQps";

    /** 已解析 per-app 日配额（供 RateLimitFilter，§6.4/§10.4） */
    public static final String ATTR_RATE_DAY = "cherry.openapi.rateDay";

    /** 默认时间戳窗口（秒，§6.4 ±5min） */
    public static final long DEFAULT_TIMESTAMP_WINDOW_SECONDS = 300;
}
