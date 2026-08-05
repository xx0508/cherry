package com.cherry.common.constant;

/**
 * 安全相关常量（P1 -> common）。P0 最小定义。
 */
public final class SecurityConstants {

    private SecurityConstants() {}

    /** 系统账号 user_id（审计 create_by 无上下文时填，NOT NULL；__system__ 账号固定 id，§5.1/§5.3）。
     *  取非 0 正整数、与雪花大数范围无撞；确切值 P1 Flyway 种子定。 */
    public static final long SYSTEM_USER_ID = 1L;

    /** 平台租户 id（超管判定门槛，配置 cherry.security.platform-tenant-id 覆盖，默认 1，§6.2） */
    public static final long DEFAULT_PLATFORM_TENANT_ID = 1L;

    /** 超管角色 role_key（配置 cherry.security.super-admin-role-key 覆盖，默认 admin，§6.2） */
    public static final String DEFAULT_SUPER_ADMIN_ROLE_KEY = "admin";
}
