package com.cherry.system.mapper;

import com.cherry.system.domain.SysUserPassword;
import com.mybatisflex.core.BaseMapper;

/**
 * sys_user_password Mapper（§5.2/§6.3）。tenant-aware（{@code @Column(tenantId=true)} 继承自 BaseAuditEntity）。
 * 经 {@code @MapperScan(markerInterface=BaseMapper.class)} 自动注册。旧密码物理删（无软删）。
 */
public interface SysUserPasswordMapper extends BaseMapper<SysUserPassword> {
}
