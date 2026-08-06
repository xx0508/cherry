package com.cherry.system.mapper;

import com.cherry.system.domain.SysApi;
import com.mybatisflex.core.BaseMapper;

/**
 * sys_api Mapper（§5.2/§6.4）。全局共享（继承 BaseEntity、无 tenant_id）。
 */
public interface SysApiMapper extends BaseMapper<SysApi> {
}
