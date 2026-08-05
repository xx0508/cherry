package com.cherry.framework.security;

import com.cherry.common.constant.SecurityConstants;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * 安全配置（§6.2/§6.3，{@code cherry.security.*}）。P2a 最小：token TTL + 超管平台门槛判定项。
 * P2b 补：{@code login-fail-window}（验证码升级窗口）、{@code concurrent-session-limit}（会话上限）等安全加固项。
 *
 * <p>**密钥/infra 走 env、不入此 properties**（§10.2）：本类仅业务可调运行参数，不含 secret/key（零硬编码密钥硬约束）。
 */
@Getter
@Setter
@ConfigurationProperties(prefix = "cherry.security")
public class CherrySecurityProperties {

    /** access token 寿命（§4.2 默认 2h；auth:token 缓存 TTL 以此为上限 min(2h, token 剩余寿命)，§4.1） */
    private Duration accessTokenTtl = Duration.ofHours(2);

    /** refresh token 寿命（§4.2 默认 7d；过期 -> 401、不触发全踢，§6.3） */
    private Duration refreshTokenTtl = Duration.ofDays(7);

    /**
     * 平台租户 id（超管判定门槛之一，§6.2）：超管 = 用户 tenantId 命中平台租户 **且** roles 含超管键。
     * 默认 {@link SecurityConstants#DEFAULT_PLATFORM_TENANT_ID}(1=V1__init 默认租户)。可 env 覆盖。
     */
    private long platformTenantId = SecurityConstants.DEFAULT_PLATFORM_TENANT_ID;

    /**
     * 超管角色 role_key（超管判定门槛之二，§6.2）：命中平台租户且 roles 含此键的角色即超管（全功能+全数据+跨租户直通）。
     * 默认 {@link SecurityConstants#DEFAULT_SUPER_ADMIN_ROLE_KEY}("admin")。可 env 覆盖。
     * 平台租户门槛防提权：role_key 唯一约束为 per-tenant，仅凭 role_key 则任意 tenant admin 可自建 admin 角色提权（§6.2）。
     */
    private String superAdminRoleKey = SecurityConstants.DEFAULT_SUPER_ADMIN_ROLE_KEY;
}
