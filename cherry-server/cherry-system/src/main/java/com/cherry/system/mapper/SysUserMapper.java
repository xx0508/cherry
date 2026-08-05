package com.cherry.system.mapper;

import com.cherry.system.domain.SysUser;
import com.mybatisflex.core.BaseMapper;

/**
 * sys_user Mapper（§5.2）。经 {@code @MapperScan(markerInterface=BaseMapper.class)} 自动注册（CherryAdminApplication）。
 * tenant-aware（{@code @Column(tenantId=true)} 继承自 BaseTenantEntity）；跨租户查询经 {@code runCrossTenant()} 旁路（登录 tenant 解析、踢人）。
 */
public interface SysUserMapper extends BaseMapper<SysUser> {
}
