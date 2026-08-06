package com.cherry.system.domain.vo;

import com.cherry.system.domain.SysTenant;
import java.time.Instant;

/**
 * sys_tenant 响应 VO（§8）。
 */
public record SysTenantVo(Long id, String tenantCode, String tenantName, Integer status, String contact,
                          String domain, Instant expireTime, Instant createTime) {

    public static SysTenantVo from(SysTenant t) {
        return new SysTenantVo(t.getId(), t.getTenantCode(), t.getTenantName(), t.getStatus(), t.getContact(),
                t.getDomain(), t.getExpireTime(), t.getCreateTime());
    }
}
