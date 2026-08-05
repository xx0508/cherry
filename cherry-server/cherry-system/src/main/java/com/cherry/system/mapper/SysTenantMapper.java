package com.cherry.system.mapper;

import com.cherry.system.domain.SysTenant;
import com.mybatisflex.core.BaseMapper;

/**
 * sys_tenant Mapper（§5.2）。全局共享（继承 BaseEntity、无 tenant_id）；登录经 {@code tenant_code} 解析（runCrossTenant，§6.3）。
 */
public interface SysTenantMapper extends BaseMapper<SysTenant> {
}
