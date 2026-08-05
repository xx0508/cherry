package com.cherry.system.service;

import com.cherry.framework.api.TenantContextHolder;
import com.cherry.system.domain.SysTenant;
import com.cherry.system.mapper.SysTenantMapper;
import com.mybatisflex.core.query.QueryWrapper;
import org.springframework.stereotype.Service;

import java.time.Instant;

import static com.cherry.system.domain.table.SysTenantTableDef.SYS_TENANT;

/**
 * 租户服务（§5.3/§6.3）。{@code sys_tenant} 全局共享（无 tenant_id），登录经 {@code tenant_code}
 * 解析（{@link #findByCode} 显式 {@code runCrossTenant} 旁路、解析期无 tenant 上下文，§6.3）。
 */
@Service
public class SysTenantService {

    private final SysTenantMapper tenantMapper;

    public SysTenantService(SysTenantMapper tenantMapper) {
        this.tenantMapper = tenantMapper;
    }

    /** 按 tenant_code 解析租户（全局表、runCrossTenant 旁路，§6.3）。未找到返 null。 */
    public SysTenant findByCode(String tenantCode) {
        if (tenantCode == null || tenantCode.isBlank()) {
            return null;
        }
        return TenantContextHolder.runCrossTenant(() ->
                tenantMapper.selectOneByQuery(QueryWrapper.create().where(SYS_TENANT.TENANT_CODE.eq(tenantCode))));
    }

    /**
     * 租户可登录校验（§6.3）：status=0 启用 **且**（expire_time 为空或未过期）。
     *
     * @param tenant 解析到的租户（可为 null）
     * @return true=可登录；false=不存在/停用/过期
     */
    public boolean isUsable(SysTenant tenant) {
        if (tenant == null) {
            return false;
        }
        if (tenant.getStatus() != null && tenant.getStatus() == 1) {
            return false;   // 停用拒登
        }
        Instant expire = tenant.getExpireTime();
        return expire == null || expire.isAfter(Instant.now());
    }
}
