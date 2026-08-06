package com.cherry.system.domain;

import com.cherry.framework.core.entity.BaseTenantEntity;
import com.mybatisflex.annotation.Table;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * sys_app：开放接口应用（§5.2/§6.4，P5）。按租户隔离（继承 BaseTenantEntity），但 {@code app_key}
 * <b>全局唯一</b>例外（调用方只带 app_key、不带租户，跨租户解析见 §6.4）--唯一约束为 {@code (app_key, deleted)}
 * 而非 per-tenant 复合。
 *
 * <p>{@code app_secret} 为 AES-GCM <b>可逆加密</b>密文（非哈希不可逆--HMAC 签名需明文重算，§3.3/§6.4），
 * 经 {@code AppSecretCryptoService} 瞬时解密；{@code app_secret_key_version} 按版本选密钥（轮换/多版本共存，§10.2）。
 * {@code id}（雪花）即 {@code appId}，作 app 作用域 {@code UserContext.userId}/审计 {@code create_by}（§6.4）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Table("sys_app")
public class SysApp extends BaseTenantEntity {

    /** 应用名称 */
    private String appName;

    /** app_key：caller 侧凭证、全局唯一（跨租户解析，§5.1/§6.4） */
    private String appKey;

    /** app_secret：AES-GCM 密文（at-rest 可逆加密、非哈希；瞬时解密不入缓存，§3.3） */
    private String appSecret;

    /** app_secret 密钥版本（按版本选 AES 密钥解密，轮换/多版本共存，§3.3/§10.2） */
    private Integer appSecretKeyVersion;

    /** 状态 0 启用 1 停用 */
    private Integer status;

    /** per-app QPS 限流配额（Bucket4j，§6.4/§10.4；空走默认） */
    private Integer rateQps;

    /** per-app 日配额（Bucket4j，§6.4/§10.4；空走默认） */
    private Long rateDay;
}
