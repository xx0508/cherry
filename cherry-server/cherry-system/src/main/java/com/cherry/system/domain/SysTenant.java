package com.cherry.system.domain;

import com.cherry.framework.core.entity.BaseEntity;
import com.mybatisflex.annotation.Table;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.Instant;

/**
 * sys_tenant：租户注册表（全局共享：无 tenant_id，§5.2）。被 per-tenant 表 {@code tenant_id} 引用。
 *
 * <p>登录经 {@code tenant_code} 解析本表（解析期 {@code runCrossTenant}、无 tenant 上下文，§6.3）；
 * {@code status}/{@code expire_time} 登录校验（停用/过期拒登，§6.3）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Table("sys_tenant")
public class SysTenant extends BaseEntity {

    private String tenantCode;

    private String tenantName;

    /** 0正常 1停用（登录校验，§6.3） */
    private Integer status;

    private String contact;

    /** 域名（可选，subdomain 路由预留） */
    private String domain;

    /** 过期时间（UTC；登录过期校验，§6.3；null=不过期） */
    private Instant expireTime;
}
