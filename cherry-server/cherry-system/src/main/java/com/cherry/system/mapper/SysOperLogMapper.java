package com.cherry.system.mapper;

import com.cherry.system.domain.SysOperLog;
import com.mybatisflex.core.BaseMapper;

/**
 * sys_oper_log Mapper（§5.2，P4）。按租户隔离（继承 BaseAuditEntity、tenant_id）。
 * 写由 {@code OperLogEventListener} 异步落库；读由 {@code SysOperLogService} 监控查询。
 */
public interface SysOperLogMapper extends BaseMapper<SysOperLog> {
}
