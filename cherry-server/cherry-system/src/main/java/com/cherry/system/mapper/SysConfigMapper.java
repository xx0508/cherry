package com.cherry.system.mapper;

import com.cherry.system.domain.SysConfig;
import com.mybatisflex.core.BaseMapper;

/**
 * sys_config Mapper（§5.2）。全局共享（继承 BaseEntity、无 tenant_id）。
 */
public interface SysConfigMapper extends BaseMapper<SysConfig> {
}
