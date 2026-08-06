package com.cherry.system.mapper;

import com.cherry.system.domain.SysLogininfor;
import com.mybatisflex.core.BaseMapper;

/**
 * sys_logininfor Mapper（§5.2，P4）。按租户隔离（继承 BaseAuditEntity、tenant_id）。
 * 写由 {@code LogininforEventListener} 异步落库；读由 {@code SysLogininforService} 监控查询。
 */
public interface SysLogininforMapper extends BaseMapper<SysLogininfor> {
}
