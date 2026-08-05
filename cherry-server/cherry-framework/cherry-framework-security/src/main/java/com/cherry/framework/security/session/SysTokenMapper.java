package com.cherry.framework.security.session;

import com.mybatisflex.core.BaseMapper;

/**
 * sys_token Mapper（§5.2）。经 {@code @MapperScan(markerInterface=BaseMapper.class)} 自动注册（CherryAdminApplication）。
 * tenant-aware（{@code @Column(tenantId=true)} 继承自 BaseAuditEntity）；跨租户查询经 {@code runCrossTenant()} 旁路。
 */
public interface SysTokenMapper extends BaseMapper<SysToken> {
}
