package com.cherry.framework.api;

import java.util.Optional;

/**
 * 开放接口 app 凭证（P5 -> framework-api，§3.3/§6.4）。纯 Java record、仅依赖 common。
 *
 * <p>由 {@link AppCredentialPort#lookup(String)} 返回，供 {@code framework-openapi} 的 {@code AppAuthFilter}
 * 校验 HMAC 签名 + 取限流配额（{@link #rateQps()}/{@link #rateDay()}）+ 切租户/审计。
 *
 * <p><b>app_secret 口径（§3.3）</b>：at-rest AES-GCM 可逆加密（非哈希不可逆--HMAC 需明文重算）。
 * 缓存（{@code openapi:credential}）存<b>含密文</b>的记录（密钥轮换即时性，§3.3）；{@code AppCredentialPort}
 * 返回时<b>瞬时解密为明文</b>（不入缓存）。故 {@link #appSecret()} 在缓存态为密文、在 {@code lookup} 返回态为明文；
 * port impl 调 {@link #withDecryptedSecret(String)} 置换明文后返回。
 *
 * <p>{@code appId} 为 {@code sys_app.id}（BIGINT 雪花、全局唯一，§5.1）--供 {@code OpenApiAuthPort.isAuthorized}
 * 与 app 作用域 {@link UserContext} 的 {@code userId}（审计 {@code create_by}，§6.4）。
 * {@code tenantId} 供 {@code AppAuthFilter} 切 {@code runAsTenant(app.tenantId)} 承载后续开放接口查询（§6.4）。
 *
 * @param appId              sys_app.id（雪花；app 作用域 userId/审计 create_by，§6.4）
 * @param tenantId           app 归属租户（runAsTenant 切租，§6.4）
 * @param appSecret          app_secret（缓存态=密文 / lookup 返回态=明文，见类注释）
 * @param appSecretKeyVersion 密钥版本（按版本选 AES 密钥解密，§3.3/§10.2 轮换）
 * @param status             状态（0 启用 / 1 停用）
 * @param rateQps            per-app QPS 限流配额（Bucket4j，§6.4/§10.4）
 * @param rateDay            per-app 日配额（Bucket4j，§6.4/§10.4）
 */
public record AppCredential(
        Long appId,
        Long tenantId,
        String appSecret,
        Integer appSecretKeyVersion,
        Integer status,
        Integer rateQps,
        Long rateDay) {

    /** app 状态：启用 */
    public static final int STATUS_ENABLED = 0;

    /** @return 是否启用 */
    public boolean enabled() {
        return status != null && status == STATUS_ENABLED;
    }

    /**
     * 置换明文 app_secret（port impl 解密后调用，§3.3）。
     * 返回新记录（密文记录缓存不变），明文仅签名校验瞬时使用、不入缓存。
     */
    public AppCredential withDecryptedSecret(String plainSecret) {
        return new AppCredential(appId, tenantId, plainSecret, appSecretKeyVersion, status, rateQps, rateDay);
    }

    /** port 便捷：{@link Optional#ofNullable} 包装 */
    public static Optional<AppCredential> of(AppCredential cred) {
        return Optional.ofNullable(cred);
    }
}
